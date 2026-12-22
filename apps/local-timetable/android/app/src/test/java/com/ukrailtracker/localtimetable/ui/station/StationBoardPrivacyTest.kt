package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.data.remote.LocalTimetableApiClient
import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.board.BoardPagePlanner
import com.ukrailtracker.localtimetable.domain.board.PlannerInput
import com.ukrailtracker.localtimetable.domain.model.BoardRequest
import com.ukrailtracker.localtimetable.domain.session.BoardFilter
import com.ukrailtracker.localtimetable.domain.session.PlanPurpose
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import java.time.ZonedDateTime
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class StationBoardPrivacyTest {

    private lateinit var server: MockWebServer
    private lateinit var api: LocalTimetableApiClient
    private val now = ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, LondonServiceDayClock.LONDON)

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
    fun towardStarRequestsCarryAtMostOneFavouriteAndNoBody() = runTest {
        val planned = BoardPagePlanner.plan(
            PlannerInput(
                crs = "BHM",
                mode = BoardMode.Departures,
                filter = BoardFilter.TowardStar,
                orderedFavourites = listOf("WVH", "COV", "BHM"),
                now = now,
                purpose = PlanPurpose.Upcoming,
            ),
        )
        assertEquals(2, planned.size)
        planned.forEach { request ->
            enqueueBoardOk()
            api.getBoard(request)
            val recorded = server.takeRequest()
            val path = recorded.path.orEmpty()
            assertTrue(path.startsWith("/board?"))
            assertEquals(1, Regex("toCrs=").findAll(path).count())
            assertFalse(path.contains("favourites"))
            assertFalse(path.contains("WVH") && path.contains("COV"))
            val body = recorded.body.readUtf8()
            assertTrue(body.isBlank())
            assertFalse(body.contains("favourites", ignoreCase = true))
        }
    }

    @Test
    fun boardRequestsCarryNoLocationQueryOrBodyFields() = runTest {
        enqueueBoardOk()
        api.getBoard(
            BoardRequest(
                crs = "BHM",
                mode = BoardMode.Departures,
                after = "0900",
                limit = 3,
            ),
        )
        val recorded = server.takeRequest()
        val path = recorded.path.orEmpty().lowercase()
        val body = recorded.body.readUtf8().lowercase()
        listOf("lat", "lng", "lon", "latitude", "longitude", "accuracy", "distance").forEach { field ->
            assertFalse(path.contains("$field="))
            assertFalse(body.contains(field))
        }
        assertTrue(path.startsWith("/board?"))
        assertTrue(body.isBlank())
    }

    @Test
    fun aSingleBoardRequestNeverListsTwoFavourites() = runTest {
        enqueueBoardOk()
        api.getBoard(
            BoardRequest(
                crs = "BHM",
                mode = BoardMode.Departures,
                toCrs = "WVH",
                after = "0900",
                limit = 10,
            ),
        )
        val recorded = server.takeRequest()
        val path = recorded.path.orEmpty()
        assertEquals(1, Regex("toCrs=").findAll(path).count())
        assertTrue(recorded.body.readUtf8().isBlank())
    }

    private fun enqueueBoardOk() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "calendarDate":"261214",
                      "crs":"BHM",
                      "trains":[]
                    }
                    """.trimIndent(),
                ),
        )
    }
}
