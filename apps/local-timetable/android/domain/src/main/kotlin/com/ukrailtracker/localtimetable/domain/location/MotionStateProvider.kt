package com.ukrailtracker.localtimetable.domain.location

/** Coarse motion state shared between Activity Recognition and the debug simulator. */
enum class MotionState {
    IN_VEHICLE,
    STILL,
    UNKNOWN,
}

/**
 * Pure-JVM seam for motion state transitions (KDD-012 / Release 0.7 Epic 1).
 * In debug/simulator builds, `DebugMotionReceiver` drives this via `adb` broadcasts.
 */
interface MotionStateProvider {
    fun currentMotionState(): MotionState
}
