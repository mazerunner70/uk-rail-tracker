package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.model.RowStatus
import com.ukrailtracker.localtimetable.domain.session.BoardPane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StationBoardUiStateTest {

    @Test
    fun firstViewContentHasNoStationInfoFields() {
        val state = StationBoardUiState.Content(
            header = header(),
            rows = emptyList(),
            pane = BoardPane.Loading,
            freshnessSlot = "Loading",
            stationInfo = null,
        )
        assertNull(state.stationInfo)
        assertEquals(BoardPane.Loading, state.pane)
    }

    @Test
    fun headerSlotsStayFalseAndDistanceMayBeOmitted() {
        val header = header()
        assertFalse(header.youAreHere)
        assertFalse(header.pinSlot)
        assertNull(header.distanceMetres)
        assertEquals("BHM", header.crs)
    }

    @Test
    fun boardRowUiKeepsScheduledAndExpectedApart() {
        val row = BoardRowUi(
            key = "g1:0",
            spokenPhrase = "18:42 to Birmingham New Street, platform 4, on time",
            scheduledLabel = "18:42",
            expectedLabel = "18:45",
            delayLabel = "+3",
            placeName = "Birmingham New Street",
            platformDisplay = "4",
            operatorName = "West Midlands Trains",
            statusWord = "Delayed",
            status = RowStatus.Delayed,
            isCancelled = false,
        )
        assertEquals("18:42", row.scheduledLabel)
        assertEquals("18:45", row.expectedLabel)
        assertEquals("+3", row.delayLabel)
    }

    @Test
    fun messageKindsAreTheFourW7Panes() {
        assertEquals(
            listOf(
                MessageKind.FirstLoadError,
                MessageKind.NotReady,
                MessageKind.NoData,
                MessageKind.NoMoreToday,
            ),
            MessageKind.entries,
        )
    }

    @Test
    fun messageKeepsStripSlotFalseAndNoDataHidesFreshness() {
        val message = StationBoardUiState.Message(
            header = header().copy(freshnessSlot = null),
            kind = MessageKind.NoData,
            otherModeHasUpcoming = false,
            hideModeChipsFreshness = true,
            stripSlot = false,
            mode = BoardMode.Departures,
        )
        assertFalse(message.stripSlot)
        assertTrue(message.hideModeChipsFreshness)
        assertEquals(MessageKind.NoData, message.kind)
    }

    @Test
    fun stationInfoHoldsSheetFieldsAndHidesMapWhenUrlMissing() {
        val withMap = StationInfoState(
            code = "BHM",
            operator = "West Midlands Trains",
            address = "Birmingham",
            accessibility = "Step-free: A",
            stationMapUrl = "https://example.test/map",
        )
        assertEquals("BHM", withMap.code)
        assertEquals("West Midlands Trains", withMap.operator)
        assertEquals("Birmingham", withMap.address)
        assertEquals("Step-free: A", withMap.accessibility)
        assertTrue(withMap.showMap)

        val noMap = withMap.copy(stationMapUrl = null)
        assertFalse(noMap.showMap)
    }

    private fun header() = HeaderState(
        name = "Birmingham New Street",
        crs = "BHM",
        distanceMetres = null,
        youAreHere = false,
        pinSlot = false,
        freshnessSlot = "Loading",
    )
}
