package com.ukrailtracker.localtimetable.domain.session

import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class BoardCacheEntryTest {

    private val now = ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, LondonServiceDayClock.LONDON)

    @Test
    fun formatVersionConstantIsOne() {
        assertEquals(1, BoardCacheEntry.FORMAT_VERSION)
    }

    @Test
    fun entryHoldsTheC12Fields() {
        val answer = BoardAnswer(calendarDate = "261214", crs = "BHM", trains = emptyList())
        val entry = BoardCacheEntry(
            formatVersion = BoardCacheEntry.FORMAT_VERSION,
            crs = "BHM",
            serviceDate = "261214",
            cutover = "0400",
            fetchedAt = now,
            lastOpenedAt = now.plusMinutes(2),
            answer = answer,
        )
        assertEquals(1, entry.formatVersion)
        assertEquals("BHM", entry.crs)
        assertEquals("261214", entry.serviceDate)
        assertEquals("0400", entry.cutover)
        assertEquals(now, entry.fetchedAt)
        assertEquals(now.plusMinutes(2), entry.lastOpenedAt)
        assertSame(answer, entry.answer)
    }

    @Test
    fun freshnessAndDisruptionTypesCoverTheC7Set() {
        assertEquals(listOf(Freshness.Live, Freshness.Cached, Freshness.Stale), Freshness.entries)
        assertEquals(
            listOf(DisruptionSeverity.Green, DisruptionSeverity.Amber, DisruptionSeverity.Red),
            DisruptionSeverity.entries,
        )
    }

    @Test
    fun freshnessViewKeepsAgeAndOptionalAnnouncement() {
        val view = FreshnessView(
            state = Freshness.Live,
            shortAge = "12 s",
            spokenAge = "12 seconds ago",
            announce = null,
        )
        assertEquals(Freshness.Live, view.state)
        assertEquals("12 s", view.shortAge)
        assertEquals("12 seconds ago", view.spokenAge)
        assertEquals(null, view.announce)
        val announced = view.copy(announce = Freshness.Stale)
        assertEquals(Freshness.Stale, announced.announce)
    }

    @Test
    fun boardDisruptionHoldsCountsAndSeverity() {
        val disruption = BoardDisruption(
            crs = "BHM",
            severity = DisruptionSeverity.Red,
            cancelledCount = 1,
            delayedCount = 2,
            maxDelayMinutes = 16,
        )
        assertEquals("BHM", disruption.crs)
        assertEquals(DisruptionSeverity.Red, disruption.severity)
        assertEquals(1, disruption.cancelledCount)
        assertEquals(2, disruption.delayedCount)
        assertEquals(16, disruption.maxDelayMinutes)
    }
}
