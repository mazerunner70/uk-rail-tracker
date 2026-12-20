package com.ukrailtracker.localtimetable.data.repository

import com.ukrailtracker.localtimetable.data.mapper.McaBoardMappers
import com.ukrailtracker.localtimetable.data.remote.LocalTimetableApiClient
import com.ukrailtracker.localtimetable.domain.AskResult
import com.ukrailtracker.localtimetable.domain.board.StationBoardProjector
import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardStopTimes
import com.ukrailtracker.localtimetable.domain.model.BoardTrain
import com.ukrailtracker.localtimetable.domain.model.Station
import com.ukrailtracker.localtimetable.domain.model.StationWithDistance
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import com.ukrailtracker.localtimetable.domain.repository.StationRepository
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DepartureRepositoryCharacterisationTest {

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
    fun departureRepositoryStillProjectsTodaysHomeBoardFromALegacyAnswer() = runTest {
        enqueueLoadSucceeded()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(LEGACY_BOARD),
        )
        val repository = DepartureRepositoryImpl(
            api = api,
            stationRepository = FakeStations(),
            loadGate = TimetableLoadGate(api, sleeper = { }),
            clock = { 1_700_000_000_000L },
        )
        val board = repository.getBoard("CRE", filterCrs = "BHM")
        assertEquals("CRE", board.crsCode)
        assertEquals("Crewe", board.stationName)
        assertEquals(1, board.departures.size)
        val departure = board.departures.single()
        assertEquals("BHM", departure.destinationCrs)
        assertEquals("0805", departure.scheduledTimeLabel)
        assertEquals("On time", departure.expectedLabel)
        assertEquals("2", departure.platform)
        assertEquals("/load", server.takeRequest().path)
        assertEquals("/board?crs=CRE&toCrs=BHM", server.takeRequest().path)
    }

    @Test
    fun stationBoardProjectorStillProjectsTheLegacyRowShape() {
        val answer = BoardAnswer(
            calendarDate = "261102",
            crs = "CRE",
            toCrs = "BHM",
            trains = listOf(
                BoardTrain(
                    serviceGuid = "g1",
                    originCrs = "CRE",
                    destCrs = "BHM",
                    statusLabel = StatusLabel.OnTime,
                    problem = false,
                    board = BoardStopTimes(publicDep = "0805", platform = "2"),
                ),
            ),
        )
        val projected = StationBoardProjector.project(answer, limit = 10)
        assertEquals("CRE", projected.crs)
        assertEquals("BHM", projected.toCrs)
        assertEquals("261102", projected.calendarDate)
        assertEquals("0805", projected.rows.single().scheduledTimeLabel)
        assertEquals("On time", projected.rows.single().expectedLabel)
        assertEquals("2", projected.rows.single().platform)
        val mapped = McaBoardMappers.toDepartureBoard(
            answer = answer,
            stationName = "Crewe",
            fetchedAtEpochMs = 1L,
            numRows = 10,
        )
        assertEquals("BHM", mapped.departures.single().destinationCrs)
    }

    @Test
    fun homeStillUsesLegacyGetBoardSignature() {
        val source = File("src/main/java/com/ukrailtracker/localtimetable/ui/home/HomeViewModel.kt")
            .takeIf { it.isFile }
            ?: File("app/src/main/java/com/ukrailtracker/localtimetable/ui/home/HomeViewModel.kt")
        assertTrue(source.readText().contains("departureRepository.getBoard(crs, forceRefresh = forceRefresh)"))
    }

    @Test
    fun legacyGetBoardUrlStaysCrsAndToCrsOnly() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"calendarDate":"261102","crs":"CRE","toCrs":"BHM","trains":[]}"""),
        )
        val result = api.getBoard("CRE", "BHM")
        assertTrue(result.ok)
        assertTrue(result is AskResult.Ok)
        assertEquals("/board?crs=CRE&toCrs=BHM", server.takeRequest().path)
    }

    private fun enqueueLoadSucceeded() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"state":"succeeded","sentence":"Ready"}"""),
        )
    }

    private class FakeStations : StationRepository {
        override suspend fun ensureImported() = Unit
        override suspend fun count(): Int = 1
        override suspend fun getByCrs(crs: String): Station? =
            if (crs.equals("CRE", ignoreCase = true)) {
                Station(
                    crsCode = "CRE",
                    name = "Crewe",
                    latitude = 53.0,
                    longitude = -2.4,
                    operatorName = "Network Rail",
                    operatorCode = "NR",
                )
            } else {
                null
            }

        override suspend fun search(query: String): List<Station> = emptyList()
        override suspend fun getAll(): List<Station> = emptyList()
        override suspend fun getNearby(lat: Double, lng: Double, limit: Int): List<StationWithDistance> =
            emptyList()
    }

    companion object {
        private const val LEGACY_BOARD = """
            {
              "calendarDate":"261102",
              "crs":"CRE",
              "toCrs":"BHM",
              "trains":[
                {
                  "serviceGuid":"g1",
                  "originCrs":"CRE",
                  "destCrs":"BHM",
                  "statusLabel":"on time",
                  "problem":false,
                  "board":{"publicDep":"0805","platform":"2"}
                }
              ]
            }
        """
    }
}
