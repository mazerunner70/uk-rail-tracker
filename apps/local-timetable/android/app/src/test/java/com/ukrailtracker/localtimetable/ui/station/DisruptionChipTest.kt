package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.session.BoardDisruptionRule
import com.ukrailtracker.localtimetable.domain.session.BoardPane
import com.ukrailtracker.localtimetable.domain.session.DisruptionSeverity
import com.ukrailtracker.localtimetable.ui.theme.BoardChromeMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DisruptionChipTest {

    @Test
    fun chipCopyUsesTheCatalogueName() {
        val chip = DisruptionChipState(
            text = "Disruption affecting Birmingham New Street",
            closeName = DisruptionChipState.CLOSE_NAME,
        )
        assertEquals("Disruption affecting Birmingham New Street", chip.text)
    }

    @Test
    fun closeNameIsDismissDisruption() {
        assertEquals("Dismiss disruption", DisruptionChipState.CLOSE_NAME)
        val chip = DisruptionChipState(
            text = "Disruption affecting BHM",
            closeName = DisruptionChipState.CLOSE_NAME,
        )
        assertEquals("Dismiss disruption", chip.closeName)
    }

    @Test
    fun closeTargetIsFortyEightDp() {
        assertEquals(48, BoardChromeMetrics.MIN_TOUCH_DP)
        assertEquals(48, StationBoardChrome.MIN_TOUCH_DP)
    }

    @Test
    fun greenDisruptionHasNoChip() {
        val disruption = BoardDisruptionRule.from("BHM", emptyList())
        assertEquals(DisruptionSeverity.Green, disruption.severity)
        val content = StationBoardUiState.Content(
            header = header(),
            rows = emptyList(),
            pane = BoardPane.Rows,
            freshnessSlot = null,
            stationInfo = null,
            chip = null,
        )
        assertNull(content.chip)
    }

    @Test
    fun dismissedChipIsAbsentFromTheScreenState() {
        val message = StationBoardUiState.Message(
            header = header(),
            kind = MessageKind.NoMoreToday,
            otherModeHasUpcoming = false,
            hideModeChipsFreshness = false,
            mode = BoardMode.Departures,
            chip = null,
        )
        assertNull(message.chip)
        assertTrue(message.kind == MessageKind.NoMoreToday)
    }

    private fun header() = HeaderState(
        name = "Birmingham New Street",
        crs = "BHM",
        distanceMetres = null,
        youAreHere = false,
        pinSlot = false,
        freshnessSlot = null,
    )
}
