package com.ukrailtracker.localtimetable.ui.nearby

import com.ukrailtracker.localtimetable.domain.model.BoardRowModel
import com.ukrailtracker.localtimetable.domain.model.RowStatus
import com.ukrailtracker.localtimetable.domain.model.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyCardCopyTest {

    @Test
    fun badgeTextIsYouAreHere() {
        assertEquals("You're here", NearbyPeekCopy.YOU_ARE_HERE)
        assertEquals("You're here", NearbyPeekCopy.YOU_ARE_HERE_NAME)
    }

    @Test
    fun peekLineShowsTimeDestinationAndPlatform() {
        val line = NearbyPeekCopy.line(onTimeRow(), catalogue())
        assertEquals("18:42 · Birmingham New Street · 4", line)
    }

    @Test
    fun peekLineIncludesDelayAndFallsBackToCrs() {
        val delayed = onTimeRow().copy(
            destCrs = "ZZZ",
            status = RowStatus.Delayed,
            delayMinutes = 3,
        )
        assertEquals("18:42 · +3 · ZZZ · 4", NearbyPeekCopy.line(delayed, emptyMap()))
    }

    @Test
    fun omittedPeekWhenLineBlank() {
        val row = NearbyStationRowUi(
            crsCode = "BHM",
            name = "Birmingham New Street",
            operator = "West Midlands Trains",
            distanceLabel = "80 m",
            youAreHere = true,
            peekLine = null,
        )
        assertTrue(row.youAreHere)
        assertNull(row.peekLine)
    }

    @Test
    fun peekAccessibleNamePrefixesTheLine() {
        assertEquals(
            "Next departure: 18:42 · Birmingham New Street · 4",
            NearbyPeekCopy.accessibleName("18:42 · Birmingham New Street · 4"),
        )
    }

    private fun catalogue() = mapOf(
        "BHM" to Station(
            crsCode = "BHM",
            name = "Birmingham New Street",
            latitude = 52.4778,
            longitude = -1.9002,
            operatorName = "West Midlands Trains",
            operatorCode = "LM",
        ),
    )

    private fun onTimeRow() = BoardRowModel(
        key = "g1:0",
        serviceGuid = "g1",
        trainUid = "u1",
        callIndex = 0,
        runDate = "261214",
        scheduledHhmm = "1842",
        expectedHhmm = "1842",
        effectiveKey = 1842,
        originCrs = "WVH",
        destCrs = "BHM",
        platform = "4",
        platformDisplay = "4",
        status = RowStatus.OnTime,
        delayMinutes = null,
        wireDelayMinutes = null,
        callingHint = emptyList(),
        isCancelled = false,
        upcoming = true,
        section = com.ukrailtracker.localtimetable.domain.model.RowSection.Upcoming,
        mode = com.ukrailtracker.localtimetable.domain.board.BoardMode.Departures,
    )
}
