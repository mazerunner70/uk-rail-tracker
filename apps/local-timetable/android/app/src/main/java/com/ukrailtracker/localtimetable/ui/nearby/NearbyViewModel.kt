package com.ukrailtracker.localtimetable.ui.nearby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.board.BoardPagePlanner
import com.ukrailtracker.localtimetable.domain.geo.GeoUtils
import com.ukrailtracker.localtimetable.domain.model.BoardRequest
import com.ukrailtracker.localtimetable.domain.model.BoardResult
import com.ukrailtracker.localtimetable.domain.model.Station
import com.ukrailtracker.localtimetable.domain.nearby.YouAreHereRule
import com.ukrailtracker.localtimetable.domain.repository.BoardRepository
import com.ukrailtracker.localtimetable.domain.repository.StationRepository
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import com.ukrailtracker.localtimetable.domain.usecase.GetNearbyStationsUseCase
import com.ukrailtracker.localtimetable.domain.usecase.NearbyResult
import java.time.ZonedDateTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class NearbyStationRowUi(
    val crsCode: String,
    val name: String,
    val operator: String,
    val distanceLabel: String,
    val youAreHere: Boolean = false,
    val peekLine: String? = null,
)

sealed interface NearbyUiState {
    data object Importing : NearbyUiState
    data object Loading : NearbyUiState
    data object NeedsPermission : NearbyUiState
    data object PermissionDenied : NearbyUiState
    data object LocationUnavailable : NearbyUiState
    data class Error(val message: String? = null) : NearbyUiState
    data class Content(
        val closest: NearbyStationRowUi,
        val others: List<NearbyStationRowUi>,
        val isRefreshing: Boolean = false,
    ) : NearbyUiState
}

class NearbyViewModel(
    private val getNearbyStations: GetNearbyStationsUseCase,
    private val boardRepository: BoardRepository,
    private val stationRepository: StationRepository,
    private val now: () -> ZonedDateTime = {
        ZonedDateTime.now(LondonServiceDayClock.LONDON)
    },
    private val nowEpochMs: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    private val _uiState = MutableStateFlow<NearbyUiState>(NearbyUiState.NeedsPermission)
    val uiState: StateFlow<NearbyUiState> = _uiState.asStateFlow()

    private var peekJob: Job? = null
    private var peekCrs: String? = null
    private var stationsByCrs: Map<String, Station> = emptyMap()

    fun onPermissionGranted() {
        refresh(showImporting = true)
    }

    fun onPermissionDenied() {
        cancelPeek()
        _uiState.value = NearbyUiState.PermissionDenied
    }

    fun onNeedsPermission() {
        cancelPeek()
        _uiState.value = NearbyUiState.NeedsPermission
    }

    fun refresh(showImporting: Boolean = false) {
        viewModelScope.launch {
            val previous = _uiState.value
            _uiState.value = when {
                showImporting -> NearbyUiState.Importing
                previous is NearbyUiState.Content -> previous.copy(isRefreshing = true)
                else -> NearbyUiState.Loading
            }
            try {
                // Always force a fresh GPS read on refresh so emulator geo fix / movement is picked up.
                when (val result = getNearbyStations(forceLocationRefresh = true)) {
                    is NearbyResult.LocationUnavailable -> {
                        cancelPeek()
                        _uiState.value = NearbyUiState.LocationUnavailable
                    }
                    is NearbyResult.Success -> {
                        stationsByCrs = stationRepository.getAll()
                            .associateBy { it.crsCode.trim().uppercase() }
                        val location = result.location
                        val epochNow = nowEpochMs()
                        val rows = result.stations.mapIndexed { index, item ->
                            val closest = index == 0
                            NearbyStationRowUi(
                                crsCode = item.station.crsCode,
                                name = item.station.name,
                                operator = item.station.operatorName,
                                distanceLabel = GeoUtils.formatDistance(item.distanceMetres),
                                youAreHere = YouAreHereRule.matches(
                                    isClosest = closest,
                                    distanceMetres = item.distanceMetres,
                                    accuracyMetres = location.accuracyMetres,
                                    fixEpochMs = location.epochMs,
                                    nowEpochMs = epochNow,
                                ),
                                peekLine = null,
                            )
                        }
                        if (rows.isEmpty()) {
                            cancelPeek()
                            _uiState.value = NearbyUiState.Error("No stations found")
                        } else {
                            val closestCrs = rows.first().crsCode.trim().uppercase()
                            _uiState.value = NearbyUiState.Content(
                                closest = rows.first(),
                                others = rows.drop(1),
                                isRefreshing = false,
                            )
                            startPeekIfNeeded(closestCrs)
                        }
                    }
                }
            } catch (t: Throwable) {
                cancelPeek()
                _uiState.value = NearbyUiState.Error(t.message)
            }
        }
    }

    fun onLeaveNearby() {
        cancelPeek()
    }

    override fun onCleared() {
        cancelPeek()
        super.onCleared()
    }

    private fun startPeekIfNeeded(closestCrs: String) {
        if (closestCrs == peekCrs) return
        peekJob?.cancel()
        peekCrs = closestCrs
        peekJob = viewModelScope.launch {
            try {
                val request = BoardRequest(
                    crs = closestCrs,
                    mode = BoardMode.Departures,
                    after = BoardPagePlanner.hhmm(now()),
                    limit = PEEK_LIMIT,
                )
                when (val result = boardRepository.board(request)) {
                    is BoardResult.Failure -> return@launch
                    is BoardResult.Success -> {
                        val row = NearbyPeekCopy.firstUpcomingNonCancelled(result.answer, now())
                            ?: return@launch
                        val line = NearbyPeekCopy.line(row, stationsByCrs)
                        val current = _uiState.value as? NearbyUiState.Content ?: return@launch
                        if (current.closest.crsCode.trim().uppercase() != closestCrs) return@launch
                        _uiState.value = current.copy(
                            closest = current.closest.copy(peekLine = line),
                        )
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Peek must not rewrite or fail the Nearby list (AC4.1.1, AC4.2.1).
            }
        }
    }

    private fun cancelPeek() {
        peekJob?.cancel()
        peekJob = null
        peekCrs = null
    }

    companion object {
        const val PEEK_LIMIT = 3

        fun factory(
            getNearbyStations: GetNearbyStationsUseCase,
            boardRepository: BoardRepository,
            stationRepository: StationRepository,
            now: () -> ZonedDateTime = {
                ZonedDateTime.now(LondonServiceDayClock.LONDON)
            },
            nowEpochMs: () -> Long = { System.currentTimeMillis() },
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return NearbyViewModel(
                        getNearbyStations = getNearbyStations,
                        boardRepository = boardRepository,
                        stationRepository = stationRepository,
                        now = now,
                        nowEpochMs = nowEpochMs,
                    ) as T
                }
            }
    }
}
