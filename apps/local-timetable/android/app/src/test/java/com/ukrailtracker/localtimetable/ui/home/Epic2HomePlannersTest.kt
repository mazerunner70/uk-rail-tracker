package com.ukrailtracker.localtimetable.ui.home

import com.ukrailtracker.localtimetable.domain.commute.CardKey
import com.ukrailtracker.localtimetable.domain.commute.CommuteContextSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Epic2HomePlannersTest {
    @Test
    fun `HomeBoardCardPlanner enforces 3-card cap and bumps fetch limit when history exists`() {
        val planner = HomeBoardCardPlanner()
        val plan = planner.plan(
            context = CommuteContextSnapshot(
                serviceDate = "261227",
                nowKeyMinutes = 240,
                gpsAvailable = false,
                orderedJourneyPins = listOf(
                    CardKey("EUS", "MKC"),
                    CardKey("BHM", "COV"),
                    CardKey("CRE", "BHM"),
                    CardKey("WAT", "BHM"),
                ),
            ),
            pairsWithHistory = setOf("EUS" to "MKC"),
        )
        assertEquals(3, plan.requests.size)
        assertEquals(8, plan.requests[0].fetchLimit)
        assertEquals(4, plan.requests[0].displayRows)
        assertEquals(4, plan.requests[1].fetchLimit)
        assertEquals("departures", plan.requests[0].mode)
        assertTrue(plan.showEnableGpsCta)
    }

    @Test
    fun `WalkUpBoardPlanner caps at 4 destinations, deduplicates, and filters origin`() {
        val planner = WalkUpBoardPlanner()
        val requests = planner.plan(
            originCrs = "eus",
            orderedDestinations = listOf("EUS", "mkc", "MKC", "bhm", "cov", "cre", "rug"),
        )
        assertEquals(4, requests.size)
        assertEquals(listOf("MKC", "BHM", "COV", "CRE"), requests.map { it.toCrs })
        assertTrue(requests.all { it.originCrs == "EUS" && it.limit == 3 && it.mode == "departures" })
    }

    @Test
    fun `HomeAccessibility formats clear TalkBack descriptions`() {
        assertEquals(
            "London Euston to Milton Keynes Central, Commute window, aiming for 0900",
            HomeAccessibility.cardDescription(
                originName = "London Euston",
                destinationName = "Milton Keynes Central",
                reasonLabel = "Commute window",
                targetDepartureHhmm = "0900",
            ),
        )
        assertEquals(
            "0845 to Birmingham New Street, platform 4, delayed by 5 minutes",
            HomeAccessibility.trainRowDescription(
                scheduledHhmm = "0845",
                destinationName = "Birmingham New Street",
                platform = "4",
                statusLabel = "delayed",
                delayMinutes = 5,
            ),
        )
    }
}
