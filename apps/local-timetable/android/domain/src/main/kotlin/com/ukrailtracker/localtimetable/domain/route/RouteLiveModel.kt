package com.ukrailtracker.localtimetable.domain.route

import com.ukrailtracker.localtimetable.domain.model.NetworkTrain
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import com.ukrailtracker.localtimetable.domain.spine.SideBranch

/**
 * Route live model helpers ported from FE `routeLiveModel.ts`.
 * Builds a snapshot of trains visible on the route strip.
 */

/**
 * A train row for the route strip with normalized fields.
 */
data class RouteLiveTrain(
    val serviceGuid: String,
    val originCrs: String?,
    val destCrs: String?,
    val problem: Boolean,
    val statusLabel: StatusLabel,
    val delayMinutes: Int?,
    val place: TrainPlace?,
    val reachedCrs: String?,
    val nextCrs: String?,
    val journeyProgress: Double?,
    val windowProgress: Double?,
)

/**
 * Snapshot of the route strip state for the UI.
 */
data class RouteLiveSnapshot(
    val window: List<String>,
    val windowKey: String,
    val sideBranches: List<SideBranch>,
    val trainsOnStrip: List<RouteLiveTrain>,
    val aggregates: List<StationAggregate>,
)

/**
 * Trains whose live place falls on the window spine or any side branch.
 * Port of FE `trainsOnWindowOrBranches`.
 */
fun trainsOnWindowOrBranches(
    trains: List<NetworkTrain>,
    window: List<String>,
    sideBranches: List<SideBranch>,
    nowHhmm: String,
): List<NetworkTrain> {
    val onSpine = trainsOnSpine(trains, window, nowHhmm)
    if (sideBranches.isEmpty()) return onSpine

    val seen = onSpine.map { it.serviceGuid }.toMutableSet()
    val out = onSpine.toMutableList()

    for (branch in sideBranches) {
        val branchSpine = listOf(branch.junctionCrs) + branch.stations
        for (train in trainsOnSpine(trains, branchSpine, nowHhmm)) {
            if (seen.contains(train.serviceGuid)) continue
            seen.add(train.serviceGuid)
            out.add(train)
        }
    }
    return out
}

/**
 * Normalize a network train into a route live train row.
 * Port of FE `normalizeRouteTrain`.
 */
fun normalizeRouteTrain(
    train: NetworkTrain,
    nowHhmm: String,
    window: List<String>,
): RouteLiveTrain {
    val place = placeTrain(train.stops, nowHhmm)
    val (reachedCrs, nextCrs) = reachedAndNextCrs(train.stops, nowHhmm)

    return RouteLiveTrain(
        serviceGuid = train.serviceGuid,
        originCrs = train.originCrs,
        destCrs = train.destCrs,
        problem = train.problem,
        statusLabel = train.statusLabel,
        delayMinutes = train.delayMinutes,
        place = place,
        reachedCrs = reachedCrs,
        nextCrs = nextCrs,
        journeyProgress = journeyProgress(train, nowHhmm),
        windowProgress = place?.let { placeOnSpine(it, window)?.progress },
    )
}

/**
 * Build a route live snapshot from a resolved window and visible trains.
 * Simplified from FE `buildRouteLiveModel`.
 */
fun buildRouteLiveSnapshot(
    resolved: ResolvedRouteWindow,
    trains: List<NetworkTrain>,
    nowHhmm: String,
): RouteLiveSnapshot? {
    if (resolved.window.isEmpty()) return null

    val sideBranches = resolved.sideBranches
    val onWindow = trainsOnWindowOrBranches(trains, resolved.window, sideBranches, nowHhmm)

    val normalized = onWindow.map { train ->
        normalizeRouteTrain(train, nowHhmm, resolved.window)
    }

    // Build aggregates for window + side branch CRS.
    val aggregateCrs = mutableListOf<String>()
    val seenCrs = mutableSetOf<String>()
    for (crs in resolved.window + sideBranches.flatMap { it.stations }) {
        if (seenCrs.contains(crs)) continue
        seenCrs.add(crs)
        aggregateCrs.add(crs)
    }

    // Convert normalized trains back to NetworkTrain for stationAggregates.
    val networkTrains = onWindow
    val aggregates = stationAggregates(aggregateCrs, networkTrains, nowHhmm)

    return RouteLiveSnapshot(
        window = resolved.window,
        windowKey = resolved.windowKey,
        sideBranches = sideBranches,
        trainsOnStrip = normalized,
        aggregates = aggregates,
    )
}
