package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.model.RowStatus
import com.ukrailtracker.localtimetable.domain.session.BoardPane
import com.ukrailtracker.localtimetable.domain.session.Freshness
import com.ukrailtracker.localtimetable.domain.session.FreshnessView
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

    @Test
    fun messageCanCarryPillAndChipForNoMoreToday() {
        val pill = FreshnessView(
            state = Freshness.Cached,
            shortAge = "2 h",
            spokenAge = "2 hours ago",
            announce = null,
        )
        val chip = DisruptionChipState(
            text = "Disruption affecting Birmingham New Street",
            closeName = DisruptionChipState.CLOSE_NAME,
        )
        val message = StationBoardUiState.Message(
            header = header().copy(freshnessSlot = null),
            kind = MessageKind.NoMoreToday,
            otherModeHasUpcoming = false,
            hideModeChipsFreshness = false,
            freshness = pill,
            chip = chip,
        )
        assertEquals(MessageKind.NoMoreToday, message.kind)
        assertEquals(Freshness.Cached, message.freshness?.state)
        assertEquals("Disruption affecting Birmingham New Street", message.chip?.text)
        assertEquals("Dismiss disruption", message.chip?.closeName)
    }

    @Test
    fun disruptionChipCloseNameIsDismissDisruption() {
        val chip = DisruptionChipState(
            text = "Disruption affecting BHM",
            closeName = DisruptionChipState.CLOSE_NAME,
        )
        assertEquals("Dismiss disruption", chip.closeName)
        assertEquals("Dismiss disruption", DisruptionChipState.CLOSE_NAME)
    }

    @Test
    fun noDataMessageHidesThePill() {
        val message = StationBoardUiState.Message(
            header = header().copy(freshnessSlot = null),
            kind = MessageKind.NoData,
            otherModeHasUpcoming = false,
            hideModeChipsFreshness = true,
            freshness = null,
        )
        assertNull(message.freshness)
        assertTrue(message.hideModeChipsFreshness)
    }

    @Test
    fun noMoreTodayKeepsThePillWhenAGoodAnswerExists() {
        val pill = FreshnessView(
            state = Freshness.Live,
            shortAge = "12 s",
            spokenAge = "12 seconds ago",
            announce = Freshness.Live,
        )
        val message = StationBoardUiState.Message(
            header = header().copy(freshnessSlot = null),
            kind = MessageKind.NoMoreToday,
            otherModeHasUpcoming = true,
            hideModeChipsFreshness = false,
            freshness = pill,
        )
        assertEquals(Freshness.Live, message.freshness?.state)
        assertEquals("12 seconds ago", message.freshness?.spokenAge)
    }

    @Test
    fun contentFreshnessStaysNullUntilABoardExists() {
        val state = StationBoardUiState.Content(
            header = header(),
            rows = emptyList(),
            pane = BoardPane.Loading,
            freshnessSlot = "Loading",
            stationInfo = null,
        )
        assertNull(state.freshness)
        assertNull(state.chip)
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
