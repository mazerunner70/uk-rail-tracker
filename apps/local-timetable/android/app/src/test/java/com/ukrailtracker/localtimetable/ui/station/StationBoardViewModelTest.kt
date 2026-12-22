package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.data.cache.BoardCache
import com.ukrailtracker.localtimetable.data.cache.ChipDismissalStore
import com.ukrailtracker.localtimetable.data.local.datastore.BoardFavouritesAccess
import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.geo.GeoUtils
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
import com.ukrailtracker.localtimetable.domain.session.BoardFilter
import com.ukrailtracker.localtimetable.domain.session.BoardPane
import com.ukrailtracker.localtimetable.domain.session.ExpandStatus
import com.ukrailtracker.localtimetable.domain.session.Freshness
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import com.ukrailtracker.localtimetable.domain.timing.BoardTimingRecorder
import com.ukrailtracker.localtimetable.domain.timing.BoardTimingSink
import java.io.File
import java.time.ZonedDateTime
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
        assertFirstPage(request)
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
        assertFirstPage(boards.requests.last())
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
        boards.requests.forEach(::assertFirstPage)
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
    fun closestStationHeaderShowsYouAreHereWhenTheFixIsGood() = runTest(dispatcher) {
        val location = FixedFix(
            UserLocation(
                latitude = 52.4778,
                longitude = -1.9002,
                accuracyMetres = 20f,
                epochMs = now.toInstant().toEpochMilli(),
            ),
        )
        val vm = viewModel(crs = "BHM", location = location)
        advanceUntilIdle()
        val header = (vm.uiState.value as StationBoardUiState.Content).header
        assertTrue(header.youAreHere)
        assertTrue(HeaderSubtitle.format(header).contains("You're here"))
        assertFalse(HeaderSubtitle.format(header).contains("0 m"))
    }

    @Test
    fun secondClosestFromSearchShowsDistanceWithoutYouAreHere() = runTest(dispatcher) {
        val location = FixedFix(
            UserLocation(
                latitude = 52.4778,
                longitude = -1.9002,
                accuracyMetres = 20f,
                epochMs = now.toInstant().toEpochMilli(),
            ),
        )
        val vm = viewModel(crs = "WVH", location = location)
        advanceUntilIdle()
        val header = (vm.uiState.value as StationBoardUiState.Content).header
        assertFalse(header.youAreHere)
        assertTrue((header.distanceMetres ?: 0) > 0)
        assertFalse(HeaderSubtitle.format(header).contains("You're here"))
        assertTrue(HeaderSubtitle.format(header).startsWith("WVH · "))
    }

    @Test
    fun missingFixLeavesHeaderAsCrsOnly() = runTest(dispatcher) {
        val vm = viewModel(location = NoFix())
        advanceUntilIdle()
        val header = (vm.uiState.value as StationBoardUiState.Content).header
        assertNull(header.distanceMetres)
        assertFalse(header.youAreHere)
        assertEquals("BHM", HeaderSubtitle.format(header))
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
        boards.requests.forEach(::assertFirstPage)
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
        boards.requests.forEach(::assertFirstPage)
        val json = File(cache.storageDirectory(), "BHM.json").readText()
        assertFalse(json.contains("\"lat\""))
        assertFalse(json.contains("\"lon\""))
        assertFalse(json.contains("latitude", ignoreCase = true))
        assertFalse(json.contains("longitude", ignoreCase = true))
    }

    @Test
    fun liveLoadStillSendsCrsAndModeOnly() = runTest(dispatcher) {
        val boards = FakeBoard()
        viewModel(boards = boards)
        advanceUntilIdle()
        val request = boards.requests.single()
        assertFirstPage(request)
        assertEquals(BoardMode.Departures, request.mode)
    }

    @Test
    fun chipAndShowMoreSendThePlannedWindow() = runTest(dispatcher) {
        val boards = FakeBoard()
        val vm = viewModel(boards = boards)
        advanceUntilIdle()
        vm.onEvent(BoardEvent.FilterChanged(BoardFilter.Next60, now))
        advanceUntilIdle()
        val next60 = boards.requests.last()
        assertEquals("0900", next60.after)
        assertEquals("1001", next60.before)
        assertNull(next60.limit)
        vm.onEvent(BoardEvent.FilterChanged(BoardFilter.All, now))
        advanceUntilIdle()
        vm.onEvent(BoardEvent.ShowMore(now))
        advanceUntilIdle()
        assertEquals(20, boards.requests.last().limit)
        assertEquals("0900", boards.requests.last().after)
    }

    @Test
    fun towardStarIssuesOneRequestPerFavourite() = runTest(dispatcher) {
        val favourites = FakeFavourites(listOf("WVH", "COV"))
        val boards = FakeBoard()
        val vm = viewModel(boards = boards, favourites = favourites)
        advanceUntilIdle()
        vm.onEvent(BoardEvent.FilterChanged(BoardFilter.TowardStar, now))
        advanceUntilIdle()
        val toward = boards.requests.filter { it.toCrs != null }
        assertEquals(setOf("WVH", "COV"), toward.map { it.toCrs }.toSet())
        toward.forEach { request ->
            assertEquals(1, listOfNotNull(request.toCrs).size)
        }
    }

    @Test
    fun stripOpenAddsTheStripPlan() = runTest(dispatcher) {
        val boards = FakeBoard()
        val vm = viewModel(boards = boards)
        advanceUntilIdle()
        val before = boards.requests.size
        vm.onEvent(BoardEvent.StripToggled(now))
        advanceUntilIdle()
        assertTrue(boards.requests.size > before)
        assertTrue(boards.requests.any { it.before == "0900" && it.after == "0800" })
    }

    @Test
    fun pollReissuesTheCurrentPlan() = runTest(dispatcher) {
        val boards = FakeBoard()
        val vm = viewModel(boards = boards)
        advanceUntilIdle()
        vm.onScreenStarted()
        dispatcher.scheduler.runCurrent()
        val first = boards.requests.size
        advanceTimeBy(15_000)
        dispatcher.scheduler.runCurrent()
        assertTrue(boards.requests.size > first)
        boards.requests.forEach(::assertFirstPage)
        vm.onScreenStopped()
    }

    @Test
    fun callingPointsLoadOnFirstExpandAndNotOnRefreshOfALoadedRow() = runTest(dispatcher) {
        val boards = FakeBoard()
        val vm = viewModel(boards = boards)
        advanceUntilIdle()
        vm.onEvent(BoardEvent.RowToggled("g1", "261214"))
        advanceUntilIdle()
        assertEquals(1, boards.callingPointCalls)
        vm.onEvent(BoardEvent.RefreshRequested(now))
        advanceUntilIdle()
        assertEquals(1, boards.callingPointCalls)
        val content = vm.uiState.value as StationBoardUiState.Content
        assertEquals(ExpandStatus.Failed, content.expansions.values.single().status)
    }

    @Test
    fun pickerResultSetsCallingAtAndBackKeepsThePreviousFilter() = runTest(dispatcher) {
        val boards = FakeBoard()
        val vm = viewModel(boards = boards)
        advanceUntilIdle()
        vm.onEvent(BoardEvent.CallingAtTapped(now))
        advanceUntilIdle()
        assertTrue(vm.openCallingAtPicker.value)
        val before = vm.uiState.value as StationBoardUiState.Content
        assertEquals(BoardFilter.All, before.chips.first { it.selected }.kind.let {
            when (it) {
                ChipKind.All -> BoardFilter.All
                else -> BoardFilter.CallingAt
            }
        })
        vm.applyPendingCallingAt("WVH")
        advanceUntilIdle()
        val calling = boards.requests.last()
        assertEquals("WVH", calling.toCrs)
        val afterPick = vm.uiState.value as StationBoardUiState.Content
        assertTrue(afterPick.chips.any { it.kind == ChipKind.CallingAt && it.selected })
    }

    @Test
    fun pinTogglesOnceAndResetOnReturnRestoresDeparturesAll() = runTest(dispatcher) {
        val favourites = FakeFavourites(emptyList())
        val vm = viewModel(favourites = favourites)
        advanceUntilIdle()
        vm.onEvent(BoardEvent.PinToggled(now))
        advanceUntilIdle()
        assertEquals(1, favourites.toggleCount)
        vm.onEvent(BoardEvent.ModeChanged(BoardMode.Arrivals, now))
        advanceUntilIdle()
        vm.resetVisit()
        advanceUntilIdle()
        val content = vm.uiState.value as StationBoardUiState.Content
        assertEquals(BoardMode.Departures, content.mode)
        assertTrue(content.chips.any { it.kind == ChipKind.All && it.selected })
    }

    @Test
    fun hungPreResetAnswerDoesNotPaintTheNewVisit() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val boards = FakeBoard(
            answers = mutableMapOf(
                BoardMode.Departures to upcomingAnswer(guid = "g-old"),
                BoardMode.Arrivals to upcomingAnswer(guid = "g-old"),
            ),
            awaitGate = gate,
        )
        val vm = viewModel(boards = boards)
        advanceUntilIdle()
        assertEquals(1, boards.requests.size)
        boards.answers[BoardMode.Departures] = upcomingAnswer(guid = "g-new")
        boards.answers[BoardMode.Arrivals] = upcomingAnswer(guid = "g-new")
        vm.resetVisit()
        advanceUntilIdle()
        val afterReset = vm.uiState.value as StationBoardUiState.Content
        assertEquals(listOf("g-new"), afterReset.rows.map { it.serviceGuid })
        gate.complete(Unit)
        advanceUntilIdle()
        val afterLate = vm.uiState.value as StationBoardUiState.Content
        assertEquals(listOf("g-new"), afterLate.rows.map { it.serviceGuid })
        assertTrue(boards.requests.size >= 2)
    }

    @Test
    fun callingPointsLoadedDoesNotChangeTheBoard() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val before = vm.uiState.value as StationBoardUiState.Content
        vm.onEvent(
            BoardEvent.CallingPointsLoaded(
                "g1",
                "261214",
                CallingPointsResult.NotFound,
            ),
        )
        advanceUntilIdle()
        val after = vm.uiState.value as StationBoardUiState.Content
        assertEquals(before.rows.map { it.key }, after.rows.map { it.key })
        assertEquals(BoardPane.Rows, after.pane)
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
        favourites: BoardFavouritesAccess? = null,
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
        favouritesStore = favourites,
    )

    private fun assertFirstPage(request: BoardRequest) {
        assertNull(request.toCrs)
        assertEquals("0900", request.after)
        assertNull(request.before)
        assertEquals(10, request.limit)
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

    private class FixedFix(private val fix: UserLocation) : LocationProvider {
        override suspend fun currentLocation(forceRefresh: Boolean): UserLocation = fix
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
        val answers: MutableMap<BoardMode, BoardAnswer> = mutableMapOf(
            BoardMode.Departures to upcomingAnswer(),
            BoardMode.Arrivals to upcomingAnswer(),
        ),
        var failure: BoardFailure? = null,
        private val hang: Boolean = false,
        var hangNext: Boolean = false,
        private val awaitGate: CompletableDeferred<Unit>? = null,
    ) : BoardRepository {
        val requests = mutableListOf<BoardRequest>()
        var callingPointCalls: Int = 0
        private var gatedCalls: Int = 0

        override suspend fun board(request: BoardRequest): BoardResult {
            requests += request
            failure?.let { return BoardResult.Failure(it) }
            val snapshot = answers.getValue(request.mode)
            val gate = awaitGate
            if (gate != null && gatedCalls == 0) {
                gatedCalls += 1
                gate.await()
            }
            if (hang || hangNext) kotlinx.coroutines.awaitCancellation()
            return BoardResult.Success(snapshot)
        }

        override suspend fun callingPoints(serviceGuid: String, runDate: String): CallingPointsResult {
            callingPointCalls += 1
            return CallingPointsResult.NotFound
        }
    }

    private class FakeFavourites(
        initial: List<String>,
    ) : BoardFavouritesAccess {
        private val ordered = MutableStateFlow(initial)
        var toggleCount: Int = 0
        override val orderedFavouritesFlow: Flow<List<String>> = ordered
        override suspend fun getOrderedFavourites(): List<String> = ordered.value
        override suspend fun toggle(crs: String): Boolean {
            toggleCount += 1
            val code = crs.trim().uppercase()
            val next = ordered.value.toMutableList()
            val pinned = if (code in next) {
                next.remove(code)
                false
            } else {
                next.add(0, code)
                true
            }
            ordered.value = next
            return pinned
        }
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
            stations
                .map { station ->
                    StationWithDistance(
                        station = station,
                        distanceMetres = GeoUtils.haversineMetres(
                            lat, lng, station.latitude, station.longitude,
                        ),
                    )
                }
                .sortedWith(
                    compareBy<StationWithDistance> { it.distanceMetres }
                        .thenBy { it.station.crsCode.trim().uppercase() },
                )
                .take(limit)
    }

    companion object {
        private fun upcomingAnswer(guid: String = "g1") = BoardAnswer(
            calendarDate = "261214",
            crs = "BHM",
            trains = listOf(
                BoardTrain(
                    serviceGuid = guid,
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
