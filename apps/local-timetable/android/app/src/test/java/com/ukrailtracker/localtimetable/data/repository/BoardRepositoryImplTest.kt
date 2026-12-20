package com.ukrailtracker.localtimetable.data.repository

import com.ukrailtracker.localtimetable.data.remote.LocalTimetableApiClient
import com.ukrailtracker.localtimetable.domain.AskResult
import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.model.BoardFailure
import com.ukrailtracker.localtimetable.domain.model.BoardRequest
import com.ukrailtracker.localtimetable.domain.model.BoardResult
import com.ukrailtracker.localtimetable.domain.model.CallingPointsResult
import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BoardRepositoryImplTest {

    private lateinit var server: MockWebServer
    private lateinit var api: LocalTimetableApiClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = LocalTimetableApiClient(baseUrl = server.url("/").toString().trimEnd('/'))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun successReturnsRawAnswerWithoutProjection() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "calendarDate":"261214",
                      "crs":"SOL",
                      "trains":[
                        {
                          "serviceGuid":"g1",
                          "originCrs":"BHM",
                          "destCrs":"WVH",
                          "statusLabel":"on time",
                          "problem":false,
                          "board":{"publicDep":"0805"}
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        val repository = readyRepository()
        val result = repository.board(BoardRequest("SOL", BoardMode.Departures))
        val answer = (result as BoardResult.Success).answer
        assertEquals("SOL", answer.crs)
        assertEquals("g1", answer.trains.single().serviceGuid)
        assertEquals("0805", answer.trains.single().board.publicDep)
        assertEquals("/board?crs=SOL&mode=departures", server.takeRequest().path)
    }

    @Test
    fun eachHttpFailureKindIsReturnedAsData() = runTest {
        val repository = readyRepository()
        val cases = listOf(
            503 to """{"reason":"missing"}""" to BoardFailure.Missing,
            503 to """{"reason":"deleted"}""" to BoardFailure.Deleted,
            503 to """{"reason":"locked"}""" to BoardFailure.Locked,
            503 to """{"reason":"older-schema"}""" to BoardFailure.OlderSchema,
            400 to """{"error":"bad"}""" to BoardFailure.BadRequest,
            401 to """{"message":"no"}""" to BoardFailure.SignInRequired,
            500 to """{"error":"boom"}""" to BoardFailure.ServerError,
        )
        for ((response, kind) in cases) {
            val (code, body) = response
            server.enqueue(MockResponse().setResponseCode(code).setBody(body))
            val result = repository.board(BoardRequest("SOL", BoardMode.Departures))
            assertEquals(kind, (result as BoardResult.Failure).kind)
        }

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"calendarDate":"261214""""))
        val decode = repository.board(BoardRequest("SOL", BoardMode.Departures))
        assertEquals(BoardFailure.Decode, (decode as BoardResult.Failure).kind)

        server.shutdown()
        val network = repository.board(BoardRequest("SOL", BoardMode.Departures))
        assertEquals(BoardFailure.Network, (network as BoardResult.Failure).kind)
    }

    @Test
    fun loadGateFailureIsTypedAndNeverThrows() = runTest {
        val missing = BoardRepositoryImpl(api) {
            throw TimetableApiException(AskResult.Kind.TrainFailure, "missing")
        }
        val missingResult = missing.board(BoardRequest("SOL", BoardMode.Departures))
        assertEquals(BoardFailure.Missing, (missingResult as BoardResult.Failure).kind)

        val locked = BoardRepositoryImpl(api) {
            throw TimetableApiException(AskResult.Kind.TrainFailure, "locked")
        }
        assertEquals(
            BoardFailure.Locked,
            (locked.board(BoardRequest("SOL", BoardMode.Departures)) as BoardResult.Failure).kind,
        )

        val signIn = BoardRepositoryImpl(api) {
            throw TimetableApiException(AskResult.Kind.Parse, "sign-in required")
        }
        assertEquals(
            BoardFailure.SignInRequired,
            (signIn.board(BoardRequest("SOL", BoardMode.Departures)) as BoardResult.Failure).kind,
        )

        val timeout = BoardRepositoryImpl(api) {
            throw IOException("Timetable load timed out: Waiting")
        }
        assertEquals(
            BoardFailure.Timeout,
            (timeout.board(BoardRequest("SOL", BoardMode.Departures)) as BoardResult.Failure).kind,
        )

        val transport = BoardRepositoryImpl(api) {
            throw TimetableApiException(AskResult.Kind.Comms, null)
        }
        assertEquals(
            BoardFailure.Network,
            (transport.board(BoardRequest("SOL", BoardMode.Departures)) as BoardResult.Failure).kind,
        )

        val other = BoardRepositoryImpl(api) {
            throw IOException("Timetable load failed: boom")
        }
        assertEquals(
            BoardFailure.ServerError,
            (other.board(BoardRequest("SOL", BoardMode.Departures)) as BoardResult.Failure).kind,
        )
        assertEquals(0, server.requestCount)
    }

    @Test
    fun blankGuidIsBadRequestWithNoNetwork() = runTest {
        val repository = BoardRepositoryImpl(api) {
            error("load gate must not run for a blank guid")
        }
        val result = repository.callingPoints("  ", "261214")
        assertEquals(BoardFailure.BadRequest, (result as CallingPointsResult.Failure).kind)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun callingPointsSendRunDate() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "serviceGuid":"g-a",
                      "originCrs":"SOL",
                      "destCrs":"WVH",
                      "problem":false,
                      "statusLabel":"on time",
                      "stops":[],
                      "updates":[],
                      "eventTags":[]
                    }
                    """.trimIndent(),
                ),
        )
        val result = readyRepository().callingPoints("g-a", "261214")
        assertTrue(result is CallingPointsResult.Success)
        assertEquals("261214", (result as CallingPointsResult.Success).view.runDate)
        assertEquals("/service?guid=g-a&runDate=261214", server.takeRequest().path)
    }

    @Test
    fun callingPoints404IsNotFound() = runTest {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":"service not found"}"""))
        val result = readyRepository().callingPoints("missing", "261214")
        assertTrue(result is CallingPointsResult.NotFound)
    }

    @Test
    fun cancelledPathIsCallerDutyPlusRepositoryBlankCheck() = runTest {
        val cancelledGuid: String? = null
        // Caller duty: a cancelled row has no serviceGuid, so the expand path does not ask.
        if (cancelledGuid.isNullOrBlank()) {
            val refused = readyRepository().callingPoints(cancelledGuid.orEmpty(), "261214")
            assertEquals(BoardFailure.BadRequest, (refused as CallingPointsResult.Failure).kind)
            assertEquals(0, server.requestCount)
        } else {
            error("cancelled rows must not reach callingPoints")
        }
    }

    @Test
    fun loadGateTimeoutOnCallingPointsIsTyped() = runTest {
        val repository = BoardRepositoryImpl(api) {
            throw IOException("Timetable load timed out: Waiting")
        }
        val result = repository.callingPoints("g-a", "261214")
        assertEquals(BoardFailure.Timeout, (result as CallingPointsResult.Failure).kind)
        assertEquals(0, server.requestCount)
    }

    private fun readyRepository() = BoardRepositoryImpl(api) { }
}
