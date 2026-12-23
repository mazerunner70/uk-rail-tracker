package com.ukrailtracker.localtimetable.ui.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ukrailtracker.localtimetable.data.remote.LocalTimetableApiClient
import com.ukrailtracker.localtimetable.data.remote.getCurrentService
import com.ukrailtracker.localtimetable.data.repository.NetworkExploreRepository
import com.ukrailtracker.localtimetable.domain.AskResult
import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.board.StationVBoardRow
import com.ukrailtracker.localtimetable.domain.board.boardCrsForTrack
import com.ukrailtracker.localtimetable.domain.board.projectStationVBoard
import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.NetworkDiagram
import com.ukrailtracker.localtimetable.domain.model.NetworkTrain
import com.ukrailtracker.localtimetable.domain.model.ServiceDetail
import com.ukrailtracker.localtimetable.domain.network.NetworkMergeState
import com.ukrailtracker.localtimetable.domain.route.RouteLiveSnapshot
import com.ukrailtracker.localtimetable.domain.route.RouteTrack
import com.ukrailtracker.localtimetable.domain.route.StripLayout
import com.ukrailtracker.localtimetable.domain.route.buildRouteLiveSnapshot
import com.ukrailtracker.localtimetable.domain.route.resolveRouteWindow
import com.ukrailtracker.localtimetable.domain.route.stripLayout
import com.ukrailtracker.localtimetable.domain.time.londonClockLabel
import com.ukrailtracker.localtimetable.domain.time.londonHhmm
import com.ukrailtracker.localtimetable.ui.error.TimetableError
import com.ukrailtracker.localtimetable.ui.error.userMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class StationVBoardUi(
    val rows: List<StationVBoardRow> = emptyList(),
    val mode: BoardMode = BoardMode.Departures,
    val loading: Boolean = false,
    val held: Boolean = false,
    val clockLabel: String = "",
)

sealed interface RouteExploreUiState {
    data object Loading : RouteExploreUiState
    data class Error(
        val error: TimetableError?,
        val message: String,
    ) : RouteExploreUiState
    data class Content(
        val title: String,
        val focusCrs: String?,
        val snapshot: RouteLiveSnapshot,
        val strip: StripLayout,
        val selectedGuid: String?,
        val selectedDetail: ServiceDetail?,
        val bannerError: String? = null,
        val vboard: StationVBoardUi = StationVBoardUi(),
    ) : RouteExploreUiState
}

