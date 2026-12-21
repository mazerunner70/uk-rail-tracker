package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.session.BoardFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EarlierStripTest {

    @Test
    fun collapsedAllShowsEarlierCount() {
        assertEquals(
            "Earlier · 3 trains",
            EarlierStripCopy.collapsedLabel(BoardMode.Departures, BoardFilter.All, 3),
        )
    }

    @Test
    fun collapsedArrivalsUsesEarlierArrivals() {
        assertEquals(
            "Earlier arrivals · 2 trains",
            EarlierStripCopy.collapsedLabel(BoardMode.Arrivals, BoardFilter.CallingAt, 2),
        )
    }

    @Test
    fun towardStarCollapsedStripOmitsTheCount() {
        assertEquals(
            "Earlier",
            EarlierStripCopy.collapsedLabel(BoardMode.Departures, BoardFilter.TowardStar, 4),
        )
        val strip = StripState(
            label = "Earlier",
            accessibleName = EarlierStripCopy.collapsedName(BoardMode.Departures),
            expanded = false,
            count = null,
        )
        assertNull(strip.count)
    }

    @Test
    fun expandedStripCarriesShowEarlierAndNow() {
        assertEquals("Show earlier", EarlierStripCopy.SHOW_EARLIER)
        assertEquals("Now", EarlierStripCopy.NOW)
        assertEquals("Earlier, expanded", EarlierStripCopy.expandedName(BoardMode.Departures))
        assertTrue(EarlierStripCopy.expandedName(BoardMode.Arrivals).contains("expanded"))
    }

    @Test
    fun cutoverCopyReplacesShowEarlier() {
        assertEquals("Start of today's timetable", EarlierStripCopy.CUTOVER)
        assertFalse(EarlierStripCopy.CUTOVER.contains("Show earlier"))
        assertEquals("Earlier, collapsed", EarlierStripCopy.collapsedName(BoardMode.Departures))
    }
}
