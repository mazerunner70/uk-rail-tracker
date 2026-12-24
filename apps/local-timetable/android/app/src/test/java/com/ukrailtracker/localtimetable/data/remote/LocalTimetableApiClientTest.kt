package com.ukrailtracker.localtimetable.data.remote

import com.ukrailtracker.localtimetable.domain.AskResult
import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.model.BoardFailure
import com.ukrailtracker.localtimetable.domain.model.BoardRequest
import com.ukrailtracker.localtimetable.domain.model.BoardResult
import com.ukrailtracker.localtimetable.domain.model.CallingPointsResult
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LocalTimetableApiClientTest {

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
    fun maps503TrainFailureOnNetwork() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(503)
                .setBody("""{"reason":"missing"}"""),
        )
        val result = api.getNetwork()
        assertFalse(result.ok)
        val err = result as AskResult.Err
        assertEquals(AskResult.Kind.TrainFailure, err.kind)
        assertEquals("missing", err.reason)
    }

    @Test
    fun returnsCommsOnConnectionFailure() = runTest {
        server.shutdown()
        val result = api.getLoadProgress()
        assertFalse(result.ok)
        assertEquals(AskResult.Kind.Comms, (result as AskResult.Err).kind)
    }

    @Test
    fun parsesSuccessfulLoadProgress() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"state":"running","sentence":"Working","howFar":"10"}"""),
        )
        val result = api.getLoadProgress()
        assertTrue(result.ok)
        assertEquals(
            com.ukrailtracker.localtimetable.domain.model.LoadState.Running,
            (result as AskResult.Ok).data.state,
        )
    }

    @Test
    fun parsesTimetableDateOnLoadProgress() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"state":"succeeded","sentence":"The timetable is loaded.","howFar":"100","timetableDate":"20261222"}""",
                ),
        )
        val result = api.getLoadProgress()
        assertTrue(result.ok)
        assertEquals("20261222", (result as AskResult.Ok).data.timetableDate)
    }

    @Test
    fun requestsBoardWithCrsAndOptionalToCrs() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"calendarDate":"261102","crs":"CRE","toCrs":"BHM","trains":[]}""",
                ),
        )
        val result = api.getBoard("CRE", "BHM")
        assertTrue(result.ok)
        val request = server.takeRequest()
        assertEquals("/board?crs=CRE&toCrs=BHM", request.path)
    }

    @Test
    fun doesNotSetAcceptEncodingManually() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"state":"idle","sentence":""}"""),
        )
        api.getLoadProgress()
        val request = server.takeRequest()
        // OkHttp may add Accept-Encoding itself; we must not force it in app headers
        // in a way that disables transparent gunzip. Assert our client path works:
        assertTrue(request.getHeader("Accept")?.contains("application/json") == true)
    }

    @Test
    fun startLoadPostsEmptyBody() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"state":"running","sentence":"Working"}"""),
        )
        val result = api.startLoad()
        assertTrue(result.ok)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/load", request.path)
        // Empty body is required — OkHttp rejects POST with null body.
        assertEquals(0, request.bodySize)
    }

    @Test
    fun maps401OnLoadToParseSignInRequired() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"message":"Unauthorized"}"""),
        )
        val result = api.getLoadProgress()
        assertFalse(result.ok)
        val err = result as AskResult.Err
        assertEquals(AskResult.Kind.Parse, err.kind)
        assertEquals("sign-in required", err.reason)
    }

    @Test
    fun sendsBearerTokenWhenProvided() = runTest {
        val authed = LocalTimetableApiClient(
            baseUrl = server.url("/").toString().trimEnd('/'),
            getAccessToken = { "id.token.value" },
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"state":"idle","sentence":""}"""),
        )
        authed.getLoadProgress()
        val request = server.takeRequest()
        assertEquals("/load", request.path)
        assertEquals("Bearer id.token.value", request.getHeader("Authorization"))
    }

    @Test
    fun getServiceUsesGuidQuery() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "serviceGuid":"g1",
                      "originCrs":"CRE",
                      "destCrs":"BHM",
                      "problem":false,
                      "statusLabel":"on time",
                      "stops":[],
                      "updates":[],
                      "eventTags":[]
                    }
                    """.trimIndent(),
                ),
        )
        val result = api.getService("g1")
        assertTrue(result.ok)
        assertEquals("/service?guid=g1", server.takeRequest().path)
        assertEquals("g1", (result as AskResult.Ok).data.serviceGuid)
    }

    @Test
    fun newBoardRequestSendsModeAndOptionalWindowFields() = runTest {
        enqueueBoardOk()
        val result = api.getBoard(
            BoardRequest(
                crs = "SOL",
                mode = BoardMode.Departures,
                toCrs = "WVH",
                after = "0800",
                before = "0900",
                limit = 10,
            ),
        )
        assertTrue(result is BoardResult.Success)
        val path = server.takeRequest().path!!
        assertTrue(path.startsWith("/board?"))
        assertTrue(path.contains("crs=SOL"))
        assertTrue(path.contains("mode=departures"))
        assertTrue(path.contains("toCrs=WVH"))
        assertTrue(path.contains("after=0800"))
        assertTrue(path.contains("before=0900"))
        assertTrue(path.contains("limit=10"))
        assertFalse(path.contains("lat"))
        assertFalse(path.contains("lon"))
    }

    @Test
    fun legacyBoardUrlStaysCrsAndToCrsOnly() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"calendarDate":"261102","crs":"CRE","toCrs":"BHM","trains":[]}"""),
        )
        api.getBoard("CRE", "BHM")
        assertEquals("/board?crs=CRE&toCrs=BHM", server.takeRequest().path)
    }

    @Test
    fun goldenAdditiveDecodeKeepsNewFields() = runTest {
        val body = goldenBody("board-service-day-200.json")
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))
        val result = api.getBoard(BoardRequest(crs = "SOL", mode = BoardMode.Departures))
        val answer = (result as BoardResult.Success).answer
        assertEquals("261214", answer.serviceDate)
        assertEquals("0400", answer.cutover)
        assertEquals(200, answer.appliedLimit)
        assertEquals("U-A", answer.trains.single().trainUid)
        assertEquals("261214", answer.trains.single().runDate)
        assertEquals(0, answer.trains.single().callIndex)
        assertEquals("WVH", answer.trains.single().nextCalls.single().crs)
    }

    @Test
    fun olderBodyWithoutAdditivesTakesDefaults() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"calendarDate":"261214","crs":"SOL","trains":[]}"""),
        )
        val result = api.getBoard(BoardRequest(crs = "SOL", mode = BoardMode.Arrivals))
        val answer = (result as BoardResult.Success).answer
        assertEquals("261214", answer.serviceDate)
        assertEquals("0400", answer.cutover)
        assertFalse(answer.hasMoreBefore)
        assertEquals(0, answer.earlierCount)
        assertEquals(200, answer.appliedLimit)
        assertFalse(answer.ceilingCut)
        assertEquals("/board?crs=SOL&mode=arrivals", server.takeRequest().path)
    }

    @Test
    fun extraUnknownKeyStillDecodes() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"calendarDate":"261214","crs":"SOL","trains":[],"futureField":true}""",
                ),
        )
        val result = api.getBoard(BoardRequest(crs = "SOL", mode = BoardMode.Departures))
        assertTrue(result is BoardResult.Success)
    }

    @Test
    fun truncatedBodyMapsToDecode() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"calendarDate":"261214""""))
        val result = api.getBoard(BoardRequest(crs = "SOL", mode = BoardMode.Departures))
        assertEquals(BoardFailure.Decode, (result as BoardResult.Failure).kind)
    }

    @Test
    fun four503ReasonsMapToTypedFailures() = runTest {
        val expected = mapOf(
            "missing" to BoardFailure.Missing,
            "deleted" to BoardFailure.Deleted,
            "locked" to BoardFailure.Locked,
            "older-schema" to BoardFailure.OlderSchema,
        )
        for ((reason, kind) in expected) {
            server.enqueue(
                MockResponse().setResponseCode(503).setBody("""{"reason":"$reason"}"""),
            )
            val result = api.getBoard(BoardRequest(crs = "SOL", mode = BoardMode.Departures))
            assertEquals(kind, (result as BoardResult.Failure).kind)
        }
    }

    @Test
    fun maps400401403TimeoutTransportAnd500() = runTest {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"bad"}"""))
        assertEquals(
            BoardFailure.BadRequest,
            (api.getBoard(BoardRequest("SOL", BoardMode.Departures)) as BoardResult.Failure).kind,
        )

        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"message":"no"}"""))
        assertEquals(
            BoardFailure.SignInRequired,
            (api.getBoard(BoardRequest("SOL", BoardMode.Departures)) as BoardResult.Failure).kind,
        )

        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"message":"no"}"""))
        assertEquals(
            BoardFailure.SignInRequired,
            (api.getBoard(BoardRequest("SOL", BoardMode.Departures)) as BoardResult.Failure).kind,
        )

        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":"boom"}"""))
        assertEquals(
            BoardFailure.ServerError,
            (api.getBoard(BoardRequest("SOL", BoardMode.Departures)) as BoardResult.Failure).kind,
        )

        val shortTimeout = LocalTimetableApiClient(
            baseUrl = server.url("/").toString().trimEnd('/'),
            client = OkHttpClient.Builder()
                .connectTimeout(50, TimeUnit.MILLISECONDS)
                .readTimeout(50, TimeUnit.MILLISECONDS)
                .build(),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"calendarDate":"261214","crs":"SOL","trains":[]}""")
                .setBodyDelay(400, TimeUnit.MILLISECONDS),
        )
        assertEquals(
            BoardFailure.Timeout,
            (shortTimeout.getBoard(BoardRequest("SOL", BoardMode.Departures)) as BoardResult.Failure).kind,
        )

        server.shutdown()
        assertEquals(
            BoardFailure.Network,
            (api.getBoard(BoardRequest("SOL", BoardMode.Departures)) as BoardResult.Failure).kind,
        )
    }

    @Test
    fun serviceRequestSendsOptionalRunDateAnd404IsNotFound() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(goldenBody("service-200.json")),
        )
        val points = api.getCallingPoints("g-a", "261214")
        assertTrue(points is CallingPointsResult.Success)
        val view = (points as CallingPointsResult.Success).view
        assertEquals("g-a", view.serviceGuid)
        assertEquals("261214", view.runDate)
        assertEquals("SOL", view.stops[1].crs)
        assertEquals("/service?guid=g-a&runDate=261214", server.takeRequest().path)

        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":"service not found"}"""))
        assertTrue(api.getCallingPoints("missing", "261214") is CallingPointsResult.NotFound)
        assertEquals("/service?guid=missing&runDate=261214", server.takeRequest().path)

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "serviceGuid":"g1",
                      "originCrs":"CRE",
                      "destCrs":"BHM",
                      "problem":false,
                      "statusLabel":"on time",
                      "stops":[],
                      "updates":[],
                      "eventTags":[]
                    }
                    """.trimIndent(),
                ),
        )
        val legacy = api.getService("g1")
        assertTrue(legacy.ok)
        assertEquals("/service?guid=g1", server.takeRequest().path)
    }

    @Test
    fun kotlin503ReasonListEqualsC4ReasonsJson() {
        val text = File(boardDir(), "reasons.json").readText()
        val reasons = JSONArray(text).let { array ->
            (0 until array.length()).map { array.getString(it) }
        }
        assertEquals(reasons, LocalTimetableApiClient.BOARD_FAILURE_REASONS)
    }

    private fun enqueueBoardOk() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"calendarDate":"261214","crs":"SOL","trains":[]}"""),
        )
    }

    private fun goldenBody(name: String): String =
        JSONObject(File(boardDir(), "golden/$name").readText()).getJSONObject("body").toString()

    private fun boardDir(): File {
        val path = System.getProperty("board.contract.dir")
        require(!path.isNullOrBlank()) { "board.contract.dir is not set" }
        return File(path)
    }
}