class RouteExploreViewModel(
    private val track: RouteTrack,
    private val feed: NetworkExploreRepository,
    private val api: LocalTimetableApiClient,
) : ViewModel() {
    private val detail = MutableStateFlow<ServiceDetail?>(null)
    private val detailError = MutableStateFlow<AskResult.Err?>(null)
    private val boardHeld = MutableStateFlow<BoardAnswer?>(null)
    private val boardLoading = MutableStateFlow(false)
    private val boardMode = MutableStateFlow(BoardMode.Departures)
    private var pollJob: Job? = null

    private data class FeedSlice(
        val merge: NetworkMergeState,
        val diagram: NetworkDiagram?,
        val loading: Boolean,
        val error: AskResult.Err?,
    )

    private data class DetailSlice(
        val detail: ServiceDetail?,
        val error: AskResult.Err?,
    )

    private data class BoardSlice(
        val held: BoardAnswer?,
        val mode: BoardMode,
        val loading: Boolean,
    )

    val uiState: StateFlow<RouteExploreUiState> = combine(
        combine(feed.merge, feed.diagram, feed.loading, feed.error) { merge, diagram, loading, error ->
            FeedSlice(merge, diagram, loading, error)
        },
        combine(detail, detailError) { d, e -> DetailSlice(d, e) },
        combine(boardHeld, boardMode, boardLoading) { held, mode, loading ->
            BoardSlice(held, mode, loading)
        },
    ) { feedSlice, detailSlice, boardSlice ->
        val trains = feedSlice.merge.network?.trains.orEmpty()
        val hasHeld = feedSlice.merge.network != null
        val diagram = feedSlice.diagram
        if (diagram == null) {
            return@combine when {
                feedSlice.error != null -> RouteExploreUiState.Error(
                    TimetableError(feedSlice.error.kind, feedSlice.error.reason),
                    feedSlice.error.kind.userMessage(feedSlice.error.reason, hasHeldData = false),
                )
                feedSlice.loading -> RouteExploreUiState.Loading
                else -> RouteExploreUiState.Error(null, "Network map unavailable")
            }
        }
        val now = londonHhmm()
        val heldDetail = detailSlice.detail
        val resolved = resolveRouteWindow(track, diagram, trains, heldDetail, now)
            ?: return@combine RouteExploreUiState.Error(null, "No route window for this selection")
        val snapshot = buildRouteLiveSnapshot(resolved, trains, now)
            ?: return@combine RouteExploreUiState.Error(null, "Empty route window")

        val stripTrains: List<NetworkTrain> = trains.filter { train ->
            snapshot.trainsOnStrip.any { it.serviceGuid == train.serviceGuid }
        }
        val selectedGuid = when (track) {
            is RouteTrack.Train -> track.serviceGuid
            is RouteTrack.Station -> resolved.selectedServiceGuid
        }
        val strip = stripLayout(
            spine = snapshot.window,
            trains = stripTrains,
            nowHhmm = now,
            selectedServiceGuid = selectedGuid,
            sideBranches = snapshot.sideBranches,
        )
        val focus = when (track) {
            is RouteTrack.Station -> track.crs
            is RouteTrack.Train -> null
        }
        val banner = when {
            feedSlice.error != null && hasHeld ->
                feedSlice.error.kind.userMessage(feedSlice.error.reason, hasHeldData = true)
            detailSlice.error != null ->
                detailSlice.error.kind.userMessage(
                    detailSlice.error.reason,
                    hasHeldData = heldDetail != null,
                )
            else -> null
        }
        val vboardRows = boardSlice.held
            ?.let { projectStationVBoard(it, boardSlice.mode, now) }
            .orEmpty()
        RouteExploreUiState.Content(
            title = when (track) {
                is RouteTrack.Station -> "Station ${track.crs}"
                is RouteTrack.Train -> "Train ${track.serviceGuid.take(8)}"
            },
            focusCrs = focus,
            snapshot = snapshot,
            strip = strip,
            selectedGuid = selectedGuid,
            selectedDetail = heldDetail?.takeIf {
                selectedGuid != null && it.serviceGuid == selectedGuid
            },
            bannerError = banner,
            vboard = StationVBoardUi(
                rows = vboardRows,
                mode = boardSlice.mode,
                loading = boardSlice.loading && boardSlice.held == null,
                held = boardSlice.held != null,
                clockLabel = londonClockLabel(),
            ),
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        RouteExploreUiState.Loading,
    )

    init {
        viewModelScope.launch {
            if (feed.diagram.value == null || feed.merge.value.network == null) {
                feed.refresh(forceFull = true)
            }
            if (track is RouteTrack.Train) {
                loadDetail(track.serviceGuid)
            }
            loadBoard()
        }
        pollJob = viewModelScope.launch {
            while (isActive) {
                delay(15_000)
                feed.refresh(forceFull = false)
                if (track is RouteTrack.Train) {
                    loadDetail(track.serviceGuid)
                }
                loadBoard()
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            feed.refresh(forceFull = false)
            if (track is RouteTrack.Train) loadDetail(track.serviceGuid)
            loadBoard()
        }
    }

    fun toggleBoardMode() {
        boardMode.value = when (boardMode.value) {
            BoardMode.Departures -> BoardMode.Arrivals
            BoardMode.Arrivals -> BoardMode.Departures
        }
    }

    private fun resolveBoardCrs(): String? {
        val selected = when (track) {
            is RouteTrack.Train ->
                feed.merge.value.network?.trains?.find { it.serviceGuid == track.serviceGuid }
            is RouteTrack.Station -> null
        }
        return boardCrsForTrack(
            track = track,
            nextCrs = selected?.nextCrs,
            reachedCrs = selected?.reachedCrs,
        )
    }

    private suspend fun loadBoard() {
        val crs = resolveBoardCrs()
        if (crs == null) {
            boardHeld.value = null
            boardLoading.value = false
            return
        }
        val keepHeld = boardHeld.value?.crs?.equals(crs, ignoreCase = true) == true
        if (!keepHeld) boardLoading.value = true
        when (val result = api.getBoard(crs)) {
            is AskResult.Ok -> {
                boardHeld.value = result.data
                boardLoading.value = false
            }
            is AskResult.Err -> {
                boardLoading.value = false
                if (!keepHeld) boardHeld.value = null
            }
        }
    }

    private suspend fun loadDetail(serviceGuid: String) {
        when (val result = api.getCurrentService(serviceGuid)) {
            is AskResult.Ok -> {
                detail.value = result.data
                detailError.value = null
            }
            is AskResult.Err -> {
                detailError.value = result
            }
        }
    }

    override fun onCleared() {
        pollJob?.cancel()
        super.onCleared()
    }

    companion object {
        fun factory(
            track: RouteTrack,
            feed: NetworkExploreRepository,
            api: LocalTimetableApiClient,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    RouteExploreViewModel(track, feed, api) as T
            }
    }
}
