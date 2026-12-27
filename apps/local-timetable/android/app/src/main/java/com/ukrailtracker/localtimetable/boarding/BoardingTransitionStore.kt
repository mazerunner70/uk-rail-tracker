package com.ukrailtracker.localtimetable.boarding

import com.ukrailtracker.localtimetable.domain.boarding.BoardingState
import com.ukrailtracker.localtimetable.domain.boarding.BoardingTransitionCoordinator
import com.ukrailtracker.localtimetable.domain.boarding.BoardingTransitionResult
import com.ukrailtracker.localtimetable.domain.boarding.MotionObservation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-process holder bridging [BoardingTransitionCoordinator] between
 * Compose/ViewModels and [BoardingActionReceiver].
 */
class BoardingTransitionStore(
    private val coordinator: BoardingTransitionCoordinator = BoardingTransitionCoordinator(),
    private val nowEpochMs: () -> Long = { System.currentTimeMillis() },
) {
    private val _state = MutableStateFlow(BoardingState())
    val state: StateFlow<BoardingState> = _state.asStateFlow()

    fun boardManually(
        serviceGuid: String,
        runDate: String,
        originCrs: String,
        destinationCrs: String?,
    ): BoardingTransitionResult {
        val result = coordinator.boardManually(
            state = _state.value,
            serviceGuid = serviceGuid,
            runDate = runDate,
            originCrs = originCrs,
            destinationCrs = destinationCrs,
            nowEpochMs = nowEpochMs(),
        )
        _state.value = result.state
        return result
    }

    fun undoLastBoard(): BoardingTransitionResult {
        val result = coordinator.undoLastBoard(_state.value)
        _state.value = result.state
        return result
    }

    fun evaluateMotion(observation: MotionObservation): BoardingTransitionResult {
        val result = coordinator.evaluateMotion(_state.value, observation)
        _state.value = result.state
        return result
    }

    fun acceptPrompt(): BoardingTransitionResult {
        val result = coordinator.acceptPrompt(_state.value, nowEpochMs())
        _state.value = result.state
        return result
    }

    fun rejectPrompt(): BoardingTransitionResult {
        val result = coordinator.rejectPrompt(_state.value)
        _state.value = result.state
        return result
    }

    fun endJourney(): BoardingTransitionResult {
        val result = coordinator.endJourney(_state.value)
        _state.value = result.state
        return result
    }

    companion object {
        val shared: BoardingTransitionStore = BoardingTransitionStore()
    }
}
