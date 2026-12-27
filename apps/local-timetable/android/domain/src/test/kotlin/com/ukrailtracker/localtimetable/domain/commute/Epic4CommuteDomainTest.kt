package com.ukrailtracker.localtimetable.domain.commute

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Epic4CommuteDomainTest {
    @Test
    fun `WalkingSpeedEstimator updates EMA, ignores bad fixes, and switches to countdown at 100m`() {
        val initial = WalkSpeedState()
        assertTrue(initial.isEstimated)

        val badAccuracy = WalkingSpeedEstimator.recordSample(initial, 20.0, 15.0, 30.0, 10.0)
        assertEquals(0, badAccuracy.sampleCount)

        val s1 = WalkingSpeedEstimator.recordSample(initial, 18.0, 15.0, 10.0, 10.0)
        val s2 = WalkingSpeedEstimator.recordSample(s1, 20.0, 15.0, 10.0, 10.0)
        val s3 = WalkingSpeedEstimator.recordSample(s2, 20.0, 15.0, 10.0, 10.0)
        assertEquals(3, s3.sampleCount)
        assertFalse(s3.isEstimated)

        val countdown = WalkingSpeedEstimator.calculateLeeway(80.0, 4, s3)
        assertEquals(LeewayHint.Countdown("in 4m"), countdown)

        val est = WalkingSpeedEstimator.calculateLeeway(600.0, 20, initial)
        assertTrue(est is LeewayHint.Comfortable)
        assertTrue((est as LeewayHint.Comfortable).label.contains("(est.)"))
    }

    @Test
    fun `HabitualTrainMatcher identifies usual trains and detects overtaken preferred service`() {
        val now = 1_700_000_000_000L
        val history = listOf(
            TravelledTrainRecord("261220", "EUS", "MKC", "s1", 300, 1, now - 7 * 86_400_000L),
            TravelledTrainRecord("261213", "EUS", "MKC", "s1", 305, 1, now - 14 * 86_400_000L),
        )
        assertTrue(HabitualTrainMatcher.isHabitualUsual(300, todayDayOfWeek = 1, nowEpochMs = now, history = history))
        assertFalse(HabitualTrainMatcher.isHabitualUsual(400, todayDayOfWeek = 1, nowEpochMs = now, history = history))

        val rows = listOf(
            HabitualRowCandidate("p", scheduledKey = 300, expectedKey = 320, expectedHhmm = "0920", delayAtCallMinutes = 20, cancelled = false, isPreferredUsual = true),
            HabitualRowCandidate("q", scheduledKey = 305, expectedKey = 308, expectedHhmm = "0908", delayAtCallMinutes = 3, cancelled = false),
        )
        val alerts = HabitualTrainMatcher.detectOvertaken(rows, nowKey = 290)
        assertEquals(1, alerts.size)
        assertEquals("★ Usual · Delayed past 0908", alerts[0].preferredLabel)
        assertEquals("q", alerts[0].beatingServiceKey)
    }

    @Test
    fun `HomeRefreshPlanner respects enabled and battery saver flags`() {
        assertTrue(HomeRefreshPlanner.shouldPreWarm(enabled = true, batterySaverOn = false))
        assertFalse(HomeRefreshPlanner.shouldPreWarm(enabled = false, batterySaverOn = false))
        assertFalse(HomeRefreshPlanner.shouldPreWarm(enabled = true, batterySaverOn = true))
    }
}
