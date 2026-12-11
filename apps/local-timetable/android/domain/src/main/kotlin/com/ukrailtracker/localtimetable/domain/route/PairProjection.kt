package com.ukrailtracker.localtimetable.domain.route

import com.ukrailtracker.localtimetable.domain.model.CancelledTrain
import com.ukrailtracker.localtimetable.domain.model.NetworkTrain
import com.ukrailtracker.localtimetable.domain.model.PairTrain
import com.ukrailtracker.localtimetable.domain.model.StatusLabel

/**
 * Station-pair matching and projection ported from FE `controller.ts`.
 */

/**
 * Check whether a train's calling points traverse from earlier to later.
 * Returns true if the train calls at earlierCrs BEFORE laterCrs.
 */
fun pairMatchesCallingPoints(
    points: List<CrsHolder>,
    earlierCrs: String,
    laterCrs: String,
): Boolean {
    var earlierIndex = -1
    for ((i, point) in points.withIndex()) {
        if (point.crs == earlierCrs) {
            earlierIndex = i
            break
        }
    }
    if (earlierIndex == -1) return false
    for (j in (earlierIndex + 1) until points.size) {
        if (points[j].crs == laterCrs) return true
    }
    return false
}

/** Interface for anything that has a nullable CRS code. */
interface CrsHolder {
    val crs: String?
}

/** Adapter to allow NetworkStop to be used with pairMatchesCallingPoints. */
private data class StopCrsHolder(override val crs: String?) : CrsHolder

/**
 * Derive station-pair trains from live network trains and cancellations.
 * Port of FE `derivePairHeld`.
 *
 * @param trains Live trains on the network
 * @param cancellations Cancelled trains retained for pair panel
 * @param earlierCrs Earlier station CRS code
 * @param laterCrs Later station CRS code
 * @param calendarDate Calendar date from network answer
 * @param nowHhmm Current time as HHMM for live field computation
 */
fun derivePairFromNetwork(
    trains: List<NetworkTrain>,
    cancellations: List<CancelledTrain>,
    earlierCrs: String,
    laterCrs: String,
    calendarDate: String,
    nowHhmm: String,
): StationPairResult? {
    if (earlierCrs.length != 3 || laterCrs.length != 3) return null

    val pairTrains = mutableListOf<PairTrain>()

    // Live trains that traverse from earlier to later.
    for (train in trains) {
        val holders = train.stops.map { StopCrsHolder(it.crs) }
        if (!pairMatchesCallingPoints(holders, earlierCrs, laterCrs)) continue

        // Compute reached/next CRS (matches FE withLiveFields).
        val (reachedCrs, nextCrs) = reachedAndNextCrs(train.stops, nowHhmm)

        // Derive status string: use statusLabel wire form, fall back to problem flag.
        val statusStr = if (train.problem && train.statusLabel == StatusLabel.OnTime) {
            "delayed"
        } else {
            train.statusLabel.wire
        }

        pairTrains.add(
            PairTrain(
                serviceGuid = train.serviceGuid,
                trainUid = null,
                cancellationLabel = null,
                status = statusStr,
                reachedCrs = reachedCrs,
                nextCrs = nextCrs,
                issue = train.problem,
            )
        )
    }

    // Cancelled trains matching the pair.
    for (cancelled in cancellations) {
        val stops = cancelled.stops
        if (stops.isNotEmpty()) {
            val holders = stops.map { StopCrsHolder(it.crs) }
            if (!pairMatchesCallingPoints(holders, earlierCrs, laterCrs)) continue
        }
        pairTrains.add(
            PairTrain(
                serviceGuid = null,
                trainUid = cancelled.trainUid,
                cancellationLabel = "cancelled",
                status = "cancelled",
                reachedCrs = null,
                nextCrs = null,
                issue = true,
            )
        )
    }

    return StationPairResult(
        calendarDate = calendarDate,
        earlierCrs = earlierCrs,
        laterCrs = laterCrs,
        trains = pairTrains,
    )
}

data class StationPairResult(
    val calendarDate: String,
    val earlierCrs: String,
    val laterCrs: String,
    val trains: List<PairTrain>,
)

// ---------------------------------------------------------------------------
// reachedAndNextCrs from stop times (ported from FE stopTime.ts)
// ---------------------------------------------------------------------------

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

private fun pickStopTimeHhmm(
    arr: String?,
    dep: String?,
): String? = dep ?: arr

private fun originStopHhmm(
    stops: List<com.ukrailtracker.localtimetable.domain.model.NetworkStop>,
): String? {
    val first = stops.firstOrNull() ?: return null
    return pickStopTimeHhmm(first.arr, first.dep)
}

private fun reachedStopIndex(
    stops: List<com.ukrailtracker.localtimetable.domain.model.NetworkStop>,
    nowHhmm: String,
): Int {
    val origin = originStopHhmm(stops) ?: return -1
    val nowMin = nowComparableMinutes(origin, nowHhmm)
    var reachedIndex = -1
    for ((i, stop) in stops.withIndex()) {
        val time = pickStopTimeHhmm(stop.arr, stop.dep) ?: continue
        if (comparableMinutes(time, origin) <= nowMin) {
            reachedIndex = i
        }
    }
    return reachedIndex
}

fun reachedAndNextCrs(
    stops: List<com.ukrailtracker.localtimetable.domain.model.NetworkStop>,
    nowHhmm: String,
): Pair<String?, String?> {
    if (stops.isEmpty()) return Pair(null, null)
    val reachedIndex = reachedStopIndex(stops, nowHhmm)
    if (reachedIndex == -1) {
        return Pair(null, stops.firstOrNull()?.crs)
    }
    val reachedCrs = stops.getOrNull(reachedIndex)?.crs
    val nextCrs = stops.getOrNull(reachedIndex + 1)?.crs
    return Pair(reachedCrs, nextCrs)
}
