package com.ukrailtracker.localtimetable.domain.route

import com.ukrailtracker.localtimetable.domain.model.CancelledTrain
import com.ukrailtracker.localtimetable.domain.model.CorridorLayout
import com.ukrailtracker.localtimetable.domain.model.NetworkDiagram
import com.ukrailtracker.localtimetable.domain.model.NetworkStop
import com.ukrailtracker.localtimetable.domain.model.NetworkTrain
import com.ukrailtracker.localtimetable.domain.model.SchematicLine
import com.ukrailtracker.localtimetable.domain.model.StationLayout
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import com.ukrailtracker.localtimetable.domain.spine.SideBranch
import com.ukrailtracker.localtimetable.domain.spine.mergedStationWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteTest {

    // -------------------------------------------------------------------------
    // placeTrain: at station vs between hop
    // -------------------------------------------------------------------------

    @Test
    fun `placeTrain returns AtStation when train is at a stop`() {
        val stops = listOf(
            NetworkStop(crs = "EUS", dep = "1200"),
            NetworkStop(crs = "MKC", arr = "1230", dep = "1231"),
            NetworkStop(crs = "BHM", arr = "1300"),
        )
        // At 12:30 the train has arrived at MKC.
        val place = placeTrain(stops, "1230")
        assertTrue(place is TrainPlace.AtStation)
        assertEquals("MKC", (place as TrainPlace.AtStation).crs)
        assertEquals("BHM", place.towardCrs)
        assertEquals("EUS", place.fromCrs)
    }

    @Test
    fun `placeTrain returns Between when train is in transit`() {
        val stops = listOf(
            NetworkStop(crs = "EUS", dep = "1200"),
            NetworkStop(crs = "MKC", arr = "1230"),
        )
        // At 12:15 the train has departed EUS but not yet arrived at MKC.
        val place = placeTrain(stops, "1215")
        assertTrue(place is TrainPlace.Between)
        val between = place as TrainPlace.Between
        assertEquals("EUS", between.fromCrs)
        assertEquals("MKC", between.toCrs)
        assertTrue(between.fraction > 0.0 && between.fraction < 1.0)
    }

    @Test
    fun `placeTrain returns AtStation at origin before departure`() {
        val stops = listOf(
            NetworkStop(crs = "EUS", dep = "1200"),
            NetworkStop(crs = "MKC", arr = "1230"),
        )
        // At 11:50 the train hasn't departed yet.
        val place = placeTrain(stops, "1150")
        assertTrue(place is TrainPlace.AtStation)
        assertEquals("EUS", (place as TrainPlace.AtStation).crs)
        assertNull(place.fromCrs)
        assertEquals("MKC", place.towardCrs)
    }

    @Test
    fun `placeTrain returns null for empty stops`() {
        assertNull(placeTrain(emptyList(), "1200"))
    }

    @Test
    fun `placeTrain handles overnight journey`() {
        val stops = listOf(
            NetworkStop(crs = "EUS", dep = "2300"),
            NetworkStop(crs = "EDI", arr = "0600"),
        )
        // At 02:00 the next day, train is in transit.
        val place = placeTrain(stops, "0200")
        assertTrue(place is TrainPlace.Between)
    }

    // -------------------------------------------------------------------------
    // placeOnSpine
    // -------------------------------------------------------------------------

    @Test
    fun `placeOnSpine returns progress for AtStation on spine`() {
        val spine = listOf("A", "B", "C", "D", "E")
        val place = TrainPlace.AtStation(crs = "C", towardCrs = "D", fromCrs = "B")
        val result = placeOnSpine(place, spine)
        assertNotNull(result)
        assertEquals(0.5, result!!.progress, 0.01)
        assertTrue(result.towardDest)
    }

    @Test
    fun `placeOnSpine returns progress for Between on spine`() {
        val spine = listOf("A", "B", "C", "D", "E")
        val place = TrainPlace.Between(fromCrs = "B", toCrs = "C", fraction = 0.5)
        val result = placeOnSpine(place, spine)
        assertNotNull(result)
        // Progress = (1 + 0.5 * 1) / 4 = 0.375
        assertEquals(0.375, result!!.progress, 0.01)
    }

    @Test
    fun `placeOnSpine returns null when AtStation not on spine`() {
        val spine = listOf("A", "B", "C")
        val place = TrainPlace.AtStation(crs = "X", towardCrs = null, fromCrs = null)
        assertNull(placeOnSpine(place, spine))
    }

    // -------------------------------------------------------------------------
    // resolveRouteWindow station path uses mergedStationWindow when journeys exist
    // -------------------------------------------------------------------------

    @Test
    fun `resolveRouteWindow for station uses mergedStationWindow when journeys exist`() {
        val trains = listOf(
            train("a", listOf("HML", "APS", "KGL", "WFJ", "BUS")),
            train("b", listOf("TRI", "APS", "KGL", "WFJ", "EUS")),
        )
        val diagram = simpleDiagram(listOf("HML", "APS", "KGL", "WFJ", "BUS", "EUS", "TRI"))

        val track = RouteTrack.Station(crs = "APS", lastWindowKey = null)
        val resolved = resolveRouteWindow(track, diagram, trains, null, "1200")

        assertNotNull(resolved)
        assertTrue(resolved!!.window.contains("APS"))
        // mergedStationWindow should produce a window that includes neighbours from journeys.
        val merged = mergedStationWindow(trains, "APS")
        assertNotNull(merged)
        assertEquals(merged!!.window, resolved.window)
    }

    @Test
    fun `resolveRouteWindow for station falls back to corridor when no journeys`() {
        val trains = emptyList<NetworkTrain>()
        val diagram = simpleDiagram(listOf("HML", "APS", "KGL"))

        val track = RouteTrack.Station(crs = "APS", lastWindowKey = null)
        val resolved = resolveRouteWindow(track, diagram, trains, null, "1200")

        assertNotNull(resolved)
        assertTrue(resolved!!.window.contains("APS"))
        assertEquals("at:APS", resolved.windowKey)
    }

    @Test
    fun `resolveRouteWindow for train tracks window around place`() {
        val trains = listOf(
            train("svc1", listOf("EUS", "MKC", "BHM"), dep = "1200", arr = "1300"),
        )
        val diagram = simpleDiagram(listOf("EUS", "MKC", "BHM"))

        val track = RouteTrack.Train(serviceGuid = "svc1", lastWindowKey = null)
        // At 12:45 train is between MKC and BHM.
        val resolved = resolveRouteWindow(track, diagram, trains, null, "1245")

        assertNotNull(resolved)
        assertEquals("svc1", resolved!!.selectedServiceGuid)
        assertTrue(resolved.window.contains("MKC") || resolved.window.contains("BHM"))
    }

    // -------------------------------------------------------------------------
    // pairMatchesCallingPoints earlier-then-later
    // -------------------------------------------------------------------------

    @Test
    fun `pairMatchesCallingPoints returns true when earlier before later`() {
        val points = listOf(
            TestCrsHolder("EUS"),
            TestCrsHolder("MKC"),
            TestCrsHolder("BHM"),
        )
        assertTrue(pairMatchesCallingPoints(points, "EUS", "BHM"))
        assertTrue(pairMatchesCallingPoints(points, "EUS", "MKC"))
        assertTrue(pairMatchesCallingPoints(points, "MKC", "BHM"))
    }

    @Test
    fun `pairMatchesCallingPoints returns false when later before earlier`() {
        val points = listOf(
            TestCrsHolder("EUS"),
            TestCrsHolder("MKC"),
            TestCrsHolder("BHM"),
        )
        assertEquals(false, pairMatchesCallingPoints(points, "BHM", "EUS"))
        assertEquals(false, pairMatchesCallingPoints(points, "MKC", "EUS"))
    }

    @Test
    fun `pairMatchesCallingPoints returns false when station not in list`() {
        val points = listOf(
            TestCrsHolder("EUS"),
            TestCrsHolder("MKC"),
        )
        assertEquals(false, pairMatchesCallingPoints(points, "EUS", "BHM"))
        assertEquals(false, pairMatchesCallingPoints(points, "XXX", "MKC"))
    }

    // -------------------------------------------------------------------------
    // derivePairFromNetwork
    // -------------------------------------------------------------------------

    @Test
    fun `derivePairFromNetwork includes matching trains`() {
        val trains = listOf(
            train("a", listOf("EUS", "MKC", "BHM")),
            train("b", listOf("BHM", "MKC", "EUS")), // Wrong direction
            train("c", listOf("EUS", "MKC")), // Doesn't reach BHM
        )
        val result = derivePairFromNetwork(
            trains = trains,
            cancellations = emptyList(),
            earlierCrs = "EUS",
            laterCrs = "BHM",
            calendarDate = "251123",
            nowHhmm = "1200",
        )
        assertNotNull(result)
        assertEquals(1, result!!.trains.size)
        assertEquals("a", result.trains[0].serviceGuid)
    }

    @Test
    fun `derivePairFromNetwork includes cancelled trains`() {
        val cancellations = listOf(
            CancelledTrain(
                serviceGuid = "cx",
                trainUid = "C12345",
                stops = listOf(
                    NetworkStop(crs = "EUS"),
                    NetworkStop(crs = "BHM"),
                ),
            ),
        )
        val result = derivePairFromNetwork(
            trains = emptyList(),
            cancellations = cancellations,
            earlierCrs = "EUS",
            laterCrs = "BHM",
            calendarDate = "251123",
            nowHhmm = "1200",
        )
        assertNotNull(result)
        assertEquals(1, result!!.trains.size)
        assertEquals("cancelled", result.trains[0].status)
        assertEquals("C12345", result.trains[0].trainUid)
    }

    // -------------------------------------------------------------------------
    // trainsOnWindowOrBranches
    // -------------------------------------------------------------------------

    @Test
    fun `trainsOnWindowOrBranches includes trains on spine`() {
        val trains = listOf(
            train("a", listOf("EUS", "MKC", "BHM")),
            train("b", listOf("XXX", "YYY")), // Not on window
        )
        val window = listOf("EUS", "MKC", "BHM")
        val result = trainsOnWindowOrBranches(trains, window, emptyList(), "1200")
        assertEquals(1, result.size)
        assertEquals("a", result[0].serviceGuid)
    }

    @Test
    fun `trainsOnWindowOrBranches includes trains on side branches`() {
        val trains = listOf(
            train("a", listOf("EUS", "MKC", "BHM")),
            train("b", listOf("MKC", "SAA")), // On side branch
        )
        val window = listOf("EUS", "MKC", "BHM")
        val sideBranches = listOf(SideBranch(junctionCrs = "MKC", stations = listOf("SAA")))
        val result = trainsOnWindowOrBranches(trains, window, sideBranches, "1200")
        assertEquals(2, result.size)
        assertTrue(result.any { it.serviceGuid == "a" })
        assertTrue(result.any { it.serviceGuid == "b" })
    }

    // -------------------------------------------------------------------------
    // trainEnds
    // -------------------------------------------------------------------------

    @Test
    fun `trainEnds extracts origin and dest from explicit fields`() {
        val train = NetworkTrain(
            serviceGuid = "x",
            originCrs = "EUS",
            destCrs = "BHM",
            problem = false,
        )
        val ends = trainEnds(train)
        assertNotNull(ends)
        assertEquals("EUS", ends!!.originCrs)
        assertEquals("BHM", ends.destCrs)
    }

    @Test
    fun `trainEnds falls back to stops when fields are null`() {
        val train = train("x", listOf("EUS", "MKC", "BHM"))
        val ends = trainEnds(train)
        assertNotNull(ends)
        assertEquals("EUS", ends!!.originCrs)
        assertEquals("BHM", ends.destCrs)
    }

    // -------------------------------------------------------------------------
    // windowAroundPlace / windowAroundStation
    // -------------------------------------------------------------------------

    @Test
    fun `windowAroundPlace slices spine around AtStation`() {
        val spine = listOf("A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K")
        val place = TrainPlace.AtStation(crs = "F", towardCrs = "G", fromCrs = "E")
        val window = windowAroundPlace(spine, place, radius = 3)
        assertEquals(listOf("C", "D", "E", "F", "G", "H", "I"), window)
    }

    @Test
    fun `windowAroundStation uses corridor geometry`() {
        val diagram = simpleDiagram(listOf("A", "B", "C", "D", "E"))
        val window = windowAroundStation(diagram, "C", radius = 2)
        assertEquals(listOf("A", "B", "C", "D", "E"), window)
    }

    // -------------------------------------------------------------------------
    // segmentSeverity / stripLayout
    // -------------------------------------------------------------------------

    @Test
    fun `segmentSeverity marks hop minor for delayed train`() {
        val spine = listOf("EUS", "MKC", "BHM")
        val delayed = NetworkTrain(
            serviceGuid = "late",
            originCrs = "EUS",
            destCrs = "BHM",
            problem = true,
            statusLabel = StatusLabel.Delayed,
            stops = listOf(
                NetworkStop(crs = "EUS", dep = "1000"),
                NetworkStop(crs = "MKC", arr = "1100", dep = "1105"),
                NetworkStop(crs = "BHM", arr = "1200"),
            ),
        )
        assertEquals(
            listOf(SegmentSeverity.Minor, SegmentSeverity.OnTime),
            segmentSeverity(spine, listOf(delayed), "1030"),
        )
    }

    @Test
    fun `stripLayout projects mid-hop train and selected progress`() {
        val spine = listOf("EUS", "WFJ", "MKC", "BHM")
        val service = NetworkTrain(
            serviceGuid = "1M45",
            originCrs = "EUS",
            destCrs = "BHM",
            problem = false,
            stops = listOf(
                NetworkStop(crs = "EUS", dep = "1000"),
                NetworkStop(crs = "MKC", arr = "1200", dep = "1205"),
                NetworkStop(crs = "BHM", arr = "1300"),
            ),
        )
        val layout = stripLayout(spine, listOf(service), "1100", "1M45")
        assertEquals(4, layout.stations.size)
        assertEquals(3, layout.segments.size)
        assertEquals(1, layout.markers.size)
        assertNotNull(layout.selectedProgress)
        assertTrue(kotlin.math.abs((layout.selectedProgress ?: 0.0) - 1.0 / 3.0) < 1e-9)
        assertTrue(layout.segments.all { it.severity == SegmentSeverity.OnTime })
    }

    @Test
    fun `stripLayout stacks markers per location not globally`() {
        val spine = listOf("APS", "KGL", "WFJ")
        val nearWfj = NetworkTrain(
            serviceGuid = "near-wfj",
            originCrs = "APS",
            destCrs = "WFJ",
            problem = false,
            stops = listOf(
                NetworkStop(crs = "APS", dep = "0900"),
                NetworkStop(crs = "KGL", arr = "0940", dep = "0945"),
                NetworkStop(crs = "WFJ", arr = "1100"),
            ),
        )
        val apsToKgl = NetworkTrain(
            serviceGuid = "aps-kgl",
            originCrs = "APS",
            destCrs = "WFJ",
            problem = false,
            stops = listOf(
                NetworkStop(crs = "APS", dep = "1000"),
                NetworkStop(crs = "KGL", arr = "1100", dep = "1105"),
                NetworkStop(crs = "WFJ", arr = "1200"),
            ),
        )
        val layout = stripLayout(spine, listOf(nearWfj, apsToKgl), "1015", null)
        assertEquals(2, layout.markers.size)
        val baseOffset = 28.0
        for (marker in layout.markers) {
            assertEquals(baseOffset, kotlin.math.abs(marker.y - 80.0), 0.01)
            assertEquals(true, marker.above)
        }
        assertTrue(layout.markers[0].progress != layout.markers[1].progress)
    }

    @Test
    fun `stripLayout stacks trains that share the same place`() {
        val spine = listOf("APS", "KGL", "WFJ")
        val first = NetworkTrain(
            serviceGuid = "a",
            originCrs = "APS",
            destCrs = "WFJ",
            problem = false,
            stops = listOf(
                NetworkStop(crs = "APS", dep = "1000"),
                NetworkStop(crs = "KGL", arr = "1100", dep = "1105"),
                NetworkStop(crs = "WFJ", arr = "1200"),
            ),
        )
        val second = NetworkTrain(
            serviceGuid = "b",
            originCrs = "APS",
            destCrs = "WFJ",
            problem = false,
            stops = listOf(
                NetworkStop(crs = "APS", dep = "1005"),
                NetworkStop(crs = "KGL", arr = "1105", dep = "1110"),
                NetworkStop(crs = "WFJ", arr = "1205"),
            ),
        )
        val layout = stripLayout(spine, listOf(first, second), "1030", null)
        assertEquals(2, layout.markers.size)
        val offsets = layout.markers
            .map { kotlin.math.abs(it.y - 80.0) }
            .sorted()
        assertEquals(listOf(28.0, 42.0), offsets)
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun train(
        guid: String,
        crsList: List<String>,
        dep: String = "1200",
        arr: String = "1300",
    ): NetworkTrain {
        val stops = crsList.mapIndexed { i, crs ->
            when (i) {
                0 -> NetworkStop(crs = crs, dep = dep)
                crsList.size - 1 -> NetworkStop(crs = crs, arr = arr)
                else -> {
                    val minutes = 1200 + (i * 30)
                    val h = minutes / 60
                    val m = minutes % 60
                    val time = "%02d%02d".format(h % 24, m)
                    NetworkStop(crs = crs, arr = time, dep = time)
                }
            }
        }
        return NetworkTrain(
            serviceGuid = guid,
            problem = false,
            statusLabel = StatusLabel.OnTime,
            stops = stops,
        )
    }

    private fun simpleDiagram(crsList: List<String>): NetworkDiagram {
        val stations = crsList.mapIndexed { i, crs ->
            StationLayout(crs = crs, x = i * 100.0, y = 50.0, rank = i, lane = 0)
        }
        val corridors = if (crsList.size >= 2) {
            listOf(
                CorridorLayout(
                    from = crsList.first(),
                    to = crsList.last(),
                    via = crsList.drop(1).dropLast(1),
                    color = "#000",
                )
            )
        } else {
            emptyList()
        }
        return NetworkDiagram(
            loadDay = "251123",
            hdSequence = "0",
            stations = stations,
            corridors = corridors,
            lines = listOf(SchematicLine(id = "main", stations = crsList)),
            width = crsList.size * 100.0,
            height = 100.0,
        )
    }

    private data class TestCrsHolder(override val crs: String?) : CrsHolder
}
