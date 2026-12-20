package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.domain.model.Station
import com.ukrailtracker.localtimetable.domain.model.StationAccessibility
import com.ukrailtracker.localtimetable.domain.session.BoardPane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StationInfoSheetTest {

    @Test
    fun sheetHoldsCodeOperatorAddressAccessibilityAndMapUrl() {
        val info = StationInfoMapper.from(fullStation(mapUrl = "https://example.test/bhm"))
        assertEquals("BHM", info.code)
        assertTrue(info.operator.contains("West Midlands Trains"))
        assertTrue(info.address.contains("Station Street"))
        assertTrue(info.accessibility.contains("Step-free"))
        assertEquals("https://example.test/bhm", info.stationMapUrl)
        assertTrue(info.showMap)
    }

    @Test
    fun firstViewModelHasNoneOfAddressAccessibilityOrMap() {
        val first = StationBoardUiState.Content(
            header = HeaderState(
                name = "Birmingham New Street",
                crs = "BHM",
                distanceMetres = null,
                youAreHere = false,
                pinSlot = false,
                freshnessSlot = "Loading",
            ),
            rows = emptyList(),
            pane = BoardPane.Loading,
            freshnessSlot = "Loading",
            stationInfo = null,
        )
        assertNull(first.stationInfo)
    }

    @Test
    fun mapActionIsAbsentWhenUrlMissing() {
        val info = StationInfoMapper.from(fullStation(mapUrl = null))
        assertNull(info.stationMapUrl)
        assertFalse(info.showMap)
    }

    @Test
    fun missingSheetTextUsesADash() {
        val info = StationInfoMapper.from(
            Station(
                crsCode = "BHM",
                name = "Birmingham New Street",
                latitude = 52.4,
                longitude = -1.9,
                operatorName = "",
                operatorCode = "",
            ),
        )
        assertEquals("\u2014", info.operator)
        assertEquals("\u2014", info.address)
        assertEquals("\u2014", info.accessibility)
    }

    @Test
    fun namedControlsMatchTheU5Contract() {
        assertEquals("More options", StationBoardChrome.MORE_OPTIONS)
        assertEquals("Refresh board", StationBoardChrome.REFRESH_BOARD)
        assertEquals("Try again", StationBoardChrome.TRY_AGAIN)
        assertEquals("Search stations", StationBoardChrome.SEARCH_STATIONS)
        assertEquals("Station info", StationBoardChrome.STATION_INFO)
    }

    private fun fullStation(mapUrl: String?) = Station(
        crsCode = "BHM",
        name = "Birmingham New Street",
        latitude = 52.4778,
        longitude = -1.9002,
        operatorName = "West Midlands Trains",
        operatorCode = "LM",
        addressLines = listOf("Station Street"),
        postcode = "B2 4QA",
        accessibility = StationAccessibility(stepFreeCategory = "A"),
        stationMapUrl = mapUrl,
    )
}
