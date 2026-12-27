package com.ukrailtracker.localtimetable.domain.boarding

/**
 * Pure-JVM coordinator for Release 0.7 Epic 1 (SCRUM-105):
 * - One-tap manual boarding (immediate replace + Undo)
 * - Foreground / short-lived window Activity Recognition (`IN_VEHICLE`) + speed gate
 * - Single-best-match non-interrupting boarding notification
 * - Next-stop re-match after "Not this train" using old + new station CRS
 */
class BoardingTransitionCoordinator(
    /** ~15 mph in metres per second (15 * 0.44704 ≈ 6.7056 m/s). */
    val minRailSpeedMps: Double = DEFAULT_MIN_RAIL_SPEED_MPS,
) {
    companion object {
        const val DEFAULT_MIN_RAIL_SPEED_MPS: Double = 6.7
    }

    /**
     * One-tap **Board this train** action from Home or train detail.
     * Replaces any currently active journey immediately and stores it for Undo.
     */
    fun boardManually(
        state: BoardingState,
        serviceGuid: String,
        runDate: String,
        originCrs: String,
        destinationCrs: String?,
        nowEpochMs: Long,
    ): BoardingTransitionResult {
        val previous = state.activeJourney
        val nextActive = ActiveJourney(
            serviceGuid = serviceGuid,
            runDate = runDate,
            originCrs = originCrs,
            destinationCrs = destinationCrs,
            boardedAtEpochMs = nowEpochMs,
            source = BoardingSource.MANUAL_TAP,
        )
        return BoardingTransitionResult(
            state = state.copy(
                activeJourney = nextActive,
                previousJourneyForUndo = previous,
                pendingPrompt = null,
                nextStopRematchAttempted = false,
            ),
            dismissBoardingNotification = state.pendingPrompt != null,
            undoAvailable = previous != null,
        )
    }

    /**
     * Restores the journey active before the last manual replace, or clears back to Idle.
     */
    fun undoLastBoard(state: BoardingState): BoardingTransitionResult {
        val restored = state.previousJourneyForUndo
        return BoardingTransitionResult(
            state = state.copy(
                activeJourney = restored,
                previousJourneyForUndo = null,
            ),
            dismissOngoingNotification = restored == null,
        )
    }

    /**
     * Evaluates a foreground motion observation (gated by Activity Recognition `IN_VEHICLE`
     * and speed > ~15 mph). Returns a notification prompt only for a single unambiguous match.
     */
    fun evaluateMotion(
        state: BoardingState,
        observation: MotionObservation,
    ): BoardingTransitionResult {
        if (state.activeJourney != null || state.pendingPrompt != null) {
            return BoardingTransitionResult(state = state)
        }
        if (!observation.withinForegroundWindow || !observation.inVehicle) {
            return BoardingTransitionResult(state = state)
        }
        if (observation.speedMps < minRailSpeedMps) {
            return BoardingTransitionResult(state = state)
        }

        val originToMatch = state.lastPromptOriginCrs
        val isRematch = originToMatch != null &&
            observation.currentStationCrs != null &&
            observation.currentStationCrs != originToMatch

        if (originToMatch != null && (!isRematch || state.nextStopRematchAttempted)) {
            return BoardingTransitionResult(state = state)
        }

        val eligible = observation.candidates.filter { candidate ->
            candidate.directionMatches &&
                candidate.serviceGuid !in state.rejectedServiceGuids &&
                if (isRematch) {
                    callsAtInOrder(candidate, originToMatch!!, observation.currentStationCrs!!)
                } else {
                    true
                }
        }

        // Single best match only: skip if 0 or 2+ ambiguous candidates.
        if (eligible.size != 1) {
            return BoardingTransitionResult(state = state)
        }

        val prompt = PendingBoardingPrompt(
            candidate = eligible.first(),
            isNextStopRematch = isRematch,
        )
        return BoardingTransitionResult(
            state = state.copy(
                pendingPrompt = prompt,
                lastPromptOriginCrs = if (isRematch) state.lastPromptOriginCrs else observation.currentStationCrs ?: eligible.first().originCrs,
                nextStopRematchAttempted = isRematch || state.nextStopRematchAttempted,
            ),
            showBoardingNotification = prompt,
        )
    }

    /**
     * User tapped **Yes** on the non-interrupting boarding notification.
     */
    fun acceptPrompt(
        state: BoardingState,
        nowEpochMs: Long,
    ): BoardingTransitionResult {
        val pending = state.pendingPrompt ?: return BoardingTransitionResult(state = state)
        val c = pending.candidate
        val active = ActiveJourney(
            serviceGuid = c.serviceGuid,
            runDate = c.runDate,
            originCrs = c.originCrs,
            destinationCrs = c.destinationCrs,
            boardedAtEpochMs = nowEpochMs,
            source = BoardingSource.ASSISTED_NOTIFICATION,
        )
        return BoardingTransitionResult(
            state = state.copy(
                activeJourney = active,
                previousJourneyForUndo = null,
                pendingPrompt = null,
                nextStopRematchAttempted = false,
            ),
            dismissBoardingNotification = true,
        )
    }

    /**
     * User tapped **Not this train** on the non-interrupting boarding notification.
     * Records the rejected service and origin CRS so a next-stop re-match can run if still moving fast.
     */
    fun rejectPrompt(state: BoardingState): BoardingTransitionResult {
        val pending = state.pendingPrompt ?: return BoardingTransitionResult(state = state)
        return BoardingTransitionResult(
            state = state.copy(
                pendingPrompt = null,
                rejectedServiceGuids = state.rejectedServiceGuids + pending.candidate.serviceGuid,
                lastPromptOriginCrs = state.lastPromptOriginCrs ?: pending.candidate.originCrs,
            ),
            dismissBoardingNotification = true,
        )
    }

    /**
     * Ends or cancels the active journey and signals dismissal of the ongoing notification.
     */
    fun endJourney(state: BoardingState): BoardingTransitionResult {
        return BoardingTransitionResult(
            state = BoardingState(),
            dismissBoardingNotification = state.pendingPrompt != null,
            dismissOngoingNotification = state.activeJourney != null,
        )
    }

    private fun callsAtInOrder(
        candidate: BoardingCandidate,
        fromCrs: String,
        toCrs: String,
    ): Boolean {
        val fromIdx = candidate.callingCrs.indexOf(fromCrs)
        val toIdx = candidate.callingCrs.indexOf(toCrs)
        return fromIdx >= 0 && toIdx > fromIdx
    }
}
