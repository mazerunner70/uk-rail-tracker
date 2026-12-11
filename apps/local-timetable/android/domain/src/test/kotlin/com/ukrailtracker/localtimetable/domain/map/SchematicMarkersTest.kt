package com.ukrailtracker.localtimetable.domain.map

import com.ukrailtracker.localtimetable.domain.model.CorridorLayout
import com.ukrailtracker.localtimetable.domain.model.CorridorPoint
import com.ukrailtracker.localtimetable.domain.model.NetworkDiagram
import com.ukrailtracker.localtimetable.domain.model.NetworkStop
import com.ukrailtracker.localtimetable.domain.model.NetworkTrain
import com.ukrailtracker.localtimetable.domain.model.StationLayout
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SchematicMarkersTest {

    private fun station(crs: String, x: Double, y: Double, rank: Int): StationLayout =
        StationLayout(crs = crs, x = x, y = y, rank = rank, lane = 0)

    private fun diagram(): NetworkDiagram {
        val stations = listOf(
            station("EUS", 0.0, 0.0, 0),
            station("MKC", 100.0, 0.0, 1),
            station("BHM", 200.0, 0.0, 2),
        )
        return NetworkDiagram(
            loadDay = "261128",
            hdSequence = "1",
            stations = stations,
            corridors = listOf(
                CorridorLayout(
                    from = "EUS",
                    to = "BHM",
                    via = listOf("MKC"),
                    points = listOf(
                        CorridorPoint(0.0, 0.0),
                        CorridorPoint(100.0, 0.0),
                        CorridorPoint(200.0, 0.0),
                    ),
                    color = "#7dffa8",
                ),
            ),
            width = 220.0,
            height = 40.0,
        )
    }

    private fun trainAtMkc(
        guid: String,
        problem: Boolean,
    ): NetworkTrain = NetworkTrain(
        serviceGuid = guid,
        originCrs = "EUS",
        destCrs = "BHM",
        problem = problem,
        statusLabel = if (problem) StatusLabel.Delayed else StatusLabel.OnTime,
        stops = listOf(
            NetworkStop(crs = "EUS", dep = "1200"),
            NetworkStop(crs = "MKC", arr = "1230", dep = "1231"),
            NetworkStop(crs = "BHM", arr = "1300"),
        ),
    )

    @Test
    fun `schematicTrainMarkers collapses multiple trains at same station to one`() {
        val markers = schematicTrainMarkers(
            diagram = diagram(),
            trains = listOf(
                trainAtMkc("aaa-ok", problem = false),
                trainAtMkc("zzz-problem", problem = true),
                trainAtMkc("mmm-ok", problem = false),
            ),
            nowHhmm = "1230",
        )
        assertEquals(1, markers.size)
        assertEquals(0, markers.single().stack)
        assertEquals("zzz-problem", markers.single().serviceGuid)
        assertTrue(markers.single().problem)
    }

    @Test
    fun `schematicTrainMarkers picks lexicographic guid when no problem`() {
        val markers = schematicTrainMarkers(
            diagram = diagram(),
            trains = listOf(
                trainAtMkc("bbb", problem = false),
                trainAtMkc("aaa", problem = false),
            ),
            nowHhmm = "1230",
        )
        assertEquals(1, markers.size)
        assertEquals("aaa", markers.single().serviceGuid)
        assertEquals(0, markers.single().stack)
    }
}
