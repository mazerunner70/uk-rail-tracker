package com.ukrailtracker.localtimetable.domain.board

import com.ukrailtracker.localtimetable.domain.model.BoardRowModel
import com.ukrailtracker.localtimetable.domain.model.RowSection
import com.ukrailtracker.localtimetable.domain.model.RowStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RowPhraseBuilderTest {

    @Test
    fun departuresOnTimeUsesToAndPlatform() {
        assertEquals(
            "18:42 to Birmingham New Street, platform 4, on time",
            RowPhraseBuilder.phrase(row(status = RowStatus.OnTime, platform = "4"), "Birmingham New Street"),
        )
    }

    @Test
    fun oneMinuteLateUsesMinuteSingular() {
        val phrase = RowPhraseBuilder.phrase(
            row(status = RowStatus.Delayed, delayMinutes = 1, platform = "4"),
            "Birmingham New Street",
        )
        assertEquals("18:42 to Birmingham New Street, platform 4, one minute late", phrase)
    }

    @Test
    fun twoMinutesLateUsesMinutesPlural() {
        val phrase = RowPhraseBuilder.phrase(
            row(status = RowStatus.Delayed, delayMinutes = 2, platform = "4"),
            "Birmingham New Street",
        )
        assertEquals("18:42 to Birmingham New Street, platform 4, two minutes late", phrase)
    }

    @Test
    fun missingPlatformIsSpokenAsNotKnown() {
        val phrase = RowPhraseBuilder.phrase(
            row(status = RowStatus.OnTime, platform = null),
            "Birmingham New Street",
        )
        assertEquals("18:42 to Birmingham New Street, platform not known, on time", phrase)
    }

    @Test
    fun cancelledOmitsPlatformAndStatus() {
        val phrase = RowPhraseBuilder.phrase(
            row(status = RowStatus.Cancelled, isCancelled = true, platform = "4"),
            "Birmingham New Street",
        )
        assertEquals("18:42 to Birmingham New Street, cancelled", phrase)
    }

    @Test
    fun arrivalsOnTimeUsesFrom() {
        val phrase = RowPhraseBuilder.phrase(
            row(
                status = RowStatus.OnTime,
                platform = "2",
                mode = BoardMode.Arrivals,
                originCrs = "WVH",
            ),
            "Wolverhampton",
        )
        assertEquals("18:42 from Wolverhampton, platform 2, on time", phrase)
    }

    @Test
    fun noForecastIsScheduled() {
        val phrase = RowPhraseBuilder.phrase(
            row(status = RowStatus.Scheduled, expectedHhmm = null, platform = "4"),
            "Birmingham New Street",
        )
        assertEquals("18:42 to Birmingham New Street, platform 4, scheduled", phrase)
    }

    @Test
    fun noPhraseContainsDashNullOrNaN() {
        val phrases = listOf(
            RowPhraseBuilder.phrase(row(status = RowStatus.OnTime, platform = null), "Place"),
            RowPhraseBuilder.phrase(row(status = RowStatus.Cancelled, isCancelled = true), "Place"),
            RowPhraseBuilder.phrase(row(status = RowStatus.Delayed, delayMinutes = 1), ""),
            RowPhraseBuilder.phrase(row(status = RowStatus.Scheduled), "  "),
        )
        phrases.forEach { phrase ->
            assertFalse(phrase.contains("\u2014"))
            assertFalse(phrase.contains("—"))
            assertFalse(phrase.contains("null"))
            assertFalse(phrase.contains("NaN"))
            assertFalse(phrase.isBlank())
        }
    }

    private fun row(
        status: RowStatus,
        platform: String? = "4",
        delayMinutes: Int? = null,
        expectedHhmm: String? = "1842",
        isCancelled: Boolean = false,
        mode: BoardMode = BoardMode.Departures,
        originCrs: String = "WVH",
    ) = BoardRowModel(
        key = "g1:0",
        serviceGuid = "g1",
        trainUid = "U1",
        callIndex = 0,
        runDate = "261214",
        scheduledHhmm = "1842",
        expectedHhmm = expectedHhmm,
        effectiveKey = 1,
        originCrs = originCrs,
        destCrs = "BHM",
        platform = platform,
        platformDisplay = platform ?: BoardRowModel.PLATFORM_DASH,
        status = status,
        delayMinutes = delayMinutes,
        wireDelayMinutes = delayMinutes,
        callingHint = emptyList(),
        isCancelled = isCancelled,
        upcoming = true,
        section = RowSection.Upcoming,
        mode = mode,
    )
}
