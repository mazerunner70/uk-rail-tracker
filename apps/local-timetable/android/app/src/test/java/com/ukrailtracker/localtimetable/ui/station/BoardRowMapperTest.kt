package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.model.BoardRowModel
import com.ukrailtracker.localtimetable.domain.model.RowSection
import com.ukrailtracker.localtimetable.domain.model.RowStatus
import com.ukrailtracker.localtimetable.domain.model.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardRowMapperTest {

    private val stations = mapOf(
        "BHM" to station("BHM", "Birmingham New Street"),
        "WVH" to station("WVH", "  Wolverhampton  "),
        "ZZZ" to station("ZZZ", "   "),
    )

    @Test
    fun scheduledAndExpectedStaySeparate() {
        val ui = BoardRowMapper.map(
            row(scheduled = "1842", expected = "1845", status = RowStatus.Delayed, delay = 3),
            stations,
        )
        assertEquals("18:42", ui.scheduledLabel)
        assertEquals("18:45", ui.expectedLabel)
    }

    @Test
    fun noForecastBecomesScheduledWithoutExpected() {
        val ui = BoardRowMapper.map(
            row(scheduled = "1842", expected = null, status = RowStatus.Scheduled),
            stations,
        )
        assertNull(ui.expectedLabel)
        assertEquals("Scheduled", ui.statusWord)
        assertNull(ui.delayLabel)
    }

    @Test
    fun unknownPlatformUsesTheDash() {
        val ui = BoardRowMapper.map(
            row(platform = null, platformDisplay = BoardRowModel.PLATFORM_DASH),
            stations,
        )
        assertEquals(BoardRowModel.PLATFORM_DASH, ui.platformDisplay)
    }

    @Test
    fun delayLabelAppearsOnlyWhenDelayed() {
        val delayed = BoardRowMapper.map(
            row(status = RowStatus.Delayed, delay = 2, expected = "1844"),
            stations,
        )
        assertEquals("+2", delayed.delayLabel)
        val cancelled = BoardRowMapper.map(
            row(status = RowStatus.Cancelled, delay = 4, cancelled = true),
            stations,
        )
        assertNull(cancelled.delayLabel)
        val onTime = BoardRowMapper.map(row(status = RowStatus.OnTime, delay = 0), stations)
        assertNull(onTime.delayLabel)
    }

    @Test
    fun cancelledRowSetsIsCancelled() {
        val ui = BoardRowMapper.map(
            row(status = RowStatus.Deactivated, cancelled = true),
            stations,
        )
        assertTrue(ui.isCancelled)
        assertEquals("Cancelled", ui.statusWord)
    }

    @Test
    fun placeNameIsTrimmedCatalogueNameElseCrs() {
        val named = BoardRowMapper.map(row(dest = "WVH"), stations)
        assertEquals("Wolverhampton", named.placeName)
        val blank = BoardRowMapper.map(row(dest = "ZZZ"), stations)
        assertEquals("ZZZ", blank.placeName)
        val missing = BoardRowMapper.map(row(dest = "ABC"), stations)
        assertEquals("ABC", missing.placeName)
        assertFalse(named.placeName.isBlank())
    }

    @Test
    fun arrivalsUseOriginPlace() {
        val ui = BoardRowMapper.map(
            row(mode = BoardMode.Arrivals, origin = "WVH", dest = "BHM"),
            stations,
        )
        assertEquals("Wolverhampton", ui.placeName)
        assertTrue(ui.arrivalsFrom)
    }

    @Test
    fun callingHintFormatsViaNamesAndOmitsWhenEmpty() {
        val named = BoardRowMapper.map(
            row().copy(callingHint = listOf("WVH", "BHM")),
            stations,
        )
        assertEquals("via Wolverhampton, Birmingham New Street", named.callingHint)
        val empty = BoardRowMapper.map(row(), stations)
        assertNull(empty.callingHint)
        val missing = BoardRowMapper.callingHint(listOf("ABC"), stations)
        assertEquals("via ABC", missing)
    }

    @Test
    fun cancelledRowHasNoChevronAndLiveRowDoes() {
        val live = BoardRowMapper.map(row(), stations)
        assertTrue(live.showChevron)
        val cancelled = BoardRowMapper.map(
            row(status = RowStatus.Cancelled, cancelled = true),
            stations,
        )
        assertFalse(cancelled.showChevron)
    }

    @Test
    fun rowKeyIsTheProjectorKey() {
        val ui = BoardRowMapper.map(row(key = "g1:2"), stations)
        assertEquals("g1:2", ui.key)
        assertTrue(ui.spokenPhrase.isNotBlank())
    }

    @Test
    fun mapPlusPhraseMedianForTwoHundredRowsStaysInsideBudget() {
        val rows = (0 until 200).map { index ->
            row(key = "g$index:0", dest = "WVH", scheduled = "18%02d".format(index % 60))
        }
        val samples = LongArray(30)
        repeat(30) { run ->
            val started = System.nanoTime()
            BoardRowMapper.mapAll(rows, stations)
            samples[run] = (System.nanoTime() - started) / 1_000_000L
        }
        samples.sort()
        val median = samples[(samples.size - 1) / 2]
        println("NFR1.5 map-plus-phrase medianMs=$median")
        assertTrue("median $median ms exceeds 50 ms", median <= 50L)
    }

    private fun station(crs: String, name: String) = Station(
        crsCode = crs,
        name = name,
        latitude = 52.0,
        longitude = -1.9,
        operatorName = "West Midlands Trains",
        operatorCode = "LM",
    )

    private fun row(
        key: String = "g1:0",
        scheduled: String = "1842",
        expected: String? = "1842",
        status: RowStatus = RowStatus.OnTime,
        delay: Int? = null,
        platform: String? = "4",
        platformDisplay: String = platform ?: BoardRowModel.PLATFORM_DASH,
        cancelled: Boolean = false,
        dest: String = "BHM",
        origin: String = "WVH",
        mode: BoardMode = BoardMode.Departures,
    ) = BoardRowModel(
        key = key,
        serviceGuid = "g1",
        trainUid = "U1",
        callIndex = 0,
        runDate = "261214",
        scheduledHhmm = scheduled,
        expectedHhmm = expected,
        effectiveKey = 1,
        originCrs = origin,
        destCrs = dest,
        platform = platform,
        platformDisplay = platformDisplay,
        status = status,
        delayMinutes = delay,
        wireDelayMinutes = delay,
        callingHint = emptyList(),
        isCancelled = cancelled,
        upcoming = true,
        section = RowSection.Upcoming,
        mode = mode,
    )
}
