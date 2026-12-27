package com.ukrailtracker.localtimetable.domain.boarding

/**
 * Lifecycle state of an active on-train journey (Epic 2, SCRUM-103).
 */
enum class JourneyProgressStatus {
    ON_TRAIN,
    ARRIVED,
    MISSED_STOP,
}

/**
 * Display-ready state for a single calling point on the active journey.
 */
data class CallingStopProgress(
    val crs: String,
    val scheduledTime: String?,
    val expectedTime: String?,
    val delayMinutes: Int = 0,
    val passed: Boolean = false,
    /** True when the app detected the station stop and subsequent resume of train speed (renders ✓). */
    val stopAndResumeDetected: Boolean = false,
    val isNextStop: Boolean = false,
    val isDestination: Boolean = false,
    val cancelled: Boolean = false,
)

/**
 * Two-line content rendered in the persistent ongoing journey notification.
 */
data class OngoingNotificationContent(
    val line1: String,
    val line2: String?,
    val status: JourneyProgressStatus,
)

/**
 * Pure-JVM planner for Epic 2 (SCRUM-103):
 * - Computes stop-by-stop progress & ✓ stop-and-resume ticks
 * - Detects ARRIVED vs MISSED_STOP when passing destination based on `inVehicle`
 * - Formats the two-line ongoing notification (next stop + favourite destination ETA/delta)
 */
object OnTrainProgressTracker {
    fun evaluateStatus(
        destinationPassed: Boolean,
        inVehicle: Boolean,
        trainResumedPastDestination: Boolean,
    ): JourneyProgressStatus {
        if (!destinationPassed) return JourneyProgressStatus.ON_TRAIN
        return if (inVehicle && trainResumedPastDestination) {
            JourneyProgressStatus.MISSED_STOP
        } else {
            JourneyProgressStatus.ARRIVED
        }
    }

    fun formatDelayDelta(delayMinutes: Int): String =
        when {
            delayMinutes > 0 -> " (+${delayMinutes}m)"
            else -> ""
        }

    fun buildNotificationContent(
        status: JourneyProgressStatus,
        nextStop: CallingStopProgress?,
        destinationStop: CallingStopProgress?,
        favouriteDestinationStop: CallingStopProgress?,
    ): OngoingNotificationContent {
        val line1 = when (status) {
            JourneyProgressStatus.ON_TRAIN -> {
                if (nextStop != null) {
                    val eta = nextStop.expectedTime ?: nextStop.scheduledTime ?: "--:--"
                    "Next: ${nextStop.crs} · $eta${formatDelayDelta(nextStop.delayMinutes)}"
                } else {
                    "Tracking active journey"
                }
            }
            JourneyProgressStatus.ARRIVED -> {
                val dest = destinationStop?.crs ?: "destination"
                "Arrived at $dest"
            }
            JourneyProgressStatus.MISSED_STOP -> {
                val dest = destinationStop?.crs ?: "destination"
                "Missed stop: $dest"
            }
        }

        val fav = favouriteDestinationStop ?: destinationStop
        val line2 = if (fav != null && status != JourneyProgressStatus.ARRIVED) {
            val eta = fav.expectedTime ?: fav.scheduledTime ?: "--:--"
            "${fav.crs} · $eta${formatDelayDelta(fav.delayMinutes)}"
        } else {
            null
        }

        return OngoingNotificationContent(
            line1 = line1,
            line2 = line2,
            status = status,
        )
    }
}
