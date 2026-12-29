package com.ukrailtracker.localtimetable.simulator

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ukrailtracker.localtimetable.domain.location.MotionState
import com.ukrailtracker.localtimetable.domain.location.MotionStateProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Debug-only [MotionStateProvider] driven by `adb` broadcasts from the local simulator:
 * `adb shell am broadcast -a com.ukrailtracker.localtimetable.debug.SIM_MOTION --es motion IN_VEHICLE`
 */
object DebugMotionStateHolder : MotionStateProvider {
    private val _motionState = MutableStateFlow(MotionState.UNKNOWN)
    val motionState: StateFlow<MotionState> = _motionState.asStateFlow()

    override fun currentMotionState(): MotionState = _motionState.value

    fun update(raw: String?) {
        val next = when (raw?.trim()?.uppercase()) {
            "IN_VEHICLE" -> MotionState.IN_VEHICLE
            "STILL" -> MotionState.STILL
            else -> MotionState.UNKNOWN
        }
        _motionState.value = next
    }
}

class DebugMotionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SIM_MOTION) return
        DebugMotionStateHolder.update(intent.getStringExtra(EXTRA_MOTION))
    }

    companion object {
        const val ACTION_SIM_MOTION = "com.ukrailtracker.localtimetable.debug.SIM_MOTION"
        const val EXTRA_MOTION = "motion"
    }
}
