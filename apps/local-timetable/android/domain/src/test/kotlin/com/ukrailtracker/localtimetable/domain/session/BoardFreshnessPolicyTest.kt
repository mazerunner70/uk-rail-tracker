package com.ukrailtracker.localtimetable.domain.session

import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoardFreshnessPolicyTest {

    private val now = ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, LondonServiceDayClock.LONDON)

    @Test
    fun cachedWinsWhileTheFirstLiveRefreshHasNotCompleted() {
        val view = BoardFreshnessPolicy.choose(
            fromCacheAwaitingLive = true,
            lastRefreshFailed = false,
            receivedAt = now.minusHours(2),
            now = now,
            previousState = null,
        )
        assertEquals(Freshness.Cached, view.state)
        assertEquals("2 h", view.shortAge)
        assertEquals("2 hours ago", view.spokenAge)
        assertNull(view.announce)
    }

    @Test
    fun exactlyNinetySecondsIsLive() {
        val view = BoardFreshnessPolicy.choose(
            fromCacheAwaitingLive = false,
            lastRefreshFailed = false,
            receivedAt = now.minusSeconds(90),
            now = now,
            previousState = Freshness.Live,
        )
        assertEquals(Freshness.Live, view.state)
        assertEquals("1 min", view.shortAge)
    }

    @Test
    fun ninetySecondsPlusOneMillisecondIsStale() {
        val view = BoardFreshnessPolicy.choose(
            fromCacheAwaitingLive = false,
            lastRefreshFailed = false,
            receivedAt = now.minusSeconds(90).minusNanos(1_000_000),
            now = now,
            previousState = Freshness.Live,
        )
        assertEquals(Freshness.Stale, view.state)
        assertEquals(Freshness.Stale, view.announce)
    }

    @Test
    fun failedRefreshIsStaleEvenWhenAgeIsYoung() {
        val view = BoardFreshnessPolicy.choose(
            fromCacheAwaitingLive = false,
            lastRefreshFailed = true,
            receivedAt = now.minusSeconds(12),
            now = now,
            previousState = Freshness.Live,
        )
        assertEquals(Freshness.Stale, view.state)
        assertEquals("12 s", view.shortAge)
        assertEquals("12 seconds ago", view.spokenAge)
        assertEquals(Freshness.Stale, view.announce)
    }

    @Test
    fun returningToLiveAnnouncesOnce() {
        val view = BoardFreshnessPolicy.choose(
            fromCacheAwaitingLive = false,
            lastRefreshFailed = false,
            receivedAt = now,
            now = now,
            previousState = Freshness.Stale,
        )
        assertEquals(Freshness.Live, view.state)
        assertEquals(Freshness.Live, view.announce)
    }

    @Test
    fun negativeAgeClampsToZero() {
        assertEquals(0L, BoardFreshnessPolicy.ageMs(now.plusSeconds(5), now))
        val view = BoardFreshnessPolicy.choose(
            fromCacheAwaitingLive = false,
            lastRefreshFailed = false,
            receivedAt = now.plusSeconds(5),
            now = now,
            previousState = Freshness.Live,
        )
        assertEquals("0 s", view.shortAge)
        assertEquals("0 seconds ago", view.spokenAge)
    }

    @Test
    fun ageUnitsUseMinutesThenHours() {
        assertEquals("59 s", BoardFreshnessPolicy.shortAge(59_000))
        assertEquals("59 seconds ago", BoardFreshnessPolicy.spokenAge(59_000))
        assertEquals("1 min", BoardFreshnessPolicy.shortAge(60_000))
        assertEquals("1 minutes ago", BoardFreshnessPolicy.spokenAge(60_000))
        assertEquals("3 min", BoardFreshnessPolicy.shortAge(180_000))
        assertEquals("3 minutes ago", BoardFreshnessPolicy.spokenAge(180_000))
        assertEquals("1 h", BoardFreshnessPolicy.shortAge(3_600_000))
        assertEquals("1 hours ago", BoardFreshnessPolicy.spokenAge(3_600_000))
        assertEquals("2 h", BoardFreshnessPolicy.shortAge(7_200_000))
        assertEquals("2 hours ago", BoardFreshnessPolicy.spokenAge(7_200_000))
    }

    @Test
    fun ageTextUpdatesDoNotAnnounce() {
        val view = BoardFreshnessPolicy.choose(
            fromCacheAwaitingLive = false,
            lastRefreshFailed = false,
            receivedAt = now.minusSeconds(20),
            now = now,
            previousState = Freshness.Live,
        )
        assertEquals(Freshness.Live, view.state)
        assertNull(view.announce)
    }
}
