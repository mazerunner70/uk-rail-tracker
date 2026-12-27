package com.ukrailtracker.localtimetable.domain.boarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnTrainProgressTest {
    @Test
    fun `evaluateStatus distinguishes ON_TRAIN, ARRIVED, and MISSED_STOP`() {
        assertEquals(
            JourneyProgressStatus.ON_TRAIN,
            OnTrainProgressTracker.evaluateStatus(destinationPassed = false, inVehicle = true, trainResumedPastDestination = false),
        )
        assertEquals(
            JourneyProgressStatus.ARRIVED,
            OnTrainProgressTracker.evaluateStatus(destinationPassed = true, inVehicle = false, trainResumedPastDestination = true),
        )
        assertEquals(
            JourneyProgressStatus.MISSED_STOP,
            OnTrainProgressTracker.evaluateStatus(destinationPassed = true, inVehicle = true, trainResumedPastDestination = true),
        )
    }

    @Test
    fun `buildNotificationContent renders next stop on line 1 and favourite destination on line 2`() {
        val next = CallingStopProgress(
            crs = "COV",
            scheduledTime = "18:21",
            expectedTime = "18:24",
            delayMinutes = 3,
            isNextStop = true,
        )
        val fav = CallingStopProgress(
            crs = "EUS",
            scheduledTime = "19:09",
            expectedTime = "19:12",
            delayMinutes = 3,
            isDestination = true,
        )
        val content = OnTrainProgressTracker.buildNotificationContent(
            status = JourneyProgressStatus.ON_TRAIN,
            nextStop = next,
            destinationStop = fav,
            favouriteDestinationStop = fav,
        )
        assertEquals("Next: COV · 18:24 (+3m)", content.line1)
        assertEquals("EUS · 19:12 (+3m)", content.line2)
        assertEquals(JourneyProgressStatus.ON_TRAIN, content.status)
    }

    @Test
    fun `buildNotificationContent shows arrived cleanly without line 2`() {
        val dest = CallingStopProgress(
            crs = "EUS",
            scheduledTime = "19:09",
            expectedTime = "19:09",
            passed = true,
            stopAndResumeDetected = true,
            isDestination = true,
        )
        assertTrue(dest.stopAndResumeDetected)
        val content = OnTrainProgressTracker.buildNotificationContent(
            status = JourneyProgressStatus.ARRIVED,
            nextStop = null,
            destinationStop = dest,
            favouriteDestinationStop = dest,
        )
        assertEquals("Arrived at EUS", content.line1)
        assertNull(content.line2)
    }

    @Test
    fun `buildNotificationContent flags missed stop`() {
        val dest = CallingStopProgress(
            crs = "COV",
            scheduledTime = "18:21",
            expectedTime = "18:21",
            passed = true,
            isDestination = true,
        )
        val content = OnTrainProgressTracker.buildNotificationContent(
            status = JourneyProgressStatus.MISSED_STOP,
            nextStop = null,
            destinationStop = dest,
            favouriteDestinationStop = dest,
        )
        assertEquals("Missed stop: COV", content.line1)
    }
}
