package com.ukrailtracker.localtimetable.ui.nearby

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
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import com.ukrailtracker.localtimetable.domain.usecase.GetNearbyStationsUseCase
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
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
class NearbyViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val now = ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, LondonServiceDayClock.LONDON)
    private val nowMs = now.toInstant().toEpochMilli()

    @Before
    fun setMain() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun reset() {
        Dispatchers.resetMain()
    }

    @Test
    fun listPaintsWhenTheBoardClientThrows() = runTest(dispatcher) {
        val boards = FakeBoard(throwOnBoard = true)
        val vm = viewModel(boards = boards)
        vm.onPermissionGranted()
        advanceUntilIdle()
        val content = vm.uiState.value as NearbyUiState.Content
        assertEquals("BHM", content.closest.crsCode)
        assertNull(content.closest.peekLine)
    }

    @Test
    fun distanceLabelsUseGeoUtils() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onPermissionGranted()
        advanceUntilIdle()
        val content = vm.uiState.value as NearbyUiState.Content
        assertEquals(GeoUtils.formatDistance(0.0), content.closest.distanceLabel)
        assertTrue(content.others.single().distanceLabel.contains("km") || content.others.single().distanceLabel.endsWith(" m"))
    }

    @Test
    fun youAreHereWhenClosestFixIsGood() = runTest(dispatcher) {
        val vm = viewModel(location = goodFixAtBirmingham())
        vm.onPermissionGranted()
        advanceUntilIdle()
        val content = vm.uiState.value as NearbyUiState.Content
        assertTrue(content.closest.youAreHere)
        content.others.forEach { assertFalse(it.youAreHere) }
    }

    @Test
    fun youAreHereIsFalseWhenAccuracyMissing() = runTest(dispatcher) {
        val vm = viewModel(
            location = FixedFix(
                UserLocation(52.4778, -1.9002, accuracyMetres = null, epochMs = nowMs),
            ),
        )
        vm.onPermissionGranted()
        advanceUntilIdle()
        val content = vm.uiState.value as NearbyUiState.Content
        assertFalse(content.closest.youAreHere)
    }

    @Test
    fun peekRequestIsDeparturesLimitThreeAfterNow() = runTest(dispatcher) {
        val boards = FakeBoard(answer = upcomingAnswer())
        val vm = viewModel(boards = boards)
        vm.onPermissionGranted()
        advanceUntilIdle()
        val request = boards.requests.single()
        assertEquals(BoardMode.Departures, request.mode)
        assertEquals(3, request.limit)
        assertEquals("0900", request.after)
        assertNull(request.toCrs)
        assertEquals("BHM", request.crs)
        val content = vm.uiState.value as NearbyUiState.Content
        assertEquals("10:00 · Wolverhampton · 4", content.closest.peekLine)
    }

    @Test
    fun listContentPublishesBeforePeekCompletes() = runTest(dispatcher) {
        val boards = FakeBoard(hang = true)
        val vm = viewModel(boards = boards)
        vm.onPermissionGranted()
        dispatcher.scheduler.runCurrent()
        val content = vm.uiState.value as NearbyUiState.Content
        assertEquals("BHM", content.closest.crsCode)
        assertNull(content.closest.peekLine)
        assertEquals(1, boards.requests.size)
        vm.onLeaveNearby()
    }

    @Test
    fun sameClosestDoesNotReRequestPeekAcrossMinutes() = runTest(dispatcher) {
        val boards = FakeBoard(answer = upcomingAnswer())
        val vm = viewModel(boards = boards)
        vm.onPermissionGranted()
        advanceUntilIdle()
        assertEquals(1, boards.requests.size)
        vm.refresh()
        advanceUntilIdle()
        advanceTimeBy(5 * 60_000)
        vm.refresh()
        advanceUntilIdle()
        assertEquals(1, boards.requests.size)
    }

    @Test
    fun closestChangeCancelsAndRestartsPeek() = runTest(dispatcher) {
        val location = MutableFix(goodFixAtBirminghamLocation())
        val boards = FakeBoard(answer = upcomingAnswer(), hangFirst = true)
        val vm = viewModel(location = location, boards = boards)
        vm.onPermissionGranted()
        dispatcher.scheduler.runCurrent()
        assertEquals(1, boards.requests.size)
        assertEquals("BHM", boards.requests.single().crs)
        location.fix = goodFixAtWolverhampton()
        vm.refresh()
        dispatcher.scheduler.runCurrent()
        assertEquals(2, boards.requests.size)
        assertEquals("WVH", boards.requests.last().crs)
        vm.onLeaveNearby()
    }

    @Test
    fun leaveCancelsPeek() = runTest(dispatcher) {
        val boards = FakeBoard(hang = true)
        val vm = viewModel(boards = boards)
        vm.onPermissionGranted()
        dispatcher.scheduler.runCurrent()
        assertEquals(1, boards.requests.size)
        vm.onLeaveNearby()
        dispatcher.scheduler.runCurrent()
        val content = vm.uiState.value as NearbyUiState.Content
        assertNull(content.closest.peekLine)
    }

    @Test
    fun failureOmitsPeekAndKeepsTheList() = runTest(dispatcher) {
        val boards = FakeBoard(failure = BoardFailure.Network)
        val vm = viewModel(boards = boards)
        vm.onPermissionGranted()
        advanceUntilIdle()
        val content = vm.uiState.value as NearbyUiState.Content
        assertEquals("BHM", content.closest.crsCode)
        assertNull(content.closest.peekLine)
    }

    @Test
    fun allCancelledOmitsPeek() = runTest(dispatcher) {
        val boards = FakeBoard(answer = cancelledAnswer())
        val vm = viewModel(boards = boards)
        vm.onPermissionGranted()
        advanceUntilIdle()
        val content = vm.uiState.value as NearbyUiState.Content
        assertNull(content.closest.peekLine)
    }

    @Test
    fun equalDistanceTieBreaksByCrsAscending() = runTest(dispatcher) {
        val vm = viewModel(catalogue = FakeCatalogue(listOf(wolverhampton(), birmingham()), forceEqualDistance = true))
        vm.onPermissionGranted()
        advanceUntilIdle()
        val content = vm.uiState.value as NearbyUiState.Content
        assertEquals("BHM", content.closest.crsCode)
        assertEquals("WVH", content.others.single().crsCode)
    }

    @Test
    fun permissionDeniedAndUnavailableKeepNamedStates() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onNeedsPermission()
        assertEquals(NearbyUiState.NeedsPermission, vm.uiState.value)
        vm.onPermissionDenied()
        assertEquals(NearbyUiState.PermissionDenied, vm.uiState.value)
        val unavailable = viewModel(location = NoFix())
        unavailable.onPermissionGranted()
        advanceUntilIdle()
        assertEquals(NearbyUiState.LocationUnavailable, unavailable.uiState.value)
    }

    private fun viewModel(
        location: LocationProvider = goodFixAtBirmingham(),
        catalogue: FakeCatalogue = FakeCatalogue(listOf(birmingham(), wolverhampton())),
        boards: FakeBoard = FakeBoard(answer = upcomingAnswer()),
    ): NearbyViewModel {
        val useCase = GetNearbyStationsUseCase(location, catalogue)
        return NearbyViewModel(
            getNearbyStations = useCase,
            boardRepository = boards,
            stationRepository = catalogue,
            now = { now },
            nowEpochMs = { nowMs },
        )
    }

    private fun goodFixAtBirmingham() = FixedFix(goodFixAtBirminghamLocation())

    private fun goodFixAtBirminghamLocation() = UserLocation(
        latitude = 52.4778,
        longitude = -1.9002,
        accuracyMetres = 20f,
        epochMs = nowMs,
    )

    private fun goodFixAtWolverhampton() = UserLocation(
        latitude = 52.587,
        longitude = -2.12,
        accuracyMetres = 20f,
        epochMs = nowMs,
    )

    private fun birmingham() = Station(
        crsCode = "BHM",
        name = "Birmingham New Street",
        latitude = 52.4778,
        longitude = -1.9002,
        operatorName = "West Midlands Trains",
        operatorCode = "LM",
    )

    private fun wolverhampton() = Station(
        crsCode = "WVH",
        name = "Wolverhampton",
        latitude = 52.587,
        longitude = -2.12,
        operatorName = "West Midlands Trains",
        operatorCode = "LM",
    )

    private fun upcomingAnswer() = BoardAnswer(
        calendarDate = "261214",
        crs = "BHM",
        trains = listOf(
            BoardTrain(
                serviceGuid = "g1",
                originCrs = "BHM",
                destCrs = "WVH",
                statusLabel = StatusLabel.OnTime,
                problem = false,
                board = BoardStopTimes(
                    publicDep = "1000",
                    forecastDep = "1000",
                    publicArr = "1030",
                    forecastArr = "1030",
                    platform = "4",
                ),
            ),
        ),
    )

    private fun cancelledAnswer() = BoardAnswer(
        calendarDate = "261214",
        crs = "BHM",
        trains = listOf(
            BoardTrain(
                serviceGuid = "g1",
                originCrs = "BHM",
                destCrs = "WVH",
                statusLabel = StatusLabel.Cancelled,
                problem = true,
                board = BoardStopTimes(
                    publicDep = "1000",
                    forecastDep = "1000",
                    publicArr = "1030",
                    forecastArr = "1030",
                    platform = "4",
                ),
            ),
        ),
    )

    private class FixedFix(private val fix: UserLocation) : LocationProvider {
        override suspend fun currentLocation(forceRefresh: Boolean): UserLocation = fix
    }

    private class MutableFix(var fix: UserLocation) : LocationProvider {
        override suspend fun currentLocation(forceRefresh: Boolean): UserLocation = fix
    }

    private class NoFix : LocationProvider {
        override suspend fun currentLocation(forceRefresh: Boolean): UserLocation? = null
    }

    private class FakeCatalogue(
        private val stations: List<Station>,
        private val forceEqualDistance: Boolean = false,
    ) : StationRepository {
        override suspend fun ensureImported() = Unit
        override suspend fun count(): Int = stations.size
        override suspend fun getByCrs(crs: String): Station? =
            stations.firstOrNull { it.crsCode.equals(crs.trim(), ignoreCase = true) }

        override suspend fun search(query: String): List<Station> = stations
        override suspend fun getAll(): List<Station> = stations
        override suspend fun getNearby(
            lat: Double,
            lng: Double,
            limit: Int,
        ): List<StationWithDistance> =
            stations
                .map { station ->
                    StationWithDistance(
                        station = station,
                        distanceMetres = if (forceEqualDistance) {
                            100.0
                        } else {
                            GeoUtils.haversineMetres(lat, lng, station.latitude, station.longitude)
                        },
                    )
                }
                .sortedWith(
                    compareBy<StationWithDistance> { it.distanceMetres }
                        .thenBy { it.station.crsCode.trim().uppercase() },
                )
                .take(limit)
    }

    private class FakeBoard(
        private val answer: BoardAnswer = BoardAnswer(
            calendarDate = "261214",
            crs = "BHM",
            trains = emptyList<BoardTrain>(),
        ),
        private val failure: BoardFailure? = null,
        private val hang: Boolean = false,
        private val hangFirst: Boolean = false,
        private val throwOnBoard: Boolean = false,
    ) : BoardRepository {
        val requests = mutableListOf<BoardRequest>()
        private var calls = 0

        override suspend fun board(request: BoardRequest): BoardResult {
            requests += request
            calls += 1
            if (throwOnBoard) error("board unavailable")
            if (hang || (hangFirst && calls == 1)) awaitCancellation()
            failure?.let { return BoardResult.Failure(it) }
            return BoardResult.Success(answer.copy(crs = request.crs))
        }

        override suspend fun callingPoints(serviceGuid: String, runDate: String): CallingPointsResult =
            CallingPointsResult.NotFound
    }
}
