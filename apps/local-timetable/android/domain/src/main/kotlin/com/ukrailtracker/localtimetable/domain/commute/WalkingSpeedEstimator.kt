package com.ukrailtracker.localtimetable.domain.commute

import kotlin.math.ceil

data class WalkSpeedState(
    val speedMps: Double = CommuteRuleConfig.DEFAULT_V0_6.defaultWalkSpeedMps,
    val sampleCount: Int = 0,
    val platformBufferMinutes: Int = CommuteRuleConfig.DEFAULT_V0_6.platformBufferMinutes,
) {
    val isEstimated: Boolean get() = sampleCount < 3
}

sealed interface LeewayHint {
    data class Countdown(val label: String) : LeewayHint
    data class Comfortable(val leewayMinutes: Int, val label: String) : LeewayHint
    data class Tight(val leewayMinutes: Int, val label: String) : LeewayHint
    data class Unlikely(val leewayMinutes: Int, val label: String) : LeewayHint
}

/**
 * Pure JVM foreground walking-speed EMA estimator and leeway hint calculator (SCRUM-98, KDD-010).
 */
object WalkingSpeedEstimator {
    fun recordSample(
        current: WalkSpeedState,
        distanceMetres: Double,
        dtSeconds: Double,
        accuracyAMetres: Double,
        accuracyBMetres: Double,
        config: CommuteRuleConfig = CommuteRuleConfig.DEFAULT_V0_6,
    ): WalkSpeedState {
        if (dtSeconds !in 5.0..60.0) return current
        if (accuracyAMetres > 25.0 || accuracyBMetres > 25.0) return current
        val observed = distanceMetres / dtSeconds
        if (observed !in 0.60..2.20) return current
        val blended = (1.0 - config.walkEmaAlpha) * current.speedMps + config.walkEmaAlpha * observed
        val clamped = blended.coerceIn(config.minWalkSpeedMps, config.maxWalkSpeedMps)
        return current.copy(
            speedMps = clamped,
            sampleCount = current.sampleCount + 1,
        )
    }

    fun calculateLeeway(
        distanceMetres: Double?,
        minutesUntilExpectedDeparture: Int,
        state: WalkSpeedState = WalkSpeedState(),
        config: CommuteRuleConfig = CommuteRuleConfig.DEFAULT_V0_6,
    ): LeewayHint? {
        if (distanceMetres == null || distanceMetres > 3_000.0) return null
        if (distanceMetres <= config.atStationCountdownRadiusMetres) {
            val mins = maxOf(0, minutesUntilExpectedDeparture)
            return LeewayHint.Countdown(if (mins == 0) "due" else "in ${mins}m")
        }
        val walkMinutes = ceil((distanceMetres * config.walkDetourFactor) / state.speedMps / 60.0).toInt()
        val needed = walkMinutes + state.platformBufferMinutes
        val leeway = minutesUntilExpectedDeparture - needed
        val suffix = if (state.isEstimated) " (est.)" else ""
        return when {
            leeway >= 2 -> LeewayHint.Comfortable(leeway, "+${leeway}m leeway$suffix")
            leeway in -2..1 -> {
                val signed = if (leeway >= 0) "+$leeway" else "$leeway"
                LeewayHint.Tight(leeway, "Tight (${signed}m)$suffix")
            }
            else -> LeewayHint.Unlikely(leeway, "${leeway}m walk$suffix")
        }
    }
}
