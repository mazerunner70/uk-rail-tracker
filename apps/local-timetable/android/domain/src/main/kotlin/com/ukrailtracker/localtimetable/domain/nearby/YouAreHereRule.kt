package com.ukrailtracker.localtimetable.domain.nearby

/**
 * Pure rule for the "You're here" badge / header fragment.
 * True only for the single closest station when distance, accuracy and fix age all pass.
 */
object YouAreHereRule {
    const val MAX_DISTANCE_METRES = 200.0
    const val MAX_ACCURACY_METRES = 100.0
    const val MAX_FIX_AGE_MS = 2 * 60 * 1000L

    fun matches(
        isClosest: Boolean,
        distanceMetres: Double,
        accuracyMetres: Float?,
        fixEpochMs: Long,
        nowEpochMs: Long,
    ): Boolean {
        if (!isClosest) return false
        if (distanceMetres > MAX_DISTANCE_METRES) return false
        val accuracy = accuracyMetres ?: return false
        if (accuracy > MAX_ACCURACY_METRES) return false
        if (nowEpochMs - fixEpochMs > MAX_FIX_AGE_MS) return false
        return true
    }
}
