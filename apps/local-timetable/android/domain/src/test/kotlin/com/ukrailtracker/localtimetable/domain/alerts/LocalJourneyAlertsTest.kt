package com.ukrailtracker.localtimetable.domain.alerts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalJourneyAlertsTest {

    @Test
    fun fibonacciDelayBucket_startsAtTwoAndFollowsSequence() {
        assertNull(LocalJourneyAlertEvaluator.fibonacciDelayBucket(0))
        assertNull(LocalJourneyAlertEvaluator.fibonacciDelayBucket(1))
        assertEquals(2, LocalJourneyAlertEvaluator.fibonacciDelayBucket(2))
        assertEquals(3, LocalJourneyAlertEvaluator.fibonacciDelayBucket(3))
        assertEquals(3, LocalJourneyAlertEvaluator.fibonacciDelayBucket(4))
        assertEquals(5, LocalJourneyAlertEvaluator.fibonacciDelayBucket(5))
        assertEquals(5, LocalJourneyAlertEvaluator.fibonacciDelayBucket(7))
        assertEquals(8, LocalJourneyAlertEvaluator.fibonacciDelayBucket(8))
        assertEquals(13, LocalJourneyAlertEvaluator.fibonacciDelayBucket(13))
        assertEquals(13, LocalJourneyAlertEvaluator.fibonacciDelayBucket(20))
        assertEquals(21, LocalJourneyAlertEvaluator.fibonacciDelayBucket(21))
    }

    @Test
    fun approachingDestination_firesAt3_2_1OnceEach() {
        val settings = AlertSettings()
        var state = AlertTrackingState()

        val r3 = LocalJourneyAlertEvaluator.evaluate(
            settings = settings,
            previousState = state,
            serviceGuid = "svc-1",
            destinationCrs = "EUS",
            isBoarded = true,
            minutesToDestination = 3,
            currentPlatform = "1",
            delayMinutes = 0,
        )
        assertEquals(listOf(LocalJourneyAlert.ApproachingDestination("EUS", 3)), r3.alerts)
        state = r3.updatedState

        // Duplicate 3 min poll should not re-fire.
        val r3Dup = LocalJourneyAlertEvaluator.evaluate(
            settings = settings,
            previousState = state,
            serviceGuid = "svc-1",
            destinationCrs = "EUS",
            isBoarded = true,
            minutesToDestination = 3,
            currentPlatform = "1",
            delayMinutes = 0,
        )
        assertTrue(r3Dup.alerts.isEmpty())

        val r2 = LocalJourneyAlertEvaluator.evaluate(
            settings = settings,
            previousState = r3Dup.updatedState,
            serviceGuid = "svc-1",
            destinationCrs = "EUS",
            isBoarded = true,
            minutesToDestination = 2,
            currentPlatform = "1",
            delayMinutes = 0,
        )
        assertEquals(listOf(LocalJourneyAlert.ApproachingDestination("EUS", 2)), r2.alerts)

        val r1 = LocalJourneyAlertEvaluator.evaluate(
            settings = settings,
            previousState = r2.updatedState,
            serviceGuid = "svc-1",
            destinationCrs = "EUS",
            isBoarded = true,
            minutesToDestination = 1,
            currentPlatform = "1",
            delayMinutes = 0,
        )
        assertEquals(listOf(LocalJourneyAlert.ApproachingDestination("EUS", 1)), r1.alerts)
    }

    @Test
    fun platformChange_firesForWatchedAndBoardedServices() {
        val settings = AlertSettings()
        val initial = AlertTrackingState(lastKnownPlatform = "4")

        val watched = LocalJourneyAlertEvaluator.evaluate(
            settings = settings,
            previousState = initial,
            serviceGuid = "svc-2",
            destinationCrs = "BHM",
            isBoarded = false,
            minutesToDestination = 15,
            currentPlatform = "7",
            delayMinutes = 0,
        )
        assertEquals(
            listOf(
                LocalJourneyAlert.PlatformChanged(
                    serviceGuid = "svc-2",
                    fromPlatform = "4",
                    toPlatform = "7",
                    isBoarded = false,
                ),
            ),
            watched.alerts,
        )
    }

    @Test
    fun delayIncrease_firesOncePerFibonacciBucket() {
        val settings = AlertSettings()
        var state = AlertTrackingState()

        val r2 = LocalJourneyAlertEvaluator.evaluate(settings, state, "svc-3", "MAN", true, 20, "2", 2)
        assertEquals(listOf(LocalJourneyAlert.DelayIncreased("svc-3", 2, 2)), r2.alerts)
        state = r2.updatedState

        // 4 min is still in bucket 3 -> fires bucket 3 once.
        val r4 = LocalJourneyAlertEvaluator.evaluate(settings, state, "svc-3", "MAN", true, 18, "2", 4)
        assertEquals(listOf(LocalJourneyAlert.DelayIncreased("svc-3", 4, 3)), r4.alerts)
        state = r4.updatedState

        // Staying at 4 min does not spam.
        val r4Dup = LocalJourneyAlertEvaluator.evaluate(settings, state, "svc-3", "MAN", true, 17, "2", 4)
        assertTrue(r4Dup.alerts.isEmpty())
    }

    @Test
    fun masterToggleDisabled_suppressesAllAlerts() {
        val settings = AlertSettings(masterEnabled = false)
        val initial = AlertTrackingState(lastKnownPlatform = "1")

        val res = LocalJourneyAlertEvaluator.evaluate(
            settings = settings,
            previousState = initial,
            serviceGuid = "svc-4",
            destinationCrs = "EUS",
            isBoarded = true,
            minutesToDestination = 2,
            currentPlatform = "5",
            delayMinutes = 13,
        )
        assertTrue(res.alerts.isEmpty())
    }

    @Test
    fun classifyDisruption_matchesKdd012Enum() {
        assertEquals(DisruptionIssue.CANCELLED, LocalJourneyAlertEvaluator.classifyDisruption(true, false, 0))
        assertEquals(DisruptionIssue.TERMINATED_SHORT, LocalJourneyAlertEvaluator.classifyDisruption(false, true, 0))
        assertEquals(DisruptionIssue.HEAVILY_DELAYED, LocalJourneyAlertEvaluator.classifyDisruption(false, false, 10))
        assertNull(LocalJourneyAlertEvaluator.classifyDisruption(false, false, 9))
    }

    @Test
    fun isOfflineOrStale_uses90SecondThreshold() {
        assertTrue(LocalJourneyAlertEvaluator.isOfflineOrStale(null, 100_000L))
        assertFalse(LocalJourneyAlertEvaluator.isOfflineOrStale(10_000L, 100_000L)) // exactly 90s
        assertTrue(LocalJourneyAlertEvaluator.isOfflineOrStale(9_999L, 100_000L)) // 90.001s
    }
}
