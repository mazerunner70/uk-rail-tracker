package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ModeSwitchTest {

    @Test
    fun selectedDeparturesNameIncludesSelected() {
        assertEquals("Departures, selected", ModeSwitchCopy.accessibleName(BoardMode.Departures, true))
        assertEquals("Departures", ModeSwitchCopy.accessibleName(BoardMode.Departures, false))
    }

    @Test
    fun selectedArrivalsNameIncludesSelected() {
        assertEquals("Arrivals, selected", ModeSwitchCopy.accessibleName(BoardMode.Arrivals, true))
        assertEquals("Arrivals", ModeSwitchCopy.label(BoardMode.Arrivals))
    }

    @Test
    fun unselectedModeKeepsTheModeNameOnly() {
        assertEquals("Arrivals", ModeSwitchCopy.accessibleName(BoardMode.Arrivals, false))
        assertFalse(ModeSwitchCopy.accessibleName(BoardMode.Departures, false).contains("selected"))
    }

    @Test
    fun labelsMatchTheVisibleModeCopy() {
        assertEquals("Departures", ModeSwitchCopy.label(BoardMode.Departures))
        assertEquals("Arrivals", ModeSwitchCopy.label(BoardMode.Arrivals))
    }

    @Test
    fun selectedStateIsCarriedOnlyOnTheActiveMode() {
        val selected = ModeSwitchCopy.accessibleName(BoardMode.Departures, true)
        val other = ModeSwitchCopy.accessibleName(BoardMode.Arrivals, false)
        assertEquals("Departures, selected", selected)
        assertEquals("Arrivals", other)
    }
}
