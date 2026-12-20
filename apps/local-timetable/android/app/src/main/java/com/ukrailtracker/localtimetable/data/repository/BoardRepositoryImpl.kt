package com.ukrailtracker.localtimetable.data.repository

import com.ukrailtracker.localtimetable.data.remote.LocalTimetableApiClient
import com.ukrailtracker.localtimetable.domain.AskResult
import com.ukrailtracker.localtimetable.domain.model.BoardFailure
import com.ukrailtracker.localtimetable.domain.model.BoardRequest
import com.ukrailtracker.localtimetable.domain.model.BoardResult
import com.ukrailtracker.localtimetable.domain.model.CallingPointsResult
import com.ukrailtracker.localtimetable.domain.repository.BoardRepository
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException

/**
 * Raw C6 board and calling-points asks. Uses the shared load gate, returns typed
 * results, and does not cache, open Room, or throw across the seam.
 */
class BoardRepositoryImpl(
    private val api: LocalTimetableApiClient,
    private val ensureReady: suspend () -> Unit,
) : BoardRepository {

    constructor(
        api: LocalTimetableApiClient,
        loadGate: TimetableLoadGate,
    ) : this(api, ensureReady = { loadGate.ensureReady() })

    override suspend fun board(request: BoardRequest): BoardResult {
        val ready = readyOrFailure()
        if (ready != null) return BoardResult.Failure(ready)
        return try {
            api.getBoard(request)
        } catch (error: Exception) {
            BoardResult.Failure(mapLoadFailure(error))
        }
    }

    override suspend fun callingPoints(serviceGuid: String, runDate: String): CallingPointsResult {
        if (serviceGuid.isBlank()) {
            return CallingPointsResult.Failure(BoardFailure.BadRequest)
        }
        val ready = readyOrFailure()
        if (ready != null) return CallingPointsResult.Failure(ready)
        return try {
            api.getCallingPoints(serviceGuid, runDate)
        } catch (error: Exception) {
            CallingPointsResult.Failure(mapLoadFailure(error))
        }
    }

    private suspend fun readyOrFailure(): BoardFailure? =
        try {
            ensureReady()
            null
        } catch (error: Exception) {
            mapLoadFailure(error)
        }

    companion object {
        private val REASONS = mapOf(
            "missing" to BoardFailure.Missing,
            "deleted" to BoardFailure.Deleted,
            "locked" to BoardFailure.Locked,
            "older-schema" to BoardFailure.OlderSchema,
        )

        fun mapLoadFailure(error: Throwable): BoardFailure {
            when (error) {
                is SocketTimeoutException, is InterruptedIOException -> return BoardFailure.Timeout
                is TimetableApiException -> {
                    REASONS[error.reason]?.let { return it }
                    if (error.reason == "sign-in required") return BoardFailure.SignInRequired
                    if (error.kind == AskResult.Kind.Comms) return BoardFailure.Network
                    return BoardFailure.ServerError
                }
            }
            val message = error.message.orEmpty()
            if (message.contains("timed out", ignoreCase = true)) return BoardFailure.Timeout
            if (error is IOException) {
                if (error.cause is SocketTimeoutException ||
                    error.cause is InterruptedIOException
                ) {
                    return BoardFailure.Timeout
                }
                return if (message.startsWith("Timetable load")) {
                    BoardFailure.ServerError
                } else {
                    BoardFailure.Network
                }
            }
            return BoardFailure.ServerError
        }
    }
}
