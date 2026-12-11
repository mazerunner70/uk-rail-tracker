package com.ukrailtracker.localtimetable.domain.map

import com.ukrailtracker.localtimetable.domain.model.CorridorLayout
import com.ukrailtracker.localtimetable.domain.model.CorridorPoint
import com.ukrailtracker.localtimetable.domain.model.NetworkDiagram
import com.ukrailtracker.localtimetable.domain.model.NetworkTrain
import com.ukrailtracker.localtimetable.domain.model.StationLayout
import com.ukrailtracker.localtimetable.domain.route.TrainPlace
import com.ukrailtracker.localtimetable.domain.route.placeTrain
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class SchematicTrainMarker(
    val serviceGuid: String,
    val x: Double,
    val y: Double,
    val angle: Double,
    val problem: Boolean,
    val stack: Int,
)

private data class Spot(val x: Double, val y: Double, val angle: Double)

/**
 * Live train markers on the schematic — simplified FE `markersOn` / `placeMarkers`
 * (station coords + corridor polyline hop). One marker per place group: prefer a
 * problem train, else lexicographic serviceGuid.
 */
fun schematicTrainMarkers(
    diagram: NetworkDiagram,
    trains: List<NetworkTrain>,
    nowHhmm: String,
): List<SchematicTrainMarker> {
    val byCrs = diagram.stations.associateBy { it.crs }
    val drafts = mutableListOf<Draft>()
    for (train in trains) {
        val place = placeTrain(train.stops, nowHhmm) ?: continue
        val spot = spotForPlace(place, byCrs, diagram.corridors) ?: continue
        drafts.add(
            Draft(
                serviceGuid = train.serviceGuid,
                x = spot.x,
                y = spot.y,
                angle = spot.angle,
                problem = train.problem,
                group = groupKey(place),
            ),
        )
    }
    val collapsed = drafts
        .groupBy { it.group }
        .values
        .map { list ->
            list.minWith(compareByDescending<Draft> { it.problem }.thenBy { it.serviceGuid })
                .also { it.stack = 0 }
        }
    return collapsed.map {
        SchematicTrainMarker(
            serviceGuid = it.serviceGuid,
            x = it.x,
            y = it.y,
            angle = it.angle,
            problem = it.problem,
            stack = it.stack,
        )
    }
}

private data class Draft(
    val serviceGuid: String,
    var x: Double,
    var y: Double,
    val angle: Double,
    val problem: Boolean,
    val group: String,
    var stack: Int = 0,
)

private fun groupKey(place: TrainPlace): String = when (place) {
    is TrainPlace.AtStation -> "at:${place.crs}"
    is TrainPlace.Between -> {
        if (place.fromCrs < place.toCrs) "${place.fromCrs}|${place.toCrs}"
        else "${place.toCrs}|${place.fromCrs}"
    }
}

private fun sequenceOf(corridor: CorridorLayout, reverse: Boolean): List<String> {
    val seq = listOf(corridor.from) + corridor.via + corridor.to
    return if (reverse) seq.asReversed() else seq
}

private fun hopT(
    seq: List<String>,
    fromCrs: String,
    toCrs: String,
    fraction: Double,
): Double? {
    for (i in 0 until seq.size - 1) {
        if (seq[i] != fromCrs || seq[i + 1] != toCrs) continue
        val hops = seq.size - 1
        if (hops <= 0) return 0.0
        return (i + fraction.coerceIn(0.0, 1.0)) / hops
    }
    return null
}

private fun pointOnPolyline(points: List<CorridorPoint>, t: Double): Spot? {
    if (points.size < 2) return null
    val lengths = DoubleArray(points.size)
    for (i in 1 until points.size) {
        val dx = points[i].x - points[i - 1].x
        val dy = points[i].y - points[i - 1].y
        lengths[i] = lengths[i - 1] + sqrt(dx * dx + dy * dy)
    }
    val total = lengths.last()
    if (total <= 0.0) {
        val p = points.first()
        return Spot(p.x, p.y, 0.0)
    }
    val target = t.coerceIn(0.0, 1.0) * total
    for (i in 1 until points.size) {
        val start = lengths[i - 1]
        val end = lengths[i]
        if (target > end && i < points.size - 1) continue
        val span = end - start
        val local = if (span == 0.0) 0.0 else (target - start) / span
        val from = points[i - 1]
        val next = points[i]
        return Spot(
            x = from.x + (next.x - from.x) * local,
            y = from.y + (next.y - from.y) * local,
            angle = atan2(next.y - from.y, next.x - from.x),
        )
    }
    return null
}

private fun spotOnHop(
    corridors: List<CorridorLayout>,
    fromCrs: String,
    toCrs: String,
    fraction: Double,
): Spot? {
    for (corridor in corridors) {
        if (corridor.points.size >= 2) {
            val forward = hopT(sequenceOf(corridor, false), fromCrs, toCrs, fraction)
            if (forward != null) return pointOnPolyline(corridor.points, forward)
            val backward = hopT(sequenceOf(corridor, true), fromCrs, toCrs, fraction)
            if (backward != null) {
                return pointOnPolyline(corridor.points.asReversed(), backward)
            }
        }
    }
    return null
}

private fun stationSpot(stations: Map<String, StationLayout>, crs: String): Spot? {
    val station = stations[crs] ?: return null
    return Spot(station.x, station.y, 0.0)
}

private fun pointingAngle(
    fromCrs: String,
    toCrs: String,
    stations: Map<String, StationLayout>,
    corridors: List<CorridorLayout>,
): Double {
    val from = stations[fromCrs]
    val to = stations[toCrs]
    if (from != null && to != null) return atan2(to.y - from.y, to.x - from.x)
    return spotOnHop(corridors, fromCrs, toCrs, 0.0)?.angle ?: 0.0
}

private fun spotForPlace(
    place: TrainPlace,
    stations: Map<String, StationLayout>,
    corridors: List<CorridorLayout>,
): Spot? {
    when (place) {
        is TrainPlace.Between -> {
            spotOnHop(corridors, place.fromCrs, place.toCrs, place.fraction)?.let { return it }
            // Fallback: linear interpolate station layout coords.
            val from = stations[place.fromCrs] ?: return null
            val to = stations[place.toCrs] ?: return null
            val f = place.fraction.coerceIn(0.0, 1.0)
            return Spot(
                x = from.x + (to.x - from.x) * f,
                y = from.y + (to.y - from.y) * f,
                angle = atan2(to.y - from.y, to.x - from.x),
            )
        }
        is TrainPlace.AtStation -> {
            val dot = stationSpot(stations, place.crs)
                ?: place.fromCrs?.let { spotOnHop(corridors, it, place.crs, 1.0) }
                ?: return null
            val angle = when {
                place.towardCrs != null ->
                    pointingAngle(place.crs, place.towardCrs, stations, corridors)
                place.fromCrs != null ->
                    pointingAngle(place.fromCrs, place.crs, stations, corridors)
                else -> 0.0
            }
            return Spot(dot.x, dot.y, angle)
        }
    }
}

/** Offset a stacked marker perpendicular to its heading. */
fun stackedOffset(marker: SchematicTrainMarker, gap: Double = 10.0): Pair<Double, Double> {
    if (marker.stack == 0) return marker.x to marker.y
    val nx = -sin(marker.angle)
    val ny = cos(marker.angle)
    val d = marker.stack * gap
    return (marker.x + nx * d) to (marker.y + ny * d)
}
