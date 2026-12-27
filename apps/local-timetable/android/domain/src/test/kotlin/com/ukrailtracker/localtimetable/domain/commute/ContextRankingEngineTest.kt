package com.ukrailtracker.localtimetable.domain.commute

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextRankingEngineTest {
    private val engine = ContextRankingEngine()

    @Test
    fun `cold start with no pins and GPS off sets CTA and empty flag`() {
        val result = engine.rank(
            CommuteContextSnapshot(
                serviceDate = "261227",
                nowKeyMinutes = 240, // 08:00
                gpsAvailable = false,
            ),
        )
        assertTrue(result.isColdStart)
        assertTrue(result.showEnableGpsCta)
        assertTrue(result.cards.isEmpty())
    }

    @Test
    fun `today override promotes card to top and expires on next service date`() {
        val active = engine.rank(
            CommuteContextSnapshot(
                serviceDate = "261227",
                nowKeyMinutes = 240,
                gpsAvailable = false,
                orderedJourneyPins = listOf(CardKey("EUS", "MKC"), CardKey("BHM", "COV")),
                todayOverride = TodayOverrideSnapshot(
                    serviceDate = "261227",
                    promotedTopCard = CardKey("WAT", "BHM"),
                    destinationOverridesByOrigin = mapOf(
                        "EUS" to DestinationOverride.AllDepartures,
                    ),
                ),
            ),
        )
        assertEquals("WAT", active.cards[0].originCrs)
        assertEquals("BHM", active.cards[0].destinationCrs)
        assertEquals("today_override", active.cards[0].trace.ruleId)
        assertEquals("EUS", active.cards[1].originCrs)
        assertNull(active.cards[1].destinationCrs)

        val stale = engine.rank(
            CommuteContextSnapshot(
                serviceDate = "261228",
                nowKeyMinutes = 240,
                gpsAvailable = false,
                orderedJourneyPins = listOf(CardKey("EUS", "MKC")),
                todayOverride = TodayOverrideSnapshot(
                    serviceDate = "261227",
                    promotedTopCard = CardKey("WAT", "BHM"),
                ),
            ),
        )
        assertEquals("EUS", stale.cards[0].originCrs)
        assertEquals("MKC", stale.cards[0].destinationCrs)
    }

    @Test
    fun `unpinned station within 500m with trains promotes ahead of pinned 2km`() {
        val result = engine.rank(
            CommuteContextSnapshot(
                serviceDate = "261227",
                nowKeyMinutes = 240,
                gpsAvailable = true,
                homeCrs = "BHM",
                workCrs = "COV",
                nearbyStations = listOf(
                    NearbyStation("NO_TRAINS", 150.0, hasTrains = false),
                    NearbyStation("NEW", 300.0, hasTrains = true),
                    NearbyStation("BHM", 900.0, hasTrains = true),
                ),
            ),
        )
        assertEquals("NEW", result.cards[0].originCrs)
        assertEquals("gps_unpinned_500m", result.cards[0].trace.ruleId)
        assertEquals("BHM", result.cards[1].originCrs)
        assertEquals("COV", result.cards[1].destinationCrs)
        assertEquals("gps_pinned_2km", result.cards[1].trace.ruleId)
    }

    @Test
    fun `remote preview sets after to target minus 15m and Now toggle overrides it`() {
        val window = CommuteWindow(
            originCrs = "EUS",
            destinationCrs = "MKC",
            startKeyMinutes = 180, // 07:00
            endKeyMinutes = 360,   // 10:00
            targetDepartureKeyMinutes = 300, // 09:00
        )
        val preview = engine.rank(
            CommuteContextSnapshot(
                serviceDate = "261227",
                nowKeyMinutes = 240, // 08:00
                gpsAvailable = false,
                activeWindows = listOf(window),
            ),
        )
        assertTrue(preview.cards[0].isRemotePreview)
        assertEquals("0845", preview.cards[0].queryAfterHhmm)
        assertEquals("0900", preview.cards[0].targetDepartureHhmm)

        val immediate = engine.rank(
            CommuteContextSnapshot(
                serviceDate = "261227",
                nowKeyMinutes = 240,
                gpsAvailable = false,
                activeWindows = listOf(window),
                nowOverrideOrigins = setOf("EUS"),
            ),
        )
        assertFalse(immediate.cards[0].isRemotePreview)
        assertEquals("0800", immediate.cards[0].queryAfterHhmm)
        assertNull(immediate.cards[0].targetDepartureHhmm)
    }

    @Test
    fun `guards against crs equal to toCrs and caps at 3 cards`() {
        val result = engine.rank(
            CommuteContextSnapshot(
                serviceDate = "261227",
                nowKeyMinutes = 240,
                gpsAvailable = false,
                orderedJourneyPins = listOf(
                    CardKey("EUS", "EUS"),
                    CardKey("BHM", "COV"),
                    CardKey("MKC", "EUS"),
                    CardKey("CRE", "BHM"),
                ),
            ),
        )
        assertEquals(3, result.cards.size)
        assertNull(result.cards[0].destinationCrs)
    }
}
