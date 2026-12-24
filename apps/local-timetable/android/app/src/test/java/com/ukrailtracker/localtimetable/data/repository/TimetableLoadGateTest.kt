package com.ukrailtracker.localtimetable.data.repository

import com.ukrailtracker.localtimetable.data.remote.LocalTimetableApiClient
import com.ukrailtracker.localtimetable.domain.model.LoadState
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TimetableLoadGateTest {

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
    fun idleProgressDoesNotStartTheLoad() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"state":"idle","sentence":"No load has been started."}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"state":"succeeded","sentence":"The timetable is loaded.","timetableDate":"20261222"}""",
                ),
        )
        val gate = TimetableLoadGate(api, sleeper = { })
        gate.ensureReady()
        val first = server.takeRequest()
        val second = server.takeRequest()
        assertEquals("/load", first.path)
        assertEquals("GET", first.method)
        assertEquals("GET", second.method)
        assertEquals(LoadState.Succeeded, gate.lastProgress?.state)
        assertEquals("20261222", gate.lastProgress?.timetableDate)
    }

    @Test
    fun failedProgressIsReported() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"state":"failed","sentence":"No MCA file was found."}"""),
        )
        val gate = TimetableLoadGate(api, sleeper = { })
        val error = runCatching { gate.ensureReady() }.exceptionOrNull()
        assertTrue(error is java.io.IOException)
        assertTrue(error?.message?.contains("No MCA file was found.") == true)
        assertEquals("GET", server.takeRequest().method)
    }
}
