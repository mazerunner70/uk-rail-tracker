package com.ukrailtracker.localtimetable.data.repository

import com.ukrailtracker.localtimetable.data.remote.LocalTimetableApiClient
import com.ukrailtracker.localtimetable.domain.AskResult
import com.ukrailtracker.localtimetable.domain.model.NetworkDiagram
import com.ukrailtracker.localtimetable.domain.network.NetworkCursor
import com.ukrailtracker.localtimetable.domain.network.NetworkMergeState
import com.ukrailtracker.localtimetable.domain.network.mergeNetworkAnswer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Shared MCA/Kafka network + schematic feed for exploration (Network / Route / Pair).
 * Cursor-merges `/network` like the FE controller.
 */
class NetworkExploreRepository(
    private val api: LocalTimetableApiClient,
    private val loadGate: TimetableLoadGate,
) {
    private val mutex = Mutex()

    private val _merge = MutableStateFlow(NetworkMergeState())
    val merge: StateFlow<NetworkMergeState> = _merge.asStateFlow()

    private val _diagram = MutableStateFlow<NetworkDiagram?>(null)
    val diagram: StateFlow<NetworkDiagram?> = _diagram.asStateFlow()

    private val _error = MutableStateFlow<AskResult.Err?>(null)
    val error: StateFlow<AskResult.Err?> = _error.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    suspend fun refresh(forceFull: Boolean = false) = mutex.withLock {
        _loading.value = true
        try {
            loadGate.ensureReady()
            if (_diagram.value == null) {
                when (val map = api.getNetworkMap()) {
                    is AskResult.Ok -> _diagram.value = map.data
                    is AskResult.Err -> {
                        _error.value = map
                        return@withLock
                    }
                }
            }
            val held = _merge.value.network
            val cursor = when {
                forceFull || held == null -> NetworkCursor()
                else -> NetworkCursor(since = held.revision, generation = held.generation)
            }
            when (val network = api.getNetwork(cursor)) {
                is AskResult.Ok -> {
                    _merge.value = mergeNetworkAnswer(_merge.value, network.data)
                    _error.value = null
                }
                is AskResult.Err -> {
                    // Keep held network on Comms (FE commsLost behaviour).
                    _error.value = network
                }
            }
        } catch (e: TimetableApiException) {
            _error.value = AskResult.Err(e.kind, e.reason)
        } catch (e: Exception) {
            _error.value = AskResult.Err(AskResult.Kind.Comms, e.message)
        } finally {
            _loading.value = false
        }
    }
}
