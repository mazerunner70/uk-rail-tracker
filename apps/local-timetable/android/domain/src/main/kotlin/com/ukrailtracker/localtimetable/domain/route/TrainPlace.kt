package com.ukrailtracker.localtimetable.domain.route

import com.ukrailtracker.localtimetable.domain.model.NetworkStop

/**
 * Where a train is right now: at a station or between two stations.
 * Port of FE `networkMap.ts` TrainPlace + placeTrain.
 */
sealed class TrainPlace {
    data class AtStation(
        val crs: String,
        val towardCrs: String?,
        val fromCrs: String?,
    ) : TrainPlace()

    data class Between(
        val fromCrs: String,
        val toCrs: String,
        val fraction: Double,
    ) : TrainPlace()
}

/** A public stop with CRS and times (non-public stops filtered out). */
private data class PublicStop(
    val crs: String,
    val arr: String?,
    val dep: String?,
)

private data class TimedEvent(
    val index: Int,
    val kind: EventKind,
    val at: Int,
)

private enum class EventKind { ARR, DEP }

private fun minutes(hhmm: String): Int {
    return hhmm.substring(0, 2).toInt() * 60 + hhmm.substring(2, 4).toInt()
}

private fun comparableMinutes(stopHhmm: String, originStopHhmm: String): Int {
    val extra = if (minutes(stopHhmm) < minutes(originStopHhmm)) 24 * 60 else 0
    return minutes(stopHhmm) + extra
}

private fun nowComparableMinutes(originStopHhmm: String, nowHhmm: String): Int {
    val nowMin = minutes(nowHhmm)
    val originMin = minutes(originStopHhmm)
    if (nowMin < originMin && nowMin < 6 * 60 && originMin >= 18 * 60) {
        return nowMin + 24 * 60
    }
    return nowMin
}

private fun publicStops(stops: List<NetworkStop>): List<PublicStop> {
    return stops.mapNotNull { stop ->
        val crs = stop.crs?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        PublicStop(crs = crs, arr = stop.arr, dep = stop.dep)
    }
}

private fun originHhmm(stops: List<PublicStop>): String? {
    val first = stops.firstOrNull() ?: return null
    return first.dep ?: first.arr
}

private fun eventsFor(stops: List<PublicStop>, origin: String): List<TimedEvent> {
    val events = mutableListOf<TimedEvent>()
    for ((index, stop) in stops.withIndex()) {
        val last = index == stops.size - 1
        if (stop.arr != null) {
            events.add(TimedEvent(index, EventKind.ARR, comparableMinutes(stop.arr, origin)))
        }
        val dep = stop.dep ?: if (last) null else stop.arr
        if (dep != null) {
            events.add(TimedEvent(index, EventKind.DEP, comparableMinutes(dep, origin)))
        }
    }
    return events
}

private fun latestEvent(events: List<TimedEvent>, now: Int): TimedEvent? {
    var latest: TimedEvent? = null
    for (event in events) {
        if (event.at <= now && (latest == null || event.at >= latest.at)) {
            latest = event
        }
    }
    return latest
}

private fun arrivalMinute(stop: PublicStop, origin: String): Int? {
    val hhmm = stop.arr ?: stop.dep ?: return null
    return comparableMinutes(hhmm, origin)
}

private fun atStation(stops: List<PublicStop>, index: Int): TrainPlace.AtStation {
    return TrainPlace.AtStation(
        crs = stops[index].crs,
        towardCrs = stops.getOrNull(index + 1)?.crs,
        fromCrs = stops.getOrNull(index - 1)?.crs,
    )
}

private fun latestDeparture(stops: List<PublicStop>, index: Int, origin: String): Int {
    val stop = stops[index]
    val dep = stop.dep ?: stop.arr ?: "0000"
    return comparableMinutes(dep, origin)
}

private fun between(stops: List<PublicStop>, index: Int, origin: String, now: Int): TrainPlace.Between {
    val next = stops[index + 1]
    val departAt = latestDeparture(stops, index, origin)
    val arriveAt = arrivalMinute(next, origin)
    val span = if (arriveAt == null) 0 else arriveAt - departAt
    val fraction = if (span <= 0) 1.0 else ((now - departAt).toDouble() / span).coerceIn(0.0, 1.0)
    return TrainPlace.Between(
        fromCrs = stops[index].crs,
        toCrs = next.crs,
        fraction = fraction,
    )
}

/**
 * Compute the live place for a train given its stops and the current time.
 * Returns null if no public stops or origin time can be determined.
 */
fun placeTrain(stops: List<NetworkStop>, nowHhmm: String): TrainPlace? {
    val pubs = publicStops(stops)
    val origin = originHhmm(pubs) ?: return null
    val events = eventsFor(pubs, origin)
    if (events.isEmpty()) return null
    val latest = latestEvent(events, nowComparableMinutes(origin, nowHhmm))
        ?: return atStation(pubs, 0)
    if (latest.kind == EventKind.DEP && pubs.getOrNull(latest.index + 1) != null) {
        return between(pubs, latest.index, origin, nowComparableMinutes(origin, nowHhmm))
    }
    return atStation(pubs, latest.index)
}
