package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.location.LocationProvider
import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardFailure
import com.ukrailtracker.localtimetable.domain.model.BoardRequest
import com.ukrailtracker.localtimetable.domain.model.BoardResult
import com.ukrailtracker.localtimetable.domain.model.BoardStopTimes
import com.ukrailtracker.localtimetable.domain.model.BoardTrain
import com.ukrailtracker.localtimetable.domain.model.CallingPointsResult
import com.ukrailtracker.localtimetable.domain.model.Station
import com.ukrailtracker.localtimetable.domain.model.StationWithDistance
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import com.ukrailtracker.localtimetable.domain.model.UserLocation
import com.ukrailtracker.localtimetable.domain.repository.BoardRepository
import com.ukrailtracker.localtimetable.domain.repository.StationRepository
import com.ukrailtracker.localtimetable.domain.session.BoardEvent
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import com.ukrailtracker.localtimetable.domain.timing.BoardTimingRecorder
import com.ukrailtracker.localtimetable.domain.timing.BoardTimingSink
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StationBoardViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val now = ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, LondonServiceDayClock.LONDON)

    @Before
    fun setMain() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun reset() {
        Dispatchers.resetMain()
    }

    @Test
    fun lowercaseCrsIsNormalised() = runTest(dispatcher) {
        val boards = FakeBoard()
        val vm = viewModel(crs = "bhm", boards = boards)
        advanceUntilIdle()
        assertEquals("BHM", boards.requests.single().crs)
        val content = vm.uiState.value as StationBoardUiState.Content
        assertEquals("BHM", content.header.crs)
    }

    @Test
    fun unknownCrsIsNotFoundWithNoBoardRequest() = runTest(dispatcher) {
        val boards = FakeBoard()
        val vm = viewModel(crs = "ZZZ", boards = boards)
        advanceUntilIdle()
        assertEquals(StationBoardUiState.NotFound, vm.uiState.value)
        assertTrue(boards.requests.isEmpty())
    }

    @Test
    fun openAsksDeparturesWithCrsAndModeOnly() = runTest(dispatcher) {
        val boards = FakeBoard()
        viewModel(boards = boards)
        advanceUntilIdle()
        val request = boards.requests.single()
        assertEquals(BoardMode.Departures, request.mode)
        assertQueryOnlyCrsAndMode(request)
    }

    @Test
    fun showOtherModeAsksArrivalsThenRefreshKeepsArrivals() = runTest(dispatcher) {
        val boards = FakeBoard(
            answers = mutableMapOf(
                BoardMode.Departures to emptyAnswer(),
                BoardMode.Arrivals to upcomingAnswer(),
            ),
        )
        val vm = viewModel(boards = boards)
        advanceUntilIdle()
        vm.onEvent(BoardEvent.ModeChanged(BoardMode.Arrivals, now))
        advanceUntilIdle()
        assertEquals(BoardMode.Arrivals, boards.requests.last().mode)
        vm.onEvent(BoardEvent.RefreshRequested(now))
        advanceUntilIdle()
        assertEquals(BoardMode.Arrivals, boards.requests.last().mode)
        assertQueryOnlyCrsAndMode(boards.requests.last())
    }

    @Test
    fun otherModeQueryIsCrsAndModeOnly() = runTest(dispatcher) {
        val boards = FakeBoard(
            answers = mutableMapOf(
                BoardMode.Departures to emptyAnswer(),
                BoardMode.Arrivals to emptyAnswer(),
            ),
        )
        viewModel(boards = boards)
        advanceUntilIdle()
        assertEquals(2, boards.requests.size)
        boards.requests.forEach(::assertQueryOnlyCrsAndMode)
        assertEquals(BoardMode.Arrivals, boards.requests[1].mode)
    }

    @Test
    fun distanceIsOmittedWithoutAFix() = runTest(dispatcher) {
        val vm = viewModel(location = NoFix())
        advanceUntilIdle()
        val content = vm.uiState.value as StationBoardUiState.Content
        assertNull(content.header.distanceMetres)
    }

    @Test
    fun tickAtFiveSecondsSetsStillLoading() = runTest(dispatcher) {
        val boards = FakeBoard(hang = true)
        val vm = viewModel(boards = boards)
        dispatcher.scheduler.runCurrent()
        val loading = vm.uiState.value as StationBoardUiState.Content
        assertEquals("Loading", loading.header.freshnessSlot)
        advanceTimeBy(5_000)
        dispatcher.scheduler.runCurrent()
        val still = vm.uiState.value as StationBoardUiState.Content
        assertEquals("Still loading\u2026", still.header.freshnessSlot)
    }

    @Test
    fun timingRecordsColdWithoutLatOrLon() = runTest(dispatcher) {
        val sink = RecordingSink()
        val vm = viewModel(recorder = BoardTimingRecorder(enabled = true, sink = sink))
        advanceUntilIdle()
        val line = sink.lines.single()
        assertTrue(line.contains("tap_to_first_board"))
        assertTrue(line.contains("kind=cold"))
        assertTrue(line.contains("crs=BHM"))
        assertFalse(line.contains("lat", ignoreCase = true))
        assertFalse(line.contains("lon", ignoreCase = true))
        assertTrue(vm.uiState.value is StationBoardUiState.Content)
    }

    @Test
    fun disabledRecorderWritesNothing() = runTest(dispatcher) {
        val sink = RecordingSink()
        viewModel(recorder = BoardTimingRecorder(enabled = false, sink = sink))
        advanceUntilIdle()
        assertTrue(sink.lines.isEmpty())
    }

    @Test
    fun firstLoadFailureIsFirstLoadError() = runTest(dispatcher) {
        val boards = FakeBoard(failure = BoardFailure.Network)
        val vm = viewModel(boards = boards)
        advanceUntilIdle()
        val message = vm.uiState.value as StationBoardUiState.Message
        assertEquals(MessageKind.FirstLoadError, message.kind)
    }

    @Test
    fun unavailableReasonIsNotReady() = runTest(dispatcher) {
        val boards = FakeBoard(failure = BoardFailure.Locked)
        val vm = viewModel(boards = boards)
        advanceUntilIdle()
        val message = vm.uiState.value as StationBoardUiState.Message
        assertEquals(MessageKind.NotReady, message.kind)
    }

    private fun viewModel(
        crs: String = "BHM",
        boards: FakeBoard = FakeBoard(),
        location: LocationProvider = NoFix(),
        recorder: BoardTimingRecorder = BoardTimingRecorder(enabled = true, sink = RecordingSink()),
    ) = StationBoardViewModel(
        crsCode = crs,
        stationRepository = FakeStations(),
        boardRepository = boards,
        locationProvider = location,
        timingRecorder = recorder,
        now = { now.plusNanos(dispatcher.scheduler.currentTime * 1_000_000L) },
        elapsedRealtimeMs = { dispatcher.scheduler.currentTime },
        delayMs = { ms -> kotlinx.coroutines.delay(ms) },
    )

    private fun assertQueryOnlyCrsAndMode(request: BoardRequest) {
        assertNull(request.toCrs)
        assertNull(request.after)
        assertNull(request.before)
        assertNull(request.limit)
        assertEquals("BHM", request.crs)
    }

    private class RecordingSink : BoardTimingSink {
        val lines = mutableListOf<String>()
        override fun log(line: String) {
            lines += line
        }
    }

    private class NoFix : LocationProvider {
        override suspend fun currentLocation(forceRefresh: Boolean): UserLocation? = null
    }

    private class FakeBoard(
        private val answers: MutableMap<BoardMode, BoardAnswer> = mutableMapOf(
            BoardMode.Departures to upcomingAnswer(),
            BoardMode.Arrivals to upcomingAnswer(),
        ),
        private val failure: BoardFailure? = null,
        private val hang: Boolean = false,
    ) : BoardRepository {
        val requests = mutableListOf<BoardRequest>()

        override suspend fun board(request: BoardRequest): BoardResult {
            requests += request
            if (hang) kotlinx.coroutines.awaitCancellation()
            failure?.let { return BoardResult.Failure(it) }
            return BoardResult.Success(answers.getValue(request.mode))
        }

        override suspend fun callingPoints(serviceGuid: String, runDate: String): CallingPointsResult =
            CallingPointsResult.NotFound
    }

    private class FakeStations : StationRepository {
        private val stations = listOf(
            Station(
                crsCode = "BHM",
                name = "Birmingham New Street",
                latitude = 52.4778,
                longitude = -1.9002,
                operatorName = "West Midlands Trains",
                operatorCode = "LM",
            ),
            Station(
                crsCode = "WVH",
                name = "Wolverhampton",
                latitude = 52.587,
                longitude = -2.12,
                operatorName = "West Midlands Trains",
                operatorCode = "LM",
            ),
        )

        override suspend fun ensureImported() = Unit
        override suspend fun count(): Int = stations.size
        override suspend fun getByCrs(crs: String): Station? =
            stations.firstOrNull { it.crsCode.equals(crs.trim(), ignoreCase = true) }

        override suspend fun search(query: String): List<Station> = stations
        override suspend fun getAll(): List<Station> = stations
        override suspend fun getNearby(lat: Double, lng: Double, limit: Int): List<StationWithDistance> =
            emptyList()
    }

    companion object {
        private fun upcomingAnswer() = BoardAnswer(
            calendarDate = "261214",
            crs = "BHM",
            trains = listOf(
                BoardTrain(
                    serviceGuid = "g1",
                    originCrs = "WVH",
                    destCrs = "BHM",
                    statusLabel = StatusLabel.OnTime,
                    problem = false,
                    board = BoardStopTimes(
                        publicDep = "1000",
                        forecastDep = "1000",
                        publicArr = "1000",
                        forecastArr = "1000",
                        platform = "4",
                    ),
                ),
            ),
        )

        private fun emptyAnswer() = BoardAnswer(
            calendarDate = "261214",
            crs = "BHM",
            trains = emptyList(),
        )
    }
}
