package com.ukrailtracker.localtimetable.domain.spine

import com.ukrailtracker.localtimetable.domain.model.NetworkStop
import com.ukrailtracker.localtimetable.domain.model.NetworkTrain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JourneySpineTest {

    // -------------------------------------------------------------------------
    // journeysThroughStation / adjacentGraph
    // -------------------------------------------------------------------------

    @Test
    fun `keeps only journeys that call at S`() {
        val trains = listOf(
            train("a", listOf("HML", "APS", "KGL")),
            train("b", listOf("EUS", "WFJ", "MKC")),
        )
        assertEquals(
            listOf(listOf("HML", "APS", "KGL")),
            journeysThroughStation(trains, "aps"),
        )
    }

    @Test
    fun `builds undirected adjacency from consecutive stops`() {
        val g = adjacentGraph(listOf(listOf("HML", "APS", "KGL")))
        assertEquals(
            listOf("HML", "KGL"),
            (g["APS"] ?: emptySet()).sorted(),
        )
    }

    // -------------------------------------------------------------------------
    // mergeSpine
    // -------------------------------------------------------------------------

    @Test
    fun `inserts a stop one journey skips`() {
        val (spine) = mergeSpine(
            listOf(
                listOf("HML", "APS"),
                listOf("HML", "XOE", "APS"),
            ),
            "APS",
        )
        assertEquals(listOf("HML", "XOE", "APS"), spine)
    }

    @Test
    fun `keeps majority path on spine and records minority fork`() {
        val (spine, forks) = mergeSpine(
            listOf(
                listOf("APS", "KGL", "WFJ", "BUS"),
                listOf("APS", "KGL", "WFJ", "BUS"),
                listOf("APS", "KGL", "WFJ", "SAA"),
            ),
            "APS",
        )
        assertTrue(spine.contains("BUS"))
        assertEquals(false, spine.contains("SAA"))
        assertTrue(
            forks.any { it.atCrs == "WFJ" && it.nextCrs == "SAA" },
        )
    }

    @Test
    fun `merges both sides around S`() {
        val (spine) = mergeSpine(
            listOf(
                listOf("CED", "TRI", "APS", "KGL", "WFJ"),
                listOf("TRI", "BKM", "APS", "KGL", "WFJ", "BUS"),
            ),
            "APS",
        )
        assertTrue(spine.indexOf("CED") < spine.indexOf("TRI"))
        assertTrue(spine.indexOf("TRI") < spine.indexOf("APS"))
        assertTrue(spine.indexOf("APS") < spine.indexOf("KGL"))
        assertTrue(spine.contains("BKM") || spine.contains("TRI"))
        assertTrue(spine.contains("BUS") || spine.contains("WFJ"))
    }

    @Test
    fun `does not mirror when journeys run both directions through S`() {
        val north = listOf("CED", "TRI", "BKM", "XOE", "HML", "APS", "KGL", "WFJ", "BUS", "EUS")
        val south = north.reversed()
        val (spine) = mergeSpine(listOf(north, south, north, south), "APS")
        val at = spine.indexOf("APS")
        val left = spine.subList(maxOf(0, at - 5), at)
        val right = spine.subList(at + 1, minOf(spine.size, at + 6))
        assertNotEquals(left.joinToString("|"), right.reversed().joinToString("|"))
        assertTrue(right.contains("KGL") || left.contains("KGL"))
        assertTrue(right.contains("HML") || left.contains("HML"))
        assertEquals(spine.size, spine.toSet().size)
    }

    // -------------------------------------------------------------------------
    // windowAroundMergedSpine
    // -------------------------------------------------------------------------

    @Test
    fun `continues past a mid-spine station up to radius`() {
        val spine = listOf("A", "B", "C", "D", "E", "S", "F", "G", "H", "I", "J", "K")
        val window = windowAroundMergedSpine(spine, "S", 5)
        assertEquals(listOf("A", "B", "C", "D", "E", "S", "F", "G", "H", "I", "J"), window)
    }

    @Test
    fun `shortens only when the spine ends`() {
        val spine = listOf("S", "A", "B")
        assertEquals(listOf("S", "A", "B"), windowAroundMergedSpine(spine, "S", 5))
    }

    // -------------------------------------------------------------------------
    // sideBranchesAtWindow / mergedStationWindow
    // -------------------------------------------------------------------------

    @Test
    fun `attaches a side branch at a junction in the window`() {
        val journeys = listOf(
            listOf("APS", "KGL", "WFJ", "BUS", "EUS"),
            listOf("APS", "KGL", "WFJ", "BUS", "EUS"),
            listOf("APS", "KGL", "WFJ", "SAA"),
        )
        val (spine, forks) = mergeSpine(journeys, "APS")
        val window = windowAroundMergedSpine(spine, "APS", WINDOW_RADIUS)
        val graph = adjacentGraph(journeys)
        val branches = sideBranchesAtWindow(
            SideBranchesAtWindowArgs(
                spineWindow = window,
                fullSpine = spine,
                graph = graph,
                forks = forks,
                selectedCrs = "APS",
            )
        )
        val saa = branches.find { it.stations.contains("SAA") }
        assertNotNull(saa)
        assertEquals("WFJ", saa!!.junctionCrs)
    }

    @Test
    fun `mergedStationWindow returns null when no journeys through S`() {
        assertNull(
            mergedStationWindow(listOf(train("x", listOf("EUS", "MKC"))), "APS"),
        )
    }

    @Test
    fun `mergedStationWindow builds window past former line-style clamp`() {
        val trains = listOf(
            train("a", listOf("CED", "TRI", "BKM", "HML", "APS", "KGL", "WFJ", "BUS", "EUS")),
            train("b", listOf("TRI", "BKM", "HML", "APS", "KGL", "WFJ", "SAA")),
        )
        val merged = mergedStationWindow(trains, "APS")
        assertNotNull(merged)
        assertTrue(merged!!.window.contains("APS"))
        // Past WFJ when within ±5 of APS on merged spine
        assertTrue(
            merged.window.contains("BUS") || merged.sideBranches.any { it.stations.contains("SAA") },
        )
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun train(guid: String, crsList: List<String>) = NetworkTrain(
        serviceGuid = guid,
        problem = false,
        stops = crsList.map { crs -> NetworkStop(crs = crs, dep = "1200") },
    )
}
