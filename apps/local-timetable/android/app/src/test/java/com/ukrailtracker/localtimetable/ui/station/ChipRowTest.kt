package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.session.BoardFilter
import com.ukrailtracker.localtimetable.domain.session.BoardSessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChipRowTest {

    @Test
    fun showMoreUsesPlannerFlagNotRowCountCeiling() {
        val fullLastPage = BoardSessionState.openDefaults("BHM").copy(
            pageCount = 1,
            showMore = false,
            lastGoodAnswer = com.ukrailtracker.localtimetable.domain.model.BoardAnswer(
                calendarDate = "261214",
                crs = "BHM",
                trains = emptyList(),
                hasMoreAfter = false,
            ),
            projection = null,
        )
        assertFalse(BoardChromeMapper.showMore(fullLastPage))
        assertTrue(
            BoardChromeMapper.showMore(
                fullLastPage.copy(showMore = true, lastGoodAnswer = fullLastPage.lastGoodAnswer!!.copy(hasMoreAfter = true)),
            ),
        )
    }

    @Test
    fun allChipUsesAllAndAllSelected() {
        assertEquals("All, selected", ChipRowCopy.allName(true))
        assertEquals("All", ChipRowCopy.allName(false))
    }

    @Test
    fun towardAndIdleCallingAtNamesMatchTheContract() {
        assertEquals("Toward favourites", ChipRowCopy.towardName(selected = false, unavailable = false))
        assertEquals("Toward favourites, selected", ChipRowCopy.towardName(selected = true, unavailable = false))
        assertEquals(ChipRowCopy.CALLING_AT_IDLE, ChipRowCopy.callingAtName(null, false))
    }

    @Test
    fun nextSixtyAccessibleNameIsNextSixtyMinutes() {
        assertEquals("Next 60 minutes", ChipRowCopy.nextSixtyName(false))
        assertEquals("Next 60 min", ChipRowCopy.NEXT_60)
    }

    @Test
    fun unavailableTowardAsksToPinAStationFirst() {
        assertEquals(
            "Toward favourites, unavailable: pin a station first",
            ChipRowCopy.towardName(selected = false, unavailable = true),
        )
    }

    @Test
    fun dimmedArrivalsChipsDoNotChangeTheFilterModel() {
        val state = BoardSessionState.openDefaults("BHM").copy(
            mode = BoardMode.Arrivals,
            orderedFavourites = listOf("WVH"),
        )
        val chips = BoardChromeMapper.chips(state, emptyMap())
        val toward = chips.first { it.kind == ChipKind.TowardStar }
        val calling = chips.first { it.kind == ChipKind.CallingAt }
        assertTrue(toward.dimmed)
        assertTrue(calling.dimmed)
        assertEquals(BoardFilter.All, state.filterKind)
        assertFalse(toward.selected)
    }
}
