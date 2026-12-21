package com.ukrailtracker.localtimetable.domain.session

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardSessionU7DefaultsTest {

    @Test
    fun openDefaultsFilterKindIsAll() {
        val state = BoardSessionState.openDefaults("BHM")
        assertEquals(BoardFilter.All, state.filterKind)
        assertEquals(BoardSessionState.FILTER_ALL, state.filter)
        assertNull(state.callingAtCrs)
    }

    @Test
    fun openDefaultsPageCountIsOneAndStripIsCollapsed() {
        val state = BoardSessionState.openDefaults("BHM")
        assertEquals(1, state.pageCount)
        assertEquals(0, state.stripPageCount)
        assertFalse(state.stripExpanded)
        assertEquals(PlanPurpose.Upcoming, state.planPurpose)
    }

    @Test
    fun openDefaultsHaveNoExpansionAndEmptyNotes() {
        val state = BoardSessionState.openDefaults("BHM")
        assertTrue(state.expansions.isEmpty())
        assertTrue(state.inFlightIds.isEmpty())
        assertTrue(state.lastGoodByMode.isEmpty())
        assertNull(state.favouriteNote)
        assertNull(state.ceilingNote)
        assertFalse(state.pinned)
        assertTrue(state.orderedFavourites.isEmpty())
    }

    @Test
    fun expandKeyJoinsGuidAndRunDate() {
        assertEquals("g1|261214", ExpandState.key("g1", "261214"))
    }

    @Test
    fun filterAndPlanPurposeEnumsCoverTheU7Set() {
        assertEquals(
            listOf(BoardFilter.All, BoardFilter.Next60, BoardFilter.TowardStar, BoardFilter.CallingAt),
            BoardFilter.entries,
        )
        assertEquals(
            listOf(PlanPurpose.Upcoming, PlanPurpose.Strip, PlanPurpose.Both),
            PlanPurpose.entries,
        )
        assertEquals(
            listOf(ExpandStatus.Loading, ExpandStatus.Loaded, ExpandStatus.Failed),
            ExpandStatus.entries,
        )
        assertEquals(BoardMode.Departures, BoardSessionState.openDefaults("BHM").mode)
    }
}
