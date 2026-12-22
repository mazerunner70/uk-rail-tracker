package com.ukrailtracker.localtimetable.domain.nearby

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouAreHereRuleTest {

    private val now = 1_000_000L

    @Test
    fun boundaryDistance200IsTrue() {
        assertTrue(rule(distanceMetres = 200.0))
    }

    @Test
    fun boundaryDistance200Point1IsFalse() {
        assertFalse(rule(distanceMetres = 200.1))
    }

    @Test
    fun boundaryAccuracy100IsTrue() {
        assertTrue(rule(accuracyMetres = 100.0f))
    }

    @Test
    fun boundaryAccuracy100Point1IsFalse() {
        assertFalse(rule(accuracyMetres = 100.1f))
    }

    @Test
    fun missingAccuracyIsFalse() {
        assertFalse(rule(accuracyMetres = null))
    }

    @Test
    fun ageExactlyTwoMinutesIsTrue() {
        assertTrue(rule(fixEpochMs = now - YouAreHereRule.MAX_FIX_AGE_MS))
    }

    @Test
    fun ageTwoMinutesAndOneMsIsFalse() {
        assertFalse(rule(fixEpochMs = now - YouAreHereRule.MAX_FIX_AGE_MS - 1L))
    }

    @Test
    fun nonClosestIsFalseEvenWhenThresholdsPass() {
        assertFalse(rule(isClosest = false))
    }

    @Test
    fun equalDistanceClosestOnlyWhenMarkedClosest() {
        assertTrue(rule(isClosest = true, distanceMetres = 50.0))
        assertFalse(rule(isClosest = false, distanceMetres = 50.0))
    }

    private fun rule(
        isClosest: Boolean = true,
        distanceMetres: Double = 100.0,
        accuracyMetres: Float? = 50.0f,
        fixEpochMs: Long = now,
        nowEpochMs: Long = now,
    ): Boolean = YouAreHereRule.matches(
        isClosest = isClosest,
        distanceMetres = distanceMetres,
        accuracyMetres = accuracyMetres,
        fixEpochMs = fixEpochMs,
        nowEpochMs = nowEpochMs,
    )
}
