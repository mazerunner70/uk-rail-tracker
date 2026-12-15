package com.ukrailtracker.localtimetable.data.repository

import com.ukrailtracker.localtimetable.data.mapper.McaBoardMappers
import com.ukrailtracker.localtimetable.data.remote.LocalTimetableApiClient
import com.ukrailtracker.localtimetable.domain.AskResult
import com.ukrailtracker.localtimetable.domain.model.DepartureBoard
import com.ukrailtracker.localtimetable.domain.model.LoadState
import com.ukrailtracker.localtimetable.domain.repository.DepartureRepository
import com.ukrailtracker.localtimetable.domain.repository.StationRepository
import java.io.IOException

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
        // filterType is LDB legacy; /board only supports destination filter via toCrs.
        val result = api.getBoard(crs = normalised, toCrs = toCrs)
        val answer = when (result) {
            is AskResult.Ok -> result.data
            is AskResult.Err -> throw TimetableApiException(result)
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
}

/**
 * Ensures MCA load has succeeded before live asks.
 * Treats load failure as a hard error (deploy/Kafka issues surface here too when load fails).
 */
class TimetableLoadGate(
    private val api: LocalTimetableApiClient,
    private val maxPolls: Int = 60,
    private val delayMs: Long = 1_000L,
    private val sleeper: suspend (Long) -> Unit = { ms -> kotlinx.coroutines.delay(ms) },
) {
    @Volatile
    private var ready = false

    /** Progress carried between polls. */
    private class LoadPoll {
        var lastSentence = "Waiting for timetable load"
        var started = false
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

    /** One load poll; true once the timetable load has succeeded. */
    private suspend fun pollOnce(attempt: Int, poll: LoadPoll): Boolean {
        // Prefer GET first so a process restart does not re-POST and restart MCA
        // when the server already has today's timetable loaded.
        when (val progress = api.getLoadProgress()) {
            is AskResult.Ok -> {
                poll.lastSentence = progress.data.sentence
                return when (progress.data.state) {
                    LoadState.Succeeded -> true
                    LoadState.Failed -> throw IOException(
                        "Timetable load failed: ${progress.data.sentence}",
                    )
                    LoadState.Running -> false
                    LoadState.Idle -> !poll.started && startLoadOnce(poll)
                }
            }
            is AskResult.Err -> {
                if (attempt != 0 || poll.started) throw TimetableApiException(progress)
                // Auth/network blip on first GET — try start once, then re-poll.
                poll.started = true
                when (val start = api.startLoad()) {
                    is AskResult.Ok -> poll.lastSentence = start.data.sentence
                    is AskResult.Err -> throw TimetableApiException(start)
                }
                return false
            }
        }
    }

    /** Kicks off the load when the server is idle; true if it already finished. */
    private suspend fun startLoadOnce(poll: LoadPoll): Boolean {
        poll.started = true
        when (val start = api.startLoad()) {
            is AskResult.Ok -> {
                if (start.data.state == LoadState.Succeeded) return true
                poll.lastSentence = start.data.sentence
            }
            is AskResult.Err -> poll.lastSentence = start.reason ?: "Load start failed"
        }
        return false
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
