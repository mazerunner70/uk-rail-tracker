package com.ukrailtracker.localtimetable.ui.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ukrailtracker.localtimetable.data.repository.NetworkExploreRepository
import com.ukrailtracker.localtimetable.domain.AskResult
import com.ukrailtracker.localtimetable.domain.map.SchematicTrainMarker
import com.ukrailtracker.localtimetable.domain.map.paintCorridors
import com.ukrailtracker.localtimetable.domain.map.schematicTrainMarkers
import com.ukrailtracker.localtimetable.domain.model.CorridorLayout
import com.ukrailtracker.localtimetable.domain.model.NetworkDiagram
import com.ukrailtracker.localtimetable.domain.model.NetworkTrain
import com.ukrailtracker.localtimetable.domain.model.StationLayout
import com.ukrailtracker.localtimetable.domain.network.NetworkMergeState
import com.ukrailtracker.localtimetable.domain.time.londonHhmm
import com.ukrailtracker.localtimetable.ui.error.TimetableError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class NetworkExploreUiState(
    val loading: Boolean = true,
    val error: TimetableError? = null,
    val errorMessage: String? = null,
    val calendarDate: String? = null,
    /** Rows shown under Services today (capped; FE lists problems, not the full day). */
    val trains: List<NetworkTrain> = emptyList(),
    val stations: List<StationLayout> = emptyList(),
    val diagram: NetworkDiagram? = null,
    val paintedCorridors: List<CorridorLayout> = emptyList(),
    val markers: List<SchematicTrainMarker> = emptyList(),
    val trainCount: Int = 0,
    val problemCount: Int = 0,
    val listTruncated: Boolean = false,
)

class NetworkExploreViewModel(
    private val feed: NetworkExploreRepository,
) : ViewModel() {
    private var pollJob: Job? = null

    val uiState: StateFlow<NetworkExploreUiState> = combine(
        feed.merge,
        feed.diagram,
        feed.loading,
        feed.error,
    ) { merge, diagram, loading, error ->
        toUi(merge, diagram, loading, error)
    }
        // paintCorridors / markers are O(trains×corridors); never run on Main (ANR).
        .flowOn(Dispatchers.Default)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            NetworkExploreUiState(),
        )

    init {
        viewModelScope.launch { feed.refresh(forceFull = true) }
        startPolling()
    }

    fun refresh() {
        viewModelScope.launch { feed.refresh(forceFull = false) }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (isActive) {
                delay(POLL_MS)
                feed.refresh(forceFull = false)
            }
        }
    }

    override fun onCleared() {
        pollJob?.cancel()
        super.onCleared()
    }

    companion object {
        private const val POLL_MS = 15_000L
        /** Cap LazyColumn rows — full-day LM network is thousands of services. */
        const val LIST_CAP = 120

        fun factory(feed: NetworkExploreRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    NetworkExploreViewModel(feed) as T
            }
    }
}

private fun toUi(
    merge: NetworkMergeState,
    diagram: NetworkDiagram?,
    loading: Boolean,
    error: AskResult.Err?,
): NetworkExploreUiState {
    val trains = merge.network?.trains.orEmpty()
    val hasHeld = merge.network != null
    val now = londonHhmm()
    val painted = diagram?.let { paintCorridors(it.corridors, trains) }.orEmpty()
    val markers = diagram?.let { schematicTrainMarkers(it, trains, now) }.orEmpty()
    val mappedError = error?.let { TimetableError(it.kind, it.reason) }
    val problemCount = trains.count { it.problem }
    // Prefer problem rows (FE incident list), then fill remaining slots by schedule.
    val listRows = buildList {
        val problems = trains.filter { it.problem }.sortedBy { it.scheduledTime ?: "9999" }
        addAll(problems)
        if (size < NetworkExploreViewModel.LIST_CAP) {
            val rest = trains.asSequence()
                .filter { !it.problem }
                .sortedBy { it.scheduledTime ?: "9999" }
                .take(NetworkExploreViewModel.LIST_CAP - size)
            addAll(rest)
        }
    }.take(NetworkExploreViewModel.LIST_CAP)
    return NetworkExploreUiState(
        loading = loading && merge.network == null && diagram == null,
        error = mappedError,
        errorMessage = mappedError?.message(hasHeldData = hasHeld),
        calendarDate = merge.network?.calendarDate,
        trains = listRows,
        stations = diagram?.stations.orEmpty(),
        diagram = diagram,
        paintedCorridors = painted,
        markers = markers,
        trainCount = trains.size,
        problemCount = problemCount,
        listTruncated = trains.size > listRows.size,
    )
}
