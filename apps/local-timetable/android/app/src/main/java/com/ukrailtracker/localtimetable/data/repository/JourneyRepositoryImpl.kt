package com.ukrailtracker.localtimetable.data.repository

import com.ukrailtracker.localtimetable.data.mapper.McaBoardMappers
import com.ukrailtracker.localtimetable.data.remote.LocalTimetableApiClient
import com.ukrailtracker.localtimetable.data.remote.getCurrentService
import com.ukrailtracker.localtimetable.domain.AskResult
import com.ukrailtracker.localtimetable.domain.model.JourneyOption
import com.ukrailtracker.localtimetable.domain.repository.JourneyRepository
import com.ukrailtracker.localtimetable.domain.repository.StationRepository
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import com.ukrailtracker.localtimetable.domain.time.ServiceDayClock
import com.ukrailtracker.localtimetable.domain.usecase.JourneyTimeUtils
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.LocalDateTime

/**
 * Journey options via `POST /pair` + `GET /service` (contract Derive path).
 * Identity is MCA `serviceGuid` (stored as [JourneyOption.serviceId]).
 */
class JourneyRepositoryImpl(
    private val api: LocalTimetableApiClient,
    private val stationRepository: StationRepository,
    private val loadGate: TimetableLoadGate,
    private val maxOptions: Int = 10,
    /** Cap parallel `/service` enrichments before sorting / truncating. */
    private val maxEnrich: Int = 40,
    private val clock: () -> LocalDateTime = { LocalDateTime.now() },
    private val serviceDayClock: ServiceDayClock = LondonServiceDayClock(),
) : JourneyRepository {

    override suspend fun getOptions(
        originCrs: String,
        destinationCrs: String,
        forceRefresh: Boolean,
    ): List<JourneyOption> {
        val origin = originCrs.trim().uppercase()
        val dest = destinationCrs.trim().uppercase()
        require(origin.isNotBlank() && dest.isNotBlank()) { "Origin and destination required" }
        require(origin != dest) { "Origin and destination must differ" }

        loadGate.ensureReady()
        val pairResult = api.postPair(earlierCrs = origin, laterCrs = dest)
        val pair = when (pairResult) {
            is AskResult.Ok -> pairResult.data
            is AskResult.Err -> throw TimetableApiException(pairResult)
        }

        // Enrich before truncating so we can sort by departure (pair rows are unsorted).
        val guids = pair.trains
            .mapNotNull { it.serviceGuid?.trim()?.takeIf { g -> g.isNotEmpty() } }
            .distinct()
            .take(maxEnrich)

        val destName = stationRepository.getByCrs(dest)?.name.orEmpty()
        val enriched = coroutineScope {
            guids.map { guid ->
                async {
                    runCatching {
                        getServiceDetails(
                            serviceId = guid,
                            originCrs = origin,
                            destinationCrs = dest,
                            destinationNameFallback = destName,
                        )
                    }.getOrNull()
                }
            }.awaitAll().filterNotNull()
        }

        val now = clock()
        return enriched.sortedWith(
            compareBy<JourneyOption> { option ->
                // Soonest upcoming first; past departures after (same operating day wrap).
                val label = JourneyTimeUtils.effectiveDepartureLabel(
                    option.scheduledDepartureLabel,
                    option.expectedDepartureLabel,
                ).let { normalizeHhmmLabel(it) }
                val until = JourneyTimeUtils.minutesUntilDeparture(label, now)
                when {
                    until == null -> Long.MAX_VALUE
                    until >= -2 -> until
                    else -> until + 24 * 60
                }
            }.thenBy { it.scheduledDepartureLabel },
        ).take(maxOptions)
    }

    /** Accepts `HHmm` or `H:mm` / `HH:mm` for [JourneyTimeUtils] parsers. */
    private fun normalizeHhmmLabel(label: String): String {
        val trimmed = label.trim()
        if (trimmed.contains(':')) return trimmed
        val digits = trimmed.filter { it.isDigit() }
        if (digits.length >= 4) {
            return "${digits.take(2)}:${digits.substring(2, 4)}"
        }
        return trimmed
    }

    override suspend fun getOption(
        originCrs: String,
        destinationCrs: String,
        serviceId: String,
        forceRefresh: Boolean,
    ): JourneyOption? {
        val destName = stationRepository.getByCrs(destinationCrs)?.name.orEmpty()
        return runCatching {
            getServiceDetails(
                serviceId = serviceId,
                originCrs = originCrs,
                destinationCrs = destinationCrs,
                destinationNameFallback = destName,
            )
        }.getOrNull()
    }

    override suspend fun getServiceDetails(
        serviceId: String,
        originCrs: String,
        destinationCrs: String,
        destinationNameFallback: String,
    ): JourneyOption {
        loadGate.ensureReady()
        val guid = serviceId.trim()
        require(guid.isNotBlank()) { "serviceGuid required" }
        val result = api.getCurrentService(guid, serviceDayClock)
        val detail = when (result) {
            is AskResult.Ok -> result.data
            is AskResult.Err -> throw TimetableApiException(result)
        }
        val destName = destinationNameFallback.ifBlank {
            stationRepository.getByCrs(destinationCrs)?.name.orEmpty()
        }
        return McaBoardMappers.toJourneyOption(
            detail = detail,
            originCrs = originCrs,
            destinationCrs = destinationCrs,
            destinationNameFallback = destName,
            stationNameResolver = { crs ->
                // Suspending resolver isn't available here; names filled below.
                crs
            },
        ).let { option ->
            option.copy(
                callingPoints = option.callingPoints.map { point ->
                    val crs = point.crs ?: return@map point
                    val name = stationRepository.getByCrs(crs)?.name
                    if (name.isNullOrBlank()) point else point.copy(locationName = name)
                },
                destinationName = option.destinationName.ifBlank {
                    stationRepository.getByCrs(option.destinationCrs)?.name
                        ?: option.destinationCrs
                },
            )
        }
    }
}
