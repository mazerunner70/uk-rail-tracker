package com.ukrailtracker.localtimetable.data.repository

import com.ukrailtracker.localtimetable.data.mapper.McaBoardMappers
import com.ukrailtracker.localtimetable.data.remote.LocalTimetableApiClient
import com.ukrailtracker.localtimetable.domain.AskResult
import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.model.BoardRequest
import com.ukrailtracker.localtimetable.domain.model.BoardResult
import com.ukrailtracker.localtimetable.domain.model.DepartureBoard
import com.ukrailtracker.localtimetable.domain.model.LoadProgress
import com.ukrailtracker.localtimetable.domain.model.LoadState
import com.ukrailtracker.localtimetable.domain.repository.DepartureRepository
import com.ukrailtracker.localtimetable.domain.repository.StationRepository
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * MCA/Kafka station boards via `GET /board`. No Darwin LDB.
 * Failures (including Kafka/comms down) throw — never silent booked-only mode.
 */
class DepartureRepositoryImpl(
    private val api: LocalTimetableApiClient,
    private val stationRepository: StationRepository,
    private val loadGate: TimetableLoadGate,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : DepartureRepository {

    override suspend fun getBoard(
        crs: String,
        forceRefresh: Boolean,
        filterCrs: String?,
        filterType: String,
        numRows: Int,
    ): DepartureBoard {
        loadGate.ensureReady()
        val normalised = crs.trim().uppercase()
        require(normalised.isNotBlank()) { "CRS required" }
        val toCrs = filterCrs?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
        val nowHhmm = LONDON_HHMM.format(Instant.ofEpochMilli(clock()).atZone(LONDON_ZONE))
        val result = api.getBoard(
            BoardRequest(
                crs = normalised,
                mode = BoardMode.Departures,
                toCrs = toCrs,
                after = nowHhmm,
                limit = numRows.coerceIn(1, 50),
            ),
        )
        val answer = when (result) {
            is BoardResult.Success -> result.answer
            is BoardResult.Failure -> throw TimetableApiException(
                AskResult.Err(
                    kind = AskResult.Kind.TrainFailure,
                    reason = result.kind.name,
                ),
            )
        }
        val station = stationRepository.getByCrs(normalised)
        return McaBoardMappers.toDepartureBoard(
            answer = answer,
            stationName = station?.name ?: normalised,
            fetchedAtEpochMs = clock(),
            numRows = numRows.coerceIn(1, 50),
            stationNameResolver = { code ->
                // Best-effort sync name; blank CRS skipped.
                code
            },
        ).let { board ->
            // Resolve destination display names from catalogue when possible.
            val named = board.departures.map { dep ->
                val destCrs = dep.destinationCrs
                val name = destCrs?.let { stationRepository.getByCrs(it)?.name }
                if (name.isNullOrBlank()) dep else dep.copy(destination = name)
            }
            board.copy(departures = named)
        }
    }

    private companion object {
        val LONDON_ZONE: ZoneId = ZoneId.of("Europe/London")
        val LONDON_HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HHmm")
    }
}

/**
 * Ensures MCA load has succeeded before live asks.
 * Treats load failure as a hard error (deploy/Kafka issues surface here too when load fails).
 */
class TimetableLoadGate(
    private val api: LocalTimetableApiClient,
    private val maxPolls: Int = 900,
    private val delayMs: Long = 1_000L,
    private val sleeper: suspend (Long) -> Unit = { ms -> kotlinx.coroutines.delay(ms) },
) {
    @Volatile
    private var ready = false

    @Volatile
    var lastProgress: LoadProgress? = null
        private set

    /** Progress carried between polls. */
    private class LoadPoll {
        var lastSentence = "Waiting for timetable load"
        var sawAnswer = false
    }

    suspend fun refreshProgress(): LoadProgress? {
        when (val progress = api.getLoadProgress()) {
            is AskResult.Ok -> {
                lastProgress = progress.data
                return progress.data
            }
            is AskResult.Err -> return lastProgress
        }
    }

    suspend fun ensureReady() {
        if (ready) return
        val poll = LoadPoll()
        repeat(maxPolls) { attempt ->
            if (pollOnce(attempt, poll)) {
                ready = true
                return
            }
            sleeper(delayMs)
        }
        throw IOException("Timetable load timed out: ${poll.lastSentence}")
    }

    /** One load poll; true once the timetable load has succeeded. Does not start a load. */
    private suspend fun pollOnce(attempt: Int, poll: LoadPoll): Boolean {
        when (val progress = api.getLoadProgress()) {
            is AskResult.Ok -> {
                poll.sawAnswer = true
                lastProgress = progress.data
                poll.lastSentence = progress.data.sentence
                return when (progress.data.state) {
                    LoadState.Succeeded -> true
                    LoadState.Failed -> throw IOException(
                        "Timetable load failed: ${progress.data.sentence}",
                    )
                    LoadState.Running, LoadState.Idle -> false
                }
            }
            is AskResult.Err -> {
                if (attempt != 0 || poll.sawAnswer) throw TimetableApiException(progress)
                return false
            }
        }
    }

    fun reset() {
        ready = false
    }
}

class TimetableApiException(
    val kind: AskResult.Kind,
    val reason: String?,
) : IOException(messageFor(kind, reason)) {
    constructor(err: AskResult.Err) : this(err.kind, err.reason)

    companion object {
        /** FE-matching copy used when boards have no held rows. */
        private fun messageFor(kind: AskResult.Kind, reason: String?): String = when (kind) {
            AskResult.Kind.Comms -> "comms is lost"
            AskResult.Kind.TrainFailure ->
                "No data can be retrieved${reason?.let { " ($it)" } ?: ""}"
            AskResult.Kind.Parse -> when (reason) {
                "sign-in required" -> "Sign in required"
                null, "" -> "Unexpected timetable response"
                else -> "Unexpected timetable response: $reason"
            }
        }
    }
}
