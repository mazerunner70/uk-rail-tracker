package com.ukrailtracker.localtimetable.data.local.datastore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Epic1StoresTest {
    @Test
    fun `HomeWorkPreset infers opposite destination and guards same station`() {
        val preset = HomeWorkPreset(homeCrs = "eus", workCrs = "mkc")
        assertEquals("MKC", preset.inferDestinationFor("EUS"))
        assertEquals("EUS", preset.inferDestinationFor("mkc"))
        assertNull(preset.inferDestinationFor("BHM"))

        val same = HomeWorkPreset(homeCrs = "EUS", workCrs = "EUS")
        assertNull(same.inferDestinationFor("EUS"))
    }

    @Test
    fun `FavouritesOrder afterMove reorders items and ignores out of range`() {
        val legacy = setOf("EUS", "BHM", "MKC")
        val raw = "EUS\nBHM\nMKC"
        assertEquals(listOf("MKC", "EUS", "BHM"), FavouritesOrder.afterMove(legacy, raw, 2, 0))
        assertEquals(listOf("EUS", "BHM", "MKC"), FavouritesOrder.afterMove(legacy, raw, -1, 0))
        assertEquals(listOf("EUS", "BHM", "MKC"), FavouritesOrder.afterMove(legacy, raw, 0, 5))
        assertEquals(listOf("EUS", "BHM", "MKC"), FavouritesOrder.afterMove(legacy, raw, 1, 1))
    }
}
