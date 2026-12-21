package com.ukrailtracker.localtimetable.ui.station

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinStarTest {

    @Test
    fun unpinnedNameIsPinStation() {
        assertEquals("Pin Birmingham New Street", PinStarCopy.accessibleName("Birmingham New Street", false))
    }

    @Test
    fun pinnedNameIsUnpinStation() {
        assertEquals("Unpin Birmingham New Street", PinStarCopy.accessibleName("Birmingham New Street", true))
    }

    @Test
    fun pinMessageSaysPinnedStation() {
        assertEquals("Pinned Birmingham New Street", PinStarCopy.message("Birmingham New Street", true))
    }

    @Test
    fun unpinMessageSaysRemovedFromPins() {
        assertEquals(
            "Removed Birmingham New Street from pins",
            PinStarCopy.message("Birmingham New Street", false),
        )
    }

    @Test
    fun pinStateCarriesNameAndMessage() {
        val pin = BoardChromeMapper.pin("Wolverhampton", pinned = true, message = "Pinned Wolverhampton")
        assertTrue(pin.pinned)
        assertEquals("Unpin Wolverhampton", pin.accessibleName)
        assertEquals("Pinned Wolverhampton", pin.message)
        assertFalse(PinStarCopy.accessibleName("Wolverhampton", true).startsWith("Pin "))
    }
}
