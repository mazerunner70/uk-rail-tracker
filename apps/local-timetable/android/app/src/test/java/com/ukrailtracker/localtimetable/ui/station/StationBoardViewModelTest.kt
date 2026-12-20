package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.data.cache.BoardCache
import com.ukrailtracker.localtimetable.data.cache.ChipDismissalStore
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
import com.ukrailtracker.localtimetable.domain.session.BoardPane
import com.ukrailtracker.localtimetable.domain.session.Freshness
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import com.ukrailtracker.localtimetable.domain.timing.BoardTimingRecorder
import com.ukrailtracker.localtimetable.domain.timing.BoardTimingSink
import java.io.File
import java.time.ZonedDateTime
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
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
    private val cacheDirs = mutableListOf<File>()

    @Before
    fun setMain() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun reset() {
        Dispatchers.resetMain()
        cacheDirs.forEach { dir ->
            dir.listFiles()?.forEach { it.delete() }
            dir.delete()
        }
        cacheDirs.clear()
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

    @Test
    fun savedCopyPaintsCachedBeforeTheRepositoryFinishes() = runTest(dispatcher) {
        val cache = fakeCache()
        cache.write("BHM", "261214", upcomingAnswer(), now)
        val boards = FakeBoard(hang = true)
        val vm = viewModel(boards = boards, cache = cache)
        dispatcher.scheduler.runCurrent()
        val content = vm.uiState.value as StationBoardUiState.Content
        assertEquals(BoardPane.Rows, content.pane)
        assertEquals(Freshness.Cached, content.freshness?.state)
        assertEquals(1, boards.requests.size)
        assertEquals(1, content.rows.size)
    }

    @Test
    fun missingCopyStaysLoadingUntilTheLiveAnswer() = runTest(dispatcher) {
        val boards = FakeBoard(hang = true)
        val vm = viewModel(boards = boards, cache = fakeCache())
        dispatcher.scheduler.runCurrent()
        val loading = vm.uiState.value as StationBoardUiState.Content
        assertEquals(BoardPane.Loading, loading.pane)
        assertNull(loading.freshness)
        assertEquals(1, boards.requests.size)
    }

    @Test
    fun delayedCacheWriteStillPaints() = runTest(dispatcher) {
        val cache = fakeCache()
        val vm = viewModel(cache = cache)
        dispatcher.scheduler.runCurrent()
        val content = vm.uiState.value as StationBoardUiState.Content
        assertEquals(BoardPane.Rows, content.pane)
        assertEquals(1, content.rows.size)
        advanceUntilIdle()
        assertTrue(File(cache.storageDirectory(), "BHM.json").isFile)
    }

    @Test
    fun delayedLocationLookupStillPaints() = runTest(dispatcher) {
        val cache = fakeCache()
        cache.write("BHM", "261214", upcomingAnswer(), now)
        val location = DelayedFix()
        val boards = FakeBoard(hang = true)
        val vm = viewModel(boards = boards, cache = cache, location = location)
        dispatcher.scheduler.runCurrent()
        val content = vm.uiState.value as StationBoardUiState.Content
        assertEquals(BoardPane.Rows, content.pane)
        assertEquals(Freshness.Cached, content.freshness?.state)
        assertNull(content.header.distanceMetres)
        location.release(UserLocation(52.48, -1.90))
        dispatcher.scheduler.runCurrent()
        val painted = vm.uiState.value as StationBoardUiState.Content
        assertTrue((painted.header.distanceMetres ?: 0) > 0)
    }

    @Test
    fun pollIntervalStaysInsideTwelveToEighteenSeconds() = runTest(dispatcher) {
        val boards = FakeBoard()
        val vm = viewModel(boards = boards)
        advanceUntilIdle()
        vm.onScreenStarted()
        dispatcher.scheduler.runCurrent()
        assertEquals(1, boards.requests.size)
        advanceTimeBy(12_000)
        dispatcher.scheduler.runCurrent()
        assertEquals(1, boards.requests.size)
        advanceTimeBy(3_000)
        dispatcher.scheduler.runCurrent()
        assertEquals(2, boards.requests.size)
        advanceTimeBy(3_000)
        dispatcher.scheduler.runCurrent()
        assertEquals(2, boards.requests.size)
        vm.onScreenStopped()
    }

    @Test
    fun hiddenForOneHundredTwentySecondsIssuesNoRepositoryCalls() = runTest(dispatcher) {
        val boards = FakeBoard()
        val vm = viewModel(boards = boards)
        advanceUntilIdle()
        vm.onScreenStarted()
        dispatcher.scheduler.runCurrent()
        val afterStart = boards.requests.size
        vm.onScreenStopped()
        advanceTimeBy(120_000)
        dispatcher.scheduler.runCurrent()
        assertEquals(afterStart, boards.requests.size)
    }

    @Test
    fun inFlightPollDoesNotStartASecondRequest() = runTest(dispatcher) {
        val boards = FakeBoard()
        val vm = viewModel(boards = boards)
        advanceUntilIdle()
        vm.onScreenStarted()
        dispatcher.scheduler.runCurrent()
        boards.hangNext = true
        vm.onEvent(BoardEvent.RefreshRequested(clockNow()))
        dispatcher.scheduler.runCurrent()
        assertEquals(2, boards.requests.size)
        advanceTimeBy(15_000)
        dispatcher.scheduler.runCurrent()
        assertEquals(2, boards.requests.size)
        vm.onScreenStopped()
    }

    @Test
    fun failedTickMarksStaleAndTheNextTickRetries() = runTest(dispatcher) {
        val boards = FakeBoard()
        val vm = viewModel(boards = boards)
        advanceUntilIdle()
        vm.onScreenStarted()
        dispatcher.scheduler.runCurrent()
        boards.failure = BoardFailure.Network
        advanceTimeBy(15_000)
        dispatcher.scheduler.runCurrent()
        val stale = vm.uiState.value as StationBoardUiState.Content
        assertEquals(Freshness.Stale, stale.freshness?.state)
        assertEquals(1, stale.rows.size)
        boards.failure = null
        advanceTimeBy(15_000)
        dispatcher.scheduler.runCurrent()
        assertEquals(3, boards.requests.size)
        val live = vm.uiState.value as StationBoardUiState.Content
        assertEquals(Freshness.Live, live.freshness?.state)
        vm.onScreenStopped()
    }

    @Test
    fun returnWithinFifteenSecondsIssuesNoImmediateRefresh() = runTest(dispatcher) {
        val boards = FakeBoard()
        val vm = viewModel(boards = boards)
        advanceUntilIdle()
        vm.onScreenStarted()
        dispatcher.scheduler.runCurrent()
        vm.onScreenStopped()
        advanceTimeBy(10_000)
        dispatcher.scheduler.runCurrent()
        vm.onScreenStarted()
        dispatcher.scheduler.runCurrent()
        assertEquals(1, boards.requests.size)
        vm.onScreenStopped()
    }

    @Test
    fun returnAfterMoreThanFifteenSecondsStartsOneRefresh() = runTest(dispatcher) {
        val boards = FakeBoard()
        val vm = viewModel(boards = boards)
        advanceUntilIdle()
        vm.onScreenStarted()
        dispatcher.scheduler.runCurrent()
        vm.onScreenStopped()
        advanceTimeBy(16_000)
        dispatcher.scheduler.runCurrent()
        vm.onScreenStarted()
        dispatcher.scheduler.runCurrent()
        assertEquals(2, boards.requests.size)
        vm.onScreenStopped()
    }

    @Test
    fun pollAndRefreshQueryStringsCarryCrsAndModeOnly() = runTest(dispatcher) {
        val boards = FakeBoard()
        val vm = viewModel(boards = boards)
        advanceUntilIdle()
        vm.onScreenStarted()
        dispatcher.scheduler.runCurrent()
        vm.onEvent(BoardEvent.RefreshRequested(clockNow()))
        dispatcher.scheduler.runCurrent()
        advanceTimeBy(15_000)
        dispatcher.scheduler.runCurrent()
        assertTrue(boards.requests.size >= 2)
        boards.requests.forEach(::assertQueryOnlyCrsAndMode)
        boards.requests.forEach { request ->
            assertNull(request.toCrs)
            assertFalse(request.toString().contains("lat", ignoreCase = true))
            assertFalse(request.toString().contains("lon", ignoreCase = true))
        }
        vm.onScreenStopped()
    }

    @Test
    fun dismissalSurvivesANewViewModelInTheSameProcess() = runTest(dispatcher) {
        val store = ChipDismissalStore()
        val boards = FakeBoard(
            answers = mutableMapOf(
                BoardMode.Departures to cancelledAnswer(),
                BoardMode.Arrivals to cancelledAnswer(),
            ),
        )
        val first = viewModel(boards = boards, store = store)
        advanceUntilIdle()
        val shown = first.uiState.value as StationBoardUiState.Content
        assertEquals("Disruption affecting Birmingham New Street", shown.chip?.text)
        first.onEvent(BoardEvent.ChipDismissed)
        dispatcher.scheduler.runCurrent()
        val hidden = first.uiState.value as StationBoardUiState.Content
        assertNull(hidden.chip)
        val second = viewModel(boards = FakeBoard(
            answers = mutableMapOf(
                BoardMode.Departures to cancelledAnswer(),
                BoardMode.Arrivals to cancelledAnswer(),
            ),
        ), store = store)
        advanceUntilIdle()
        val again = second.uiState.value as StationBoardUiState.Content
        assertNull(again.chip)
    }

    @Test
    fun cacheJsonAndBoardQueryHaveNoLatitudeOrLongitude() = runTest(dispatcher) {
        val cache = fakeCache()
        val boards = FakeBoard()
        viewModel(boards = boards, cache = cache)
        advanceUntilIdle()
        boards.requests.forEach(::assertQueryOnlyCrsAndMode)
        val json = File(cache.storageDirectory(), "BHM.json").readText()
        assertFalse(json.contains("\"lat\""))
        assertFalse(json.contains("\"lon\""))
        assertFalse(json.contains("latitude", ignoreCase = true))
        assertFalse(json.contains("longitude", ignoreCase = true))
    }

    @Test
    fun unknownCrsReadsNoCache() = runTest(dispatcher) {
        val cache = fakeCache()
        val boards = FakeBoard()
        val vm = viewModel(crs = "ZZZ", boards = boards, cache = cache)
        advanceUntilIdle()
        assertEquals(StationBoardUiState.NotFound, vm.uiState.value)
        assertTrue(boards.requests.isEmpty())
        assertEquals(0, cache.readCount)
    }

    @Test
    fun warmCopyRecordsWarmTiming() = runTest(dispatcher) {
        val cache = fakeCache()
        cache.write("BHM", "261214", upcomingAnswer(), now)
        val sink = RecordingSink()
        viewModel(
            boards = FakeBoard(hang = true),
            cache = cache,
            recorder = BoardTimingRecorder(enabled = true, sink = sink),
        )
        dispatcher.scheduler.runCurrent()
        val line = sink.lines.single()
        assertTrue(line.contains("kind=warm"))
        assertTrue(line.contains("crs=BHM"))
    }

    private fun clockNow(): ZonedDateTime =
        now.plusNanos(dispatcher.scheduler.currentTime * 1_000_000L)

    private fun fakeCache(): FakeCache {
        val directory = File("build/board-cache-vm-test/${UUID.randomUUID()}")
        directory.mkdirs()
        cacheDirs += directory
        return FakeCache(directory)
    }

    private fun viewModel(
        crs: String = "BHM",
        boards: FakeBoard = FakeBoard(),
        location: LocationProvider = NoFix(),
        recorder: BoardTimingRecorder = BoardTimingRecorder(enabled = true, sink = RecordingSink()),
        cache: BoardCache? = null,
        store: ChipDismissalStore = ChipDismissalStore(),
    ) = StationBoardViewModel(
        crsCode = crs,
        stationRepository = FakeStations(),
        boardRepository = boards,
        locationProvider = location,
        timingRecorder = recorder,
        now = { clockNow() },
        elapsedRealtimeMs = { dispatcher.scheduler.currentTime },
        delayMs = { ms -> kotlinx.coroutines.delay(ms) },
        boardCache = cache,
        chipDismissalStore = store,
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

    private class DelayedFix : LocationProvider {
        private val hold = CompletableDeferred<UserLocation?>()
        override suspend fun currentLocation(forceRefresh: Boolean): UserLocation? = hold.await()
        fun release(fix: UserLocation) {
            hold.complete(fix)
        }
    }

    private class FakeCache(directory: File) : BoardCache(directory) {
        var readCount: Int = 0
        var writeCount: Int = 0

        override fun read(crs: String, serviceDate: String) = super.read(crs, serviceDate).also {
            readCount += 1
        }

        override fun write(
            crs: String,
            serviceDate: String,
            answer: BoardAnswer,
            fetchedAt: ZonedDateTime,
            lastOpenedAt: ZonedDateTime,
        ): Boolean {
            writeCount += 1
            return super.write(crs, serviceDate, answer, fetchedAt, lastOpenedAt)
        }
    }

    private class FakeBoard(
        private val answers: MutableMap<BoardMode, BoardAnswer> = mutableMapOf(
            BoardMode.Departures to upcomingAnswer(),
            BoardMode.Arrivals to upcomingAnswer(),
        ),
        var failure: BoardFailure? = null,
        private val hang: Boolean = false,
        var hangNext: Boolean = false,
    ) : BoardRepository {
        val requests = mutableListOf<BoardRequest>()

        override suspend fun board(request: BoardRequest): BoardResult {
            requests += request
            if (hang || hangNext) kotlinx.coroutines.awaitCancellation()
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

        private fun cancelledAnswer() = BoardAnswer(
            calendarDate = "261214",
            crs = "BHM",
            trains = listOf(
                BoardTrain(
                    serviceGuid = "g1",
                    originCrs = "WVH",
                    destCrs = "BHM",
                    statusLabel = StatusLabel.Cancelled,
                    problem = true,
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
    }
}
