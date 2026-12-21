package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.domain.model.BoardRowModel
import com.ukrailtracker.localtimetable.domain.model.CallingPointStop
import com.ukrailtracker.localtimetable.domain.model.RowSection
import com.ukrailtracker.localtimetable.domain.model.RowStatus
import com.ukrailtracker.localtimetable.domain.model.Station
import com.ukrailtracker.localtimetable.domain.session.ExpandState
import com.ukrailtracker.localtimetable.domain.session.ExpandStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallingPointsPaneTest {

    @Test
    fun loadingCopyIsLoadingStops() {
        assertEquals("Loading stops…", CallingPointsCopy.LOADING)
        val expansion = ExpandState("g1", "261214", ExpandStatus.Loading)
        assertEquals(ExpandStatus.Loading, expansion.status)
    }

    @Test
    fun failedCopyOffersTryAgain() {
        assertEquals("Couldn't load stops", CallingPointsCopy.FAILED)
        assertEquals("Try again", CallingPointsCopy.TRY_AGAIN)
        val expansion = ExpandState("g1", "261214", ExpandStatus.Failed)
        assertEquals(ExpandStatus.Failed, expansion.status)
    }

    @Test
    fun cancelledRowHasNoChevron() {
        val ui = BoardRowMapper.map(
            row(cancelled = true, status = RowStatus.Cancelled),
            stations(),
        )
        assertTrue(ui.isCancelled)
        assertFalse(ui.showChevron)
    }

    @Test
    fun trackTrainAndAlertCopyMatchTheContract() {
        assertEquals("Track train", CallingPointsCopy.TRACK_TRAIN)
        assertEquals("Coming soon", CallingPointsCopy.ALERT)
    }

    @Test
    fun callingHintUsesCatalogueNamesAndOmitsWhenEmpty() {
        val named = BoardRowMapper.callingHint(listOf("WVH", "BHM"), stations())
        assertEquals("via Wolverhampton, Birmingham New Street", named)
        assertEquals(null, BoardRowMapper.callingHint(emptyList(), stations()))
        val missing = BoardRowMapper.callingHint(listOf("ZZZ"), stations())
        assertEquals("via ZZZ", missing)
    }

    @Test
    fun onlyStopsBeforeThisStationArePassed() {
        val stops = listOf(
            CallingPointStop(crs = "WVH"),
            CallingPointStop(crs = "BHM"),
            CallingPointStop(crs = "COV"),
        )
        val here = BoardChromeMapper.thisStationIndex(stops, "BHM")
        assertEquals(1, here)
        assertTrue(BoardChromeMapper.callingPointPassed(0, here))
        assertFalse(BoardChromeMapper.callingPointPassed(1, here))
        assertFalse(BoardChromeMapper.callingPointPassed(2, here))
    }

    private fun stations() = mapOf(
        "BHM" to station("BHM", "Birmingham New Street"),
        "WVH" to station("WVH", "Wolverhampton"),
    )

    private fun station(crs: String, name: String) = Station(
        crsCode = crs,
        name = name,
        latitude = 52.0,
        longitude = -1.9,
        operatorName = "West Midlands Trains",
        operatorCode = "LM",
    )

    private fun row(
        cancelled: Boolean = false,
        status: RowStatus = RowStatus.OnTime,
    ) = BoardRowModel(
        key = "g1:0",
        serviceGuid = "g1",
        trainUid = "U1",
        callIndex = 0,
        runDate = "261214",
        scheduledHhmm = "1000",
        expectedHhmm = "1000",
        effectiveKey = 1,
        originCrs = "WVH",
        destCrs = "BHM",
        platform = "4",
        platformDisplay = "4",
        status = status,
        delayMinutes = null,
        wireDelayMinutes = null,
        callingHint = emptyList(),
        isCancelled = cancelled,
        upcoming = true,
        section = RowSection.Upcoming,
        mode = com.ukrailtracker.localtimetable.domain.board.BoardMode.Departures,
    )
}
