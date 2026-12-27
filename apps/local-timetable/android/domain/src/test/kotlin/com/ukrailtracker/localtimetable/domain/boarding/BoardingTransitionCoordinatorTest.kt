package com.ukrailtracker.localtimetable.domain.boarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardingTransitionCoordinatorTest {
    private val coordinator = BoardingTransitionCoordinator()

    private fun candidate(
        guid: String,
        origin: String = "BHM",
        dest: String = "EUS",
        calling: List<String> = listOf("BHM", "COV", "MKC", "EUS"),
        directionMatches: Boolean = true,
    ) = BoardingCandidate(
        serviceGuid = guid,
        runDate = "20261227",
        originCrs = origin,
        destinationCrs = dest,
        callingCrs = calling,
        directionMatches = directionMatches,
    )

    @Test
    fun `manual boarding activates journey and replaces previous with undo`() {
        val first = coordinator.boardManually(
            state = BoardingState(),
            serviceGuid = "svc-1",
            runDate = "20261227",
            originCrs = "BHM",
            destinationCrs = "COV",
            nowEpochMs = 1000L,
        )
        assertEquals("svc-1", first.state.activeJourney?.serviceGuid)
        assertEquals(BoardingSource.MANUAL_TAP, first.state.activeJourney?.source)
        assertFalse(first.undoAvailable)

        val second = coordinator.boardManually(
            state = first.state,
            serviceGuid = "svc-2",
            runDate = "20261227",
            originCrs = "COV",
            destinationCrs = "EUS",
            nowEpochMs = 2000L,
        )
        assertEquals("svc-2", second.state.activeJourney?.serviceGuid)
        assertTrue(second.undoAvailable)

        val undone = coordinator.undoLastBoard(second.state)
        assertEquals("svc-1", undone.state.activeJourney?.serviceGuid)
        assertNull(undone.state.previousJourneyForUndo)
    }

    @Test
    fun `motion evaluation gates on foreground window, inVehicle, and rail speed`() {
        val single = listOf(candidate("svc-1"))

        assertNull(
            coordinator.evaluateMotion(
                BoardingState(),
                MotionObservation(inVehicle = true, withinForegroundWindow = false, speedMps = 12.0, currentStationCrs = "BHM", candidates = single),
            ).showBoardingNotification,
        )
        assertNull(
            coordinator.evaluateMotion(
                BoardingState(),
                MotionObservation(inVehicle = false, withinForegroundWindow = true, speedMps = 12.0, currentStationCrs = "BHM", candidates = single),
            ).showBoardingNotification,
        )
        assertNull(
            coordinator.evaluateMotion(
                BoardingState(),
                MotionObservation(inVehicle = true, withinForegroundWindow = true, speedMps = 4.0, currentStationCrs = "BHM", candidates = single),
            ).showBoardingNotification,
        )
    }

    @Test
    fun `motion evaluation skips ambiguous candidates and prompts on single match`() {
        val ambiguous = listOf(candidate("svc-1"), candidate("svc-2"))
        val skipped = coordinator.evaluateMotion(
            BoardingState(),
            MotionObservation(inVehicle = true, withinForegroundWindow = true, speedMps = 10.0, currentStationCrs = "BHM", candidates = ambiguous),
        )
        assertNull(skipped.showBoardingNotification)

        val unique = listOf(candidate("svc-1"), candidate("svc-2", directionMatches = false))
        val prompted = coordinator.evaluateMotion(
            BoardingState(),
            MotionObservation(inVehicle = true, withinForegroundWindow = true, speedMps = 10.0, currentStationCrs = "BHM", candidates = unique),
        )
        assertNotNull(prompted.showBoardingNotification)
        assertEquals("svc-1", prompted.showBoardingNotification?.candidate?.serviceGuid)
        assertFalse(prompted.showBoardingNotification!!.isNextStopRematch)
    }

    @Test
    fun `acceptPrompt activates journey with ASSISTED_NOTIFICATION source`() {
        val prompted = coordinator.evaluateMotion(
            BoardingState(),
            MotionObservation(inVehicle = true, withinForegroundWindow = true, speedMps = 10.0, currentStationCrs = "BHM", candidates = listOf(candidate("svc-1"))),
        )
        val accepted = coordinator.acceptPrompt(prompted.state, nowEpochMs = 5000L)
        assertTrue(accepted.dismissBoardingNotification)
        assertEquals("svc-1", accepted.state.activeJourney?.serviceGuid)
        assertEquals(BoardingSource.ASSISTED_NOTIFICATION, accepted.state.activeJourney?.source)
        assertNull(accepted.state.pendingPrompt)
    }

    @Test
    fun `rejectPrompt enables single next-stop rematch matching old and new station`() {
        val c1 = candidate("svc-1", calling = listOf("BHM", "SOL", "LMS"))
        val c2 = candidate("svc-2", calling = listOf("BHM", "COV", "EUS"))

        val prompted = coordinator.evaluateMotion(
            BoardingState(),
            MotionObservation(inVehicle = true, withinForegroundWindow = true, speedMps = 10.0, currentStationCrs = "BHM", candidates = listOf(c1)),
        )
        assertEquals("svc-1", prompted.showBoardingNotification?.candidate?.serviceGuid)

        val rejected = coordinator.rejectPrompt(prompted.state)
        assertTrue(rejected.dismissBoardingNotification)
        assertTrue("svc-1" in rejected.state.rejectedServiceGuids)

        // At next station COV, c2 calls at BHM then COV -> single rematch fires
        val rematched = coordinator.evaluateMotion(
            rejected.state,
            MotionObservation(inVehicle = true, withinForegroundWindow = true, speedMps = 12.0, currentStationCrs = "COV", candidates = listOf(c1, c2)),
        )
        assertNotNull(rematched.showBoardingNotification)
        assertEquals("svc-2", rematched.showBoardingNotification?.candidate?.serviceGuid)
        assertTrue(rematched.showBoardingNotification!!.isNextStopRematch)
    }

    @Test
    fun `endJourney resets state and signals ongoing notification dismissal`() {
        val active = coordinator.boardManually(
            state = BoardingState(),
            serviceGuid = "svc-1",
            runDate = "20261227",
            originCrs = "BHM",
            destinationCrs = "EUS",
            nowEpochMs = 1000L,
        )
        val ended = coordinator.endJourney(active.state)
        assertNull(ended.state.activeJourney)
        assertTrue(ended.dismissOngoingNotification)
    }
}
