package com.ukrailtracker.localtimetable.domain.alerts

/**
 * User-configurable notification toggles (SCRUM-112 / Story 4.1).
 * Persisted locally on Android (master + 3 per-alert toggles).
 */
data class AlertSettings(
    val masterEnabled: Boolean = true,
    val approachingStopEnabled: Boolean = true,
    val platformChangeEnabled: Boolean = true,
    val delayIncreaseEnabled: Boolean = true,
)

/**
 * Typed disruption issue enum (SCRUM-111 / Story 4.2 / KDD-012).
 */
enum class DisruptionIssue {
    CANCELLED,
    TERMINATED_SHORT,
    HEAVILY_DELAYED,
}

/**
 * Reference to the exact train affected by a disruption event.
 */
data class AffectedServiceRef(
    val guid: String,
    val runDate: String,
)

/**
 * Deduplication state for a single tracked service (boarded or watched).
 */
data class AlertTrackingState(
    /** Minutes-to-destination countdown steps already alerted (subset of {3, 2, 1}). */
    val alertedApproachingMinutes: Set<Int> = emptySet(),
    /** Highest Fibonacci delay bucket already alerted (e.g. 2, 3, 5, 8, 13, 21...). */
    val lastAlertedDelayBucket: Int? = null,
    /** Last observed platform for detecting changes. */
    val lastKnownPlatform: String? = null,
)

sealed class LocalJourneyAlert {
    data class ApproachingDestination(
        val destinationCrs: String,
        val minutesAway: Int,
    ) : LocalJourneyAlert()

    data class PlatformChanged(
        val serviceGuid: String,
        val fromPlatform: String,
        val toPlatform: String,
        val isBoarded: Boolean,
    ) : LocalJourneyAlert()

    data class DelayIncreased(
        val serviceGuid: String,
        val delayMinutes: Int,
        val fibonacciBucket: Int,
    ) : LocalJourneyAlert()
}

data class AlertEvaluationResult(
    val alerts: List<LocalJourneyAlert>,
    val updatedState: AlertTrackingState,
)

/**
 * Pure-JVM evaluator for Epic 4 (`SCRUM-104`):
 * - Story 4.1 (`SCRUM-112`): Approaching destination at 3/2/1 min, platform change (boarded & watched),
 *   and Fibonacci total-delay buckets (2, 3, 5, 8, 13, 21...).
 * - Story 4.2 (`SCRUM-111`): Disruption issue classification (CANCELLED, TERMINATED_SHORT, HEAVILY_DELAYED >= 10m).
 * - Story 4.3 (`SCRUM-113`): Offline / stale-data detection (> 90s since last successful fetch).
 */
object LocalJourneyAlertEvaluator {
    const val HEAVILY_DELAYED_THRESHOLD_MINUTES: Int = 10
    const val STALE_OFFLINE_THRESHOLD_MS: Long = 90_000L
    val APPROACHING_COUNTDOWN_MINUTES: List<Int> = listOf(3, 2, 1)

    /**
     * Returns the highest Fibonacci number (starting at 2: 2, 3, 5, 8, 13, 21...)
     * that is <= [delayMinutes], or null if [delayMinutes] < 2.
     */
    fun fibonacciDelayBucket(delayMinutes: Int): Int? {
        if (delayMinutes < 2) return null
        var prev = 1
        var curr = 2
        while (true) {
            val next = prev + curr
            if (next > delayMinutes) return curr
            prev = curr
            curr = next
        }
    }

    /**
     * Classifies a service's disruption state per KDD-012.
     */
    fun classifyDisruption(
        cancelled: Boolean,
        terminatedShort: Boolean,
        delayMinutes: Int,
    ): DisruptionIssue? =
        when {
            cancelled -> DisruptionIssue.CANCELLED
            terminatedShort -> DisruptionIssue.TERMINATED_SHORT
            delayMinutes >= HEAVILY_DELAYED_THRESHOLD_MINUTES -> DisruptionIssue.HEAVILY_DELAYED
            else -> null
        }

    /**
     * Returns true when more than 90s (3 × 30s poll) have elapsed since the last successful fetch.
     */
    fun isOfflineOrStale(
        lastSuccessfulFetchEpochMs: Long?,
        nowEpochMs: Long,
        thresholdMs: Long = STALE_OFFLINE_THRESHOLD_MS,
    ): Boolean {
        if (lastSuccessfulFetchEpochMs == null) return true
        return (nowEpochMs - lastSuccessfulFetchEpochMs) > thresholdMs
    }

    /**
     * Evaluates all Story 4.1 local alert conditions with deduplication.
     */
    fun evaluate(
        settings: AlertSettings,
        previousState: AlertTrackingState,
        serviceGuid: String,
        destinationCrs: String,
        isBoarded: Boolean,
        minutesToDestination: Int?,
        currentPlatform: String?,
        delayMinutes: Int,
    ): AlertEvaluationResult {
        val alerts = mutableListOf<LocalJourneyAlert>()
        var alertedApproaching = previousState.alertedApproachingMinutes
        var lastBucket = previousState.lastAlertedDelayBucket
        val previousPlatform = previousState.lastKnownPlatform

        if (settings.masterEnabled) {
            // 1. Approaching destination (3, 2, 1 min) — boarded journey only.
            if (
                settings.approachingStopEnabled &&
                isBoarded &&
                minutesToDestination != null &&
                minutesToDestination in APPROACHING_COUNTDOWN_MINUTES &&
                minutesToDestination !in alertedApproaching
            ) {
                alerts += LocalJourneyAlert.ApproachingDestination(
                    destinationCrs = destinationCrs,
                    minutesAway = minutesToDestination,
                )
                alertedApproaching = alertedApproaching + minutesToDestination
            }

            // 2. Platform change — both boarded and upcoming/selected watched services.
            if (
                settings.platformChangeEnabled &&
                previousPlatform != null &&
                currentPlatform != null &&
                previousPlatform != currentPlatform
            ) {
                alerts += LocalJourneyAlert.PlatformChanged(
                    serviceGuid = serviceGuid,
                    fromPlatform = previousPlatform,
                    toPlatform = currentPlatform,
                    isBoarded = isBoarded,
                )
            }

            // 3. Delay increase — Fibonacci total-delay buckets (2, 3, 5, 8, 13, 21...).
            if (settings.delayIncreaseEnabled) {
                val bucket = fibonacciDelayBucket(delayMinutes)
                if (bucket != null && (lastBucket == null || bucket > lastBucket)) {
                    alerts += LocalJourneyAlert.DelayIncreased(
                        serviceGuid = serviceGuid,
                        delayMinutes = delayMinutes,
                        fibonacciBucket = bucket,
                    )
                    lastBucket = bucket
                }
            }
        }

        val updatedState = AlertTrackingState(
            alertedApproachingMinutes = alertedApproaching,
            lastAlertedDelayBucket = lastBucket,
            lastKnownPlatform = currentPlatform ?: previousPlatform,
        )
        return AlertEvaluationResult(alerts = alerts, updatedState = updatedState)
    }
}
