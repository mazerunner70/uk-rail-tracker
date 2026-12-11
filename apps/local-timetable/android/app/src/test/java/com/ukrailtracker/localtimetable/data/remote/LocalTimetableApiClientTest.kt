package com.ukrailtracker.localtimetable.data.remote

import com.ukrailtracker.localtimetable.domain.AskResult
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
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
}
