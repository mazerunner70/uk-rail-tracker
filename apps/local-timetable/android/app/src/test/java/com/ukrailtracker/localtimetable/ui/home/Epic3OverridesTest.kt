package com.ukrailtracker.localtimetable.ui.home

import com.ukrailtracker.localtimetable.data.local.datastore.TodayOverrideStore
import com.ukrailtracker.localtimetable.domain.commute.CardKey
import com.ukrailtracker.localtimetable.domain.commute.DestinationOverride
import com.ukrailtracker.localtimetable.domain.commute.TodayOverrideSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Epic3OverridesTest {
    @Test
    fun `TodayOverrideStore encode and decode round-trips cleanly`() {
        val snapshot = TodayOverrideSnapshot(
            serviceDate = "261227",
            promotedTopCard = CardKey("eus", "mkc"),
            destinationOverridesByOrigin = mapOf(
                "EUS" to DestinationOverride.AllDepartures,
                "BHM" to DestinationOverride.SpecificCrs("COV"),
            ),
        )
        val encoded = TodayOverrideStore.encode(snapshot)
        val decoded = TodayOverrideStore.decode(encoded)
        assertEquals("261227", decoded?.serviceDate)
        assertEquals(CardKey("EUS", "MKC"), decoded?.promotedTopCard)
        assertEquals(DestinationOverride.AllDepartures, decoded?.destinationOverridesByOrigin?.get("EUS"))
        assertEquals(DestinationOverride.SpecificCrs("COV"), decoded?.destinationOverridesByOrigin?.get("BHM"))
    }

    @Test
    fun `TodayOverrideChips formats pill and Aim labels and toggles Now origins`() {
        assertEquals("ALL", TodayOverrideChips.destinationPillLabel(null))
        assertEquals("MKC", TodayOverrideChips.destinationPillLabel("mkc"))
        assertEquals("Aim 09:00", TodayOverrideChips.aimChipLabel("0900"))
        assertEquals(setOf("EUS"), TodayOverrideChips.toggleNowOrigin(emptySet(), "eus"))
        assertEquals(emptySet<String>(), TodayOverrideChips.toggleNowOrigin(setOf("EUS"), "EUS"))
    }

    @Test
    fun `HomeOnboardingBannerState derives cold-start and GPS CTA correctly`() {
        val emptyNoGps = HomeOnboardingBannerState.derive(hasCards = false, gpsAvailable = false)
        assertTrue(emptyNoGps.showColdStartCard)
        assertTrue(emptyNoGps.showEnableGpsCta)
        assertTrue(emptyNoGps.showSetHomeWorkAction)

        val readyWithGps = HomeOnboardingBannerState.derive(hasCards = true, gpsAvailable = true)
        assertFalse(readyWithGps.showColdStartCard)
        assertFalse(readyWithGps.showEnableGpsCta)
    }
}
