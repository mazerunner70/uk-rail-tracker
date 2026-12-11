package com.ukrailtracker.localtimetable.domain.map

import com.ukrailtracker.localtimetable.domain.model.CorridorLayout
import com.ukrailtracker.localtimetable.domain.model.CorridorPoint
import com.ukrailtracker.localtimetable.domain.model.NetworkStop
import com.ukrailtracker.localtimetable.domain.model.NetworkTrain
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CorridorHeatTest {

    private fun corridor(
        from: String,
        to: String,
        via: List<String> = emptyList(),
        color: String = "#7dffa8",
    ): CorridorLayout = CorridorLayout(
        from = from,
        to = to,
        via = via,
        points = listOf(CorridorPoint(0.0, 0.0), CorridorPoint(10.0, 0.0)),
        color = color,
    )

    private fun service(
        guid: String,
        crsList: List<String>,
        problem: Boolean = false,
        statusLabel: StatusLabel = StatusLabel.OnTime,
    ): NetworkTrain = NetworkTrain(
        serviceGuid = guid,
        problem = problem,
        statusLabel = statusLabel,
        stops = crsList.map { NetworkStop(crs = it) },
    )

    @Test
    fun `journeyTouchesCorridor matches adjacent station pair`() {
        val mid = corridor("EUS", "CRE", listOf("MKC", "RUG"))
        assertTrue(
            journeyTouchesCorridor(
                listOf(
                    NetworkStop(crs = "EUS", dep = "1200"),
                    NetworkStop(crs = "MKC", arr = "1230", dep = "1232"),
                    NetworkStop(crs = "RUG", arr = "1300"),
                ),
                mid,
            ),
        )
    }

    @Test
    fun `journeyTouchesCorridor matches reverse direction`() {
        val mid = corridor("EUS", "CRE", listOf("MKC", "RUG"))
        assertTrue(
            journeyTouchesCorridor(
                listOf(
                    NetworkStop(crs = "CRE", dep = "1200"),
                    NetworkStop(crs = "RUG", arr = "1230"),
                ),
                mid,
            ),
        )
    }

    @Test
    fun `journeyTouchesCorridor rejects unrelated journey`() {
        val mid = corridor("EUS", "CRE", listOf("MKC", "RUG"))
        assertFalse(
            journeyTouchesCorridor(
                listOf(
                    NetworkStop(crs = "BHM", dep = "1200"),
                    NetworkStop(crs = "STA", arr = "1300"),
                ),
                mid,
            ),
        )
    }

    @Test
    fun `heatScore null and heatColor none when empty`() {
        assertNull(heatScore(CorridorTraffic()))
        assertEquals(HEAT_NONE, heatColor(null))
    }

    @Test
    fun `heatScore all on-time is green`() {
        assertEquals(0.0, heatScore(CorridorTraffic(onTime = 3))!!, 0.0)
        assertEquals(HEAT_OK, heatColor(0.0))
    }

    @Test
    fun `heatScore weights cancelled triple delayed`() {
        val oneCancelled = heatScore(CorridorTraffic(onTime = 2, cancelled = 1))
        val oneDelayed = heatScore(CorridorTraffic(onTime = 2, delayed = 1))
        assertEquals(1.0, oneCancelled!!, 0.0)
        assertTrue(oneDelayed != null && oneDelayed < 1.0)
        assertTrue(oneDelayed!! < oneCancelled)
    }

    @Test
    fun `heatColor mid and bad ends`() {
        assertEquals(HEAT_MID, heatColor(0.5))
        assertEquals(HEAT_BAD, heatColor(1.0))
    }

    @Test
    fun `corridorTraffic attributes services across corridors`() {
        val corridors = listOf(
            corridor("EUS", "MKC"),
            corridor("MKC", "CRE", listOf("RUG")),
            corridor("BHM", "NUN"),
        )
        val services = listOf(
            service("ok", listOf("EUS", "MKC", "RUG", "CRE")),
            service("late", listOf("MKC", "RUG", "CRE"), problem = true, statusLabel = StatusLabel.Delayed),
            service("cx", listOf("EUS", "MKC"), problem = true, statusLabel = StatusLabel.Cancelled),
        )
        val traffic = corridorTraffic(services, corridors)
        assertEquals(CorridorTraffic(onTime = 1, delayed = 0, cancelled = 1), traffic[0])
        assertEquals(CorridorTraffic(onTime = 1, delayed = 1, cancelled = 0), traffic[1])
        assertEquals(CorridorTraffic(), traffic[2])

        val painted = paintCorridors(corridors, services)
        assertEquals(HEAT_NONE, painted[2].color)
        assertNotEquals(HEAT_NONE, painted[0].color)
        assertNotEquals(HEAT_OK, painted[0].color)
        assertEquals(heatColor(heatScore(traffic[1])), painted[1].color)
    }
}
