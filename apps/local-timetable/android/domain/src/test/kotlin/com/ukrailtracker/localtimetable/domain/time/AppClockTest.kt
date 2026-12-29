package com.ukrailtracker.localtimetable.domain.time

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppClockTest {
    @After
    fun tearDown() {
        AppClock.reset()
        AppClock.localNowMs = { System.currentTimeMillis() }
    }

    @Test
    fun defaultsToRealTimeAndScalesWithHeader() {
        var fakeLocal = 1_000L
        AppClock.localNowMs = { fakeLocal }

        assertFalse(AppClock.isSimulated())
        assertEquals(1_000L, AppClock.now())

        AppClock.syncFromHeader("50000; rate=5")
        assertTrue(AppClock.isSimulated())
        assertEquals(5.0, AppClock.rate(), 0.0)
        assertEquals(50_000L, AppClock.now())

        fakeLocal = 1_200L
        assertEquals(51_000L, AppClock.now())

        // Absent header resets immediately to real time.
        AppClock.syncFromHeader(null)
        assertFalse(AppClock.isSimulated())
        assertEquals(1.0, AppClock.rate(), 0.0)
        assertEquals(1_200L, AppClock.now())
    }

    @Test
    fun pausedHeaderHoldsAnchorTime() {
        var fakeLocal = 1_000L
        AppClock.localNowMs = { fakeLocal }

        AppClock.syncFromHeader("42000; rate=0")
        fakeLocal = 9_999L
        assertEquals(42_000L, AppClock.now())
    }
}
