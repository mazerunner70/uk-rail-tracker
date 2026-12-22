package com.ukrailtracker.localtimetable.ui.station

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Header subtitle shapes for the Station board (U8).
 */
class StationBoardHeaderCharacterisationTest {

    @Test
    fun subtitleIsCrsOnlyWhenDistanceMissing() {
        assertEquals("BHM", HeaderSubtitle.format(header(distanceMetres = null, youAreHere = false)))
    }

    @Test
    fun subtitleUsesSharedDistanceFormatter() {
        assertEquals("BHM · 120 m", HeaderSubtitle.format(header(distanceMetres = 120, youAreHere = false)))
        assertEquals("BHM · 1.2 km", HeaderSubtitle.format(header(distanceMetres = 1_200, youAreHere = false)))
    }

    @Test
    fun subtitleOmitsZeroMetres() {
        assertEquals("BHM", HeaderSubtitle.format(header(distanceMetres = 0, youAreHere = false)))
    }

    @Test
    fun subtitleAppendsYouAreHereWhenFlagged() {
        assertEquals(
            "BHM · 50 m · You're here",
            HeaderSubtitle.format(header(distanceMetres = 50, youAreHere = true)),
        )
    }

    @Test
    fun defaultHeaderSlotIsNotYouAreHere() {
        assertFalse(header(distanceMetres = 50, youAreHere = false).youAreHere)
    }

    private fun header(distanceMetres: Int?, youAreHere: Boolean) = HeaderState(
        name = "Birmingham New Street",
        crs = "BHM",
        distanceMetres = distanceMetres,
        youAreHere = youAreHere,
        pinSlot = false,
        freshnessSlot = null,
    )
}
