package com.ukrailtracker.localtimetable.domain.map

import com.ukrailtracker.localtimetable.domain.model.CorridorLayout
import com.ukrailtracker.localtimetable.domain.model.NetworkStop
import com.ukrailtracker.localtimetable.domain.model.NetworkTrain
import com.ukrailtracker.localtimetable.domain.model.StatusLabel

/** Layout-corridor traffic counts (KDD-002: corridor = paint only). */
data class CorridorTraffic(
    var onTime: Int = 0,
    var delayed: Int = 0,
    var cancelled: Int = 0,
)

const val HEAT_NONE = "#4a8fd4"
const val HEAT_OK = "#3dd68c"
const val HEAT_MID = "#f0b45a"
const val HEAT_BAD = "#e23d3d"

private enum class ServiceKind { OnTime, Delayed, Cancelled }

private fun journeyStations(stops: List<NetworkStop>): List<String> =
    stops.mapNotNull { it.crs }

private fun corridorStations(corridor: CorridorLayout): List<String> =
    listOf(corridor.from) + corridor.via + corridor.to

private fun hopKey(a: String, b: String): String = "$a|$b"

/** Adjacent Station pairs on a corridor stroke, either direction. */
private fun corridorHopKeys(corridor: CorridorLayout): Set<String> {
    val seq = corridorStations(corridor)
    val keys = mutableSetOf<String>()
    for (i in 0 until seq.size - 1) {
        val a = seq[i]
        val b = seq[i + 1]
        keys.add(hopKey(a, b))
        keys.add(hopKey(b, a))
    }
    return keys
}

/**
 * True when the service Journey shares an adjacent Station pair with the corridor.
 * Corridor is layout paint only — not a topology Segment/Route.
 */
fun journeyTouchesCorridor(
    stops: List<NetworkStop>,
    corridor: CorridorLayout,
): Boolean {
    val journey = journeyStations(stops)
    if (journey.size < 2) return false
    val hops = corridorHopKeys(corridor)
    for (i in 0 until journey.size - 1) {
        if (hops.contains(hopKey(journey[i], journey[i + 1]))) return true
    }
    return false
}

private fun serviceKind(service: NetworkTrain): ServiceKind {
    if (service.statusLabel == StatusLabel.Cancelled) return ServiceKind.Cancelled
    if (
        service.problem ||
        service.statusLabel == StatusLabel.Delayed ||
        service.statusLabel == StatusLabel.Deactivated
    ) {
        return ServiceKind.Delayed
    }
    return ServiceKind.OnTime
}

fun corridorTraffic(
    services: List<NetworkTrain>,
    corridors: List<CorridorLayout>,
): List<CorridorTraffic> {
    val counts = corridors.map { CorridorTraffic() }
    for (service in services) {
        val kind = serviceKind(service)
        for (i in corridors.indices) {
            if (!journeyTouchesCorridor(service.stops, corridors[i])) continue
            when (kind) {
                ServiceKind.OnTime -> counts[i].onTime += 1
                ServiceKind.Delayed -> counts[i].delayed += 1
                ServiceKind.Cancelled -> counts[i].cancelled += 1
            }
        }
    }
    return counts
}

/** Weighted disruption score; null when no services touch the corridor. */
fun heatScore(counts: CorridorTraffic): Double? {
    val total = counts.onTime + counts.delayed + counts.cancelled
    if (total == 0) return null
    val weighted = counts.delayed + 3 * counts.cancelled
    return minOf(1.0, weighted.toDouble() / total)
}

private fun parseHex(hex: String): Triple<Int, Int, Int> {
    val raw = hex.removePrefix("#")
    return Triple(
        raw.substring(0, 2).toInt(16),
        raw.substring(2, 4).toInt(16),
        raw.substring(4, 6).toInt(16),
    )
}

private fun mixChannel(a: Int, b: Int, t: Double): Int =
    kotlin.math.round(a + (b - a) * t).toInt()

private fun mixHex(from: String, to: String, t: Double): String {
    val (fr, fg, fb) = parseHex(from)
    val (tr, tg, tb) = parseHex(to)
    val clamped = t.coerceIn(0.0, 1.0)
    val r = mixChannel(fr, tr, clamped).toString(16).padStart(2, '0')
    val g = mixChannel(fg, tg, clamped).toString(16).padStart(2, '0')
    val b = mixChannel(fb, tb, clamped).toString(16).padStart(2, '0')
    return "#$r$g$b"
}

/** null → no-traffic blue; 0..1 → green → amber → red. */
fun heatColor(score: Double?): String {
    if (score == null) return HEAT_NONE
    if (score <= 0.5) return mixHex(HEAT_OK, HEAT_MID, score * 2)
    return mixHex(HEAT_MID, HEAT_BAD, (score - 0.5) * 2)
}

fun paintCorridors(
    corridors: List<CorridorLayout>,
    services: List<NetworkTrain>,
): List<CorridorLayout> {
    val traffic = corridorTraffic(services, corridors)
    return corridors.mapIndexed { index, corridor ->
        corridor.copy(color = heatColor(heatScore(traffic[index])))
    }
}
