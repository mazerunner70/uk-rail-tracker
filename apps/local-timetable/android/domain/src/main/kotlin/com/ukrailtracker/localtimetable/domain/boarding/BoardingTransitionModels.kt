package com.ukrailtracker.localtimetable.domain.boarding

/**
 * How the user entered an [ActiveJourney].
 */
enum class BoardingSource {
    MANUAL_TAP,
    ASSISTED_NOTIFICATION,
}

/**
 * Represents the train journey the user is currently locked onto.
 */
data class ActiveJourney(
    val serviceGuid: String,
    val runDate: String,
    val originCrs: String,
    val destinationCrs: String?,
    val boardedAtEpochMs: Long,
    val source: BoardingSource,
)

/**
 * A candidate service that may match the user's current motion/location.
 */
data class BoardingCandidate(
    val serviceGuid: String,
    val runDate: String,
    val originCrs: String,
    val destinationCrs: String?,
    /** Ordered CRS codes this service calls at. */
    val callingCrs: List<String> = emptyList(),
    /** Whether the candidate's bearing/route matches the user's current movement direction. */
    val directionMatches: Boolean = true,
)

/**
 * Tracks a single non-interrupting "Are you on this train?" notification prompt.
 */
data class PendingBoardingPrompt(
    val candidate: BoardingCandidate,
    val isNextStopRematch: Boolean = false,
)

/**
 * Pure-JVM state for Epic 1 (SCRUM-105) boarding transitions.
 */
data class BoardingState(
    val activeJourney: ActiveJourney? = null,
    val previousJourneyForUndo: ActiveJourney? = null,
    val pendingPrompt: PendingBoardingPrompt? = null,
    val rejectedServiceGuids: Set<String> = emptySet(),
    val lastPromptOriginCrs: String? = null,
    val nextStopRematchAttempted: Boolean = false,
)

/**
 * Signal snapshot provided by Android's foreground / short-lived window
 * (e.g. Activity Recognition Transition API `IN_VEHICLE` + GPS fix).
 */
data class MotionObservation(
    val inVehicle: Boolean,
    val withinForegroundWindow: Boolean,
    val speedMps: Double,
    val currentStationCrs: String?,
    val candidates: List<BoardingCandidate>,
)

/**
 * Result of applying a transition to [BoardingState].
 */
data class BoardingTransitionResult(
    val state: BoardingState,
    val showBoardingNotification: PendingBoardingPrompt? = null,
    val dismissBoardingNotification: Boolean = false,
    val dismissOngoingNotification: Boolean = false,
    val undoAvailable: Boolean = false,
)
