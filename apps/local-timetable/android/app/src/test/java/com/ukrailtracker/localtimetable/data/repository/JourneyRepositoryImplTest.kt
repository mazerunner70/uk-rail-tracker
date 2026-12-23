package com.ukrailtracker.localtimetable.data.repository

import com.ukrailtracker.localtimetable.data.remote.LocalTimetableApiClient
import com.ukrailtracker.localtimetable.domain.model.Station
import com.ukrailtracker.localtimetable.domain.model.StationWithDistance
import com.ukrailtracker.localtimetable.domain.repository.StationRepository
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import com.ukrailtracker.localtimetable.domain.usecase.LoadFavouriteBoundDepartures
import java.time.LocalDateTime
import java.util.Collections
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

/** SCRUM-78: one schedule runs on many days, so its details must be asked for by run date. */
class JourneyRepositoryImplTest {

    private lateinit var server: MockWebServer
    private val serviceRequests: MutableList<String> = Collections.synchronizedList(mutableListOf())

    /** Status by `guid|runDate`. Anything else, or no date, is a train that finished on another day. */
    private val statuses = mutableMapOf<String, String>()
    private var stops = stops("1607", "1640")

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                val body = when (url.encodedPath) {
                    "/load" -> """{"state":"succeeded","sentence":"Ready"}"""
                    "/pair" -> PAIR
                    "/service" -> {
                        serviceRequests += url.encodedQuery.orEmpty()
                        val guid = url.queryParameter("guid")
                        val status = statuses["$guid|${url.queryParameter("runDate")}"] ?: "deactivated"
                        """
                        {"serviceGuid":"$guid","originCrs":"MKC","destCrs":"EUS","problem":false,
                         "statusLabel":"$status","stops":$stops,"updates":[],"eventTags":[]}
                        """.trimIndent()
                    }
                    else -> return MockResponse().setResponseCode(404)
                }
                return MockResponse().setResponseCode(200).setBody(body)
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun aTrainThatFinishedOnAnEarlierDayIsStillListedToday() = runTest {
        statuses["g1|261223"] = "on time"
        val now = LocalDateTime.of(2026, 12, 23, 15, 44)

        val rows = LoadFavouriteBoundDepartures(repository(now), FakeStations)
            .load("APS", listOf("EUS"), now = now)

        assertEquals(listOf("g1"), rows.single().services.map { it.serviceId })
        assertEquals(listOf("guid=g1&runDate=261223"), serviceRequests)
    }

    @Test
    fun aTrainDeactivatedTodayIsStillLeftOut() = runTest {
        statuses["g1|261223"] = "deactivated"
        val now = LocalDateTime.of(2026, 12, 23, 15, 44)

        val rows = LoadFavouriteBoundDepartures(repository(now), FakeStations)
            .load("APS", listOf("EUS"), now = now)

        assertEquals(emptyList<String>(), rows.single().services.map { it.serviceId })
    }

    @Test
    fun aTrainMoreThanAnHourAwayIsNotListed() = runTest {
        stops = stops("1707", "1740")
        statuses["g1|261223"] = "on time"
        val now = LocalDateTime.of(2026, 12, 23, 15, 44)

        val rows = LoadFavouriteBoundDepartures(repository(now), FakeStations)
            .load("APS", listOf("EUS"), now = now)

        assertEquals(emptyList<String>(), rows.single().services.map { it.serviceId })
    }

    @Test
    fun afterMidnightATrainThatSetOffTheEveningBeforeIsYesterdays() = runTest {
        stops = stops("2350", "0020")
        statuses["g1|261222"] = "on time"

        val option = repository(LocalDateTime.of(2026, 12, 23, 0, 10)).getServiceDetails("g1", "APS", "EUS")

        assertFalse(option.isCancelled)
        assertEquals(listOf("guid=g1&runDate=261223", "guid=g1&runDate=261222"), serviceRequests)
    }

    @Test
    fun afterMidnightATrainThatSetsOffAfterMidnightIsTodays() = runTest {
        stops = stops("0015", "0050")
        statuses["g1|261223"] = "on time"

        val option = repository(LocalDateTime.of(2026, 12, 23, 0, 10)).getServiceDetails("g1", "APS", "EUS")

        assertFalse(option.isCancelled)
        assertEquals(listOf("guid=g1&runDate=261223"), serviceRequests)
    }

    @Test
    fun aMissingPublicTimeIsNotReadAsMidnight() = runTest {
        stops = """[{"crs":"APS","publicDep":"0015"},{"crs":"EUS","publicArr":"0050","publicDep":"0000"}]"""
        statuses["g1|261223"] = "on time"

        repository(LocalDateTime.of(2026, 12, 23, 0, 10)).getServiceDetails("g1", "APS", "EUS")

        assertEquals(listOf("guid=g1&runDate=261223"), serviceRequests)
    }

    private fun repository(now: LocalDateTime): JourneyRepositoryImpl {
        val api = LocalTimetableApiClient(baseUrl = server.url("/").toString().trimEnd('/'))
        return JourneyRepositoryImpl(
            api = api,
            stationRepository = FakeStations,
            loadGate = TimetableLoadGate(api),
            clock = { now },
            serviceDayClock = LondonServiceDayClock { now.atZone(LondonServiceDayClock.LONDON) },
        )
    }

    private object FakeStations : StationRepository {
        override suspend fun ensureImported() = Unit
        override suspend fun count(): Int = 0
        override suspend fun getByCrs(crs: String): Station? = null
        override suspend fun search(query: String): List<Station> = emptyList()
        override suspend fun getAll(): List<Station> = emptyList()
        override suspend fun getNearby(lat: Double, lng: Double, limit: Int): List<StationWithDistance> =
            emptyList()
    }

    private companion object {
        const val PAIR = """
            {"calendarDate":"261223","earlierCrs":"APS","laterCrs":"EUS",
             "trains":[{"serviceGuid":"g1","status":"on time","reachedCrs":null,"nextCrs":null,"issue":false}]}
        """

        fun stops(dep: String, arr: String) =
            """[{"crs":"APS","publicDep":"$dep"},{"crs":"EUS","publicArr":"$arr"}]"""
    }
}
