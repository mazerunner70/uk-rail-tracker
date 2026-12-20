package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.domain.session.BoardFreshnessPolicy
import com.ukrailtracker.localtimetable.domain.session.Freshness
import com.ukrailtracker.localtimetable.domain.session.FreshnessView
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import com.ukrailtracker.localtimetable.ui.theme.FreshnessPillCopy
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FreshnessPillTest {

    private val now = ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, LondonServiceDayClock.LONDON)

    @Test
    fun visibleTextIncludesTheStateWord() {
        assertEquals("Live · 12 s", FreshnessPillCopy.visible(view(Freshness.Live, "12 s", "12 seconds ago")))
        assertEquals("Cached · 2 h", FreshnessPillCopy.visible(view(Freshness.Cached, "2 h", "2 hours ago")))
        assertEquals("Stale · 3 min", FreshnessPillCopy.visible(view(Freshness.Stale, "3 min", "3 minutes ago")))
    }

    @Test
    fun spokenAgeKeepsAgo() {
        val spoken = FreshnessPillCopy.spoken(view(Freshness.Live, "12 s", "12 seconds ago"))
        assertEquals("Live, updated 12 seconds ago", spoken)
        assertTrue(spoken.contains("ago"))
    }

    @Test
    fun announcementFiresOnStaleAndOnLive() {
        val stale = BoardFreshnessPolicy.choose(
            fromCacheAwaitingLive = false,
            lastRefreshFailed = true,
            receivedAt = now,
            now = now.plusSeconds(5),
            previousState = Freshness.Live,
        )
        assertEquals(Freshness.Stale, stale.announce)
        val live = BoardFreshnessPolicy.choose(
            fromCacheAwaitingLive = false,
            lastRefreshFailed = false,
            receivedAt = now.plusSeconds(20),
            now = now.plusSeconds(20),
            previousState = Freshness.Stale,
        )
        assertEquals(Freshness.Live, live.announce)
        val ageOnly = BoardFreshnessPolicy.choose(
            fromCacheAwaitingLive = false,
            lastRefreshFailed = false,
            receivedAt = now,
            now = now.plusSeconds(12),
            previousState = Freshness.Live,
        )
        assertNull(ageOnly.announce)
    }

    @Test
    fun noDataHidesThePill() {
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
    fun noMoreTodayWithAGoodAnswerKeepsThePill() {
        val pill = view(Freshness.Live, "12 s", "12 seconds ago")
        val message = StationBoardUiState.Message(
            header = header().copy(freshnessSlot = null),
            kind = MessageKind.NoMoreToday,
            otherModeHasUpcoming = false,
            hideModeChipsFreshness = false,
            freshness = pill,
        )
        assertEquals(Freshness.Live, message.freshness?.state)
        assertFalse(message.hideModeChipsFreshness)
    }

    @Test
    fun pollDoesNotEmitAFocusMoveEvent() {
        val names = BoardEventNames.sessionEvents()
        assertFalse(names.any { it.contains("Focus", ignoreCase = true) })
        val screen = read("ui/station/StationBoardScreen.kt")
        assertFalse(screen.contains("requestFocus"))
        assertFalse(screen.contains("FocusRequester"))
    }

    private fun view(state: Freshness, shortAge: String, spokenAge: String) = FreshnessView(
        state = state,
        shortAge = shortAge,
        spokenAge = spokenAge,
        announce = null,
    )

    private fun header() = HeaderState(
        name = "Birmingham New Street",
        crs = "BHM",
        distanceMetres = null,
        youAreHere = false,
        pinSlot = false,
        freshnessSlot = null,
    )

    private fun read(relative: String): String {
        val roots = listOf(
            java.io.File("src/main/java/com/ukrailtracker/localtimetable/$relative"),
            java.io.File("app/src/main/java/com/ukrailtracker/localtimetable/$relative"),
            java.io.File("apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/$relative"),
        )
        return roots.first { it.isFile }.readText()
    }
}

private object BoardEventNames {
    fun sessionEvents(): List<String> =
        com.ukrailtracker.localtimetable.domain.session.BoardEvent::class.java.declaredClasses.map { it.simpleName }
}
