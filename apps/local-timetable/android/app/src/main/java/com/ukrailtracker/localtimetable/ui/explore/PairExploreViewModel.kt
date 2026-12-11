package com.ukrailtracker.localtimetable.ui.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ukrailtracker.localtimetable.data.repository.NetworkExploreRepository
import com.ukrailtracker.localtimetable.domain.model.PairTrain
import com.ukrailtracker.localtimetable.domain.route.derivePairFromNetwork
import com.ukrailtracker.localtimetable.domain.time.londonHhmm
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

data class PairExploreUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val earlierCrs: String = "",
    val laterCrs: String = "",
    val calendarDate: String? = null,
    val trains: List<PairTrain> = emptyList(),
    val running: Int = 0,
    val problems: Int = 0,
    val cancelled: Int = 0,
)

class PairExploreViewModel(
    earlierCrs: String,
    laterCrs: String,
    private val feed: NetworkExploreRepository,
) : ViewModel() {
    private val earlier = MutableStateFlow(earlierCrs.trim().uppercase())
    private val later = MutableStateFlow(laterCrs.trim().uppercase())
    private var pollJob: Job? = null

    val uiState: StateFlow<PairExploreUiState> = combine(
        feed.merge,
        feed.loading,
        feed.error,
        earlier,
        later,
    ) { merge, loading, error, from, to ->
        val network = merge.network
        val pair = if (network != null && from.length == 3 && to.length == 3) {
            derivePairFromNetwork(
                trains = network.trains,
                cancellations = merge.cancellations,
                earlierCrs = from,
                laterCrs = to,
                calendarDate = network.calendarDate,
                nowHhmm = londonHhmm(),
            )
        } else {
            null
        }
        val trains = pair?.trains.orEmpty()
        val hasHeld = network != null
        PairExploreUiState(
            loading = loading && network == null,
            error = error?.let { it.kind.userMessage(it.reason, hasHeldData = hasHeld) },
            earlierCrs = from,
            laterCrs = to,
            calendarDate = pair?.calendarDate ?: network?.calendarDate,
            trains = trains,
            running = trains.count { !it.issue && it.status != "cancelled" },
            problems = trains.count { it.issue && it.status != "cancelled" },
            cancelled = trains.count { it.status == "cancelled" },
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        PairExploreUiState(earlierCrs = earlier.value, laterCrs = later.value),
    )

    init {
        viewModelScope.launch {
            if (feed.merge.value.network == null) feed.refresh(forceFull = true)
        }
        pollJob = viewModelScope.launch {
            while (isActive) {
                delay(15_000)
                feed.refresh(forceFull = false)
            }
        }
    }

    fun setEarlier(crs: String) {
        earlier.value = crs.trim().uppercase()
    }

    fun setLater(crs: String) {
        later.value = crs.trim().uppercase()
    }

    fun swap() {
        val a = earlier.value
        earlier.value = later.value
        later.value = a
    }

    fun refresh() {
        viewModelScope.launch { feed.refresh(forceFull = false) }
    }

    override fun onCleared() {
        pollJob?.cancel()
        super.onCleared()
    }

    companion object {
        fun factory(
            earlierCrs: String,
            laterCrs: String,
            feed: NetworkExploreRepository,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    PairExploreViewModel(earlierCrs, laterCrs, feed) as T
            }
    }
}
