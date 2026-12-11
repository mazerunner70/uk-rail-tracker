package com.ukrailtracker.localtimetable.domain.route

import com.ukrailtracker.localtimetable.domain.model.NetworkDiagram
import com.ukrailtracker.localtimetable.domain.model.NetworkTrain
import com.ukrailtracker.localtimetable.domain.model.ServiceDetail
import com.ukrailtracker.localtimetable.domain.spine.SideBranch
import com.ukrailtracker.localtimetable.domain.spine.mergedStationWindow

/**
 * Route window resolution ported from FE `controller.ts`.
 * Resolves a RouteTrack to a window of stations around the focus.
 */

sealed class RouteTrack {
    data class Train(
        val serviceGuid: String,
        val lastWindowKey: String?,
    ) : RouteTrack()

    data class Station(
        val crs: String,
        val lastWindowKey: String?,
    ) : RouteTrack()
}

data class ResolvedRouteWindow(
    val window: List<String>,
    val windowKey: String,
    val selectedServiceGuid: String?,
    val sideBranches: List<SideBranch>,
)

/**
 * Resolve a route window for the given track (train or station).
 *
 * @param track The route track (train or station focus)
 * @param diagram The network diagram for adjacency / corridor lookups
 * @param trains Current live trains on the network
 * @param detail Optional service detail for the tracked train
 * @param nowHhmm Current time as HHMM
 */
fun resolveRouteWindow(
    track: RouteTrack,
    diagram: NetworkDiagram,
    trains: List<NetworkTrain>,
    detail: ServiceDetail?,
    nowHhmm: String,
): ResolvedRouteWindow? {
    return when (track) {
        is RouteTrack.Station -> resolveStationWindow(track, diagram, trains)
        is RouteTrack.Train -> resolveTrainWindow(track, diagram, trains, detail, nowHhmm)
    }
}

private fun resolveStationWindow(
    track: RouteTrack.Station,
    diagram: NetworkDiagram,
    trains: List<NetworkTrain>,
): ResolvedRouteWindow {
    // Try merged station window from live journeys first (KDD-003).
    val merged = mergedStationWindow(trains, track.crs)
    if (merged != null && merged.window.isNotEmpty()) {
        return ResolvedRouteWindow(
            window = merged.window,
            windowKey = "at:${track.crs}",
            selectedServiceGuid = null,
            sideBranches = merged.sideBranches,
        )
    }
    // Fall back to static corridor geometry.
    val window = windowAroundStation(diagram, track.crs)
    return ResolvedRouteWindow(
        window = window,
        windowKey = "at:${track.crs}",
        selectedServiceGuid = null,
        sideBranches = emptyList(),
    )
}

private fun resolveTrainWindow(
    track: RouteTrack.Train,
    diagram: NetworkDiagram,
    trains: List<NetworkTrain>,
    detail: ServiceDetail?,
    nowHhmm: String,
): ResolvedRouteWindow? {
    val train = trains.find { it.serviceGuid == track.serviceGuid } ?: return null
    val ends = trainEnds(train) ?: return null

    // Build spine from origin to dest via diagram adjacency.
    val spine = spinePath(diagram, ends.originCrs, ends.destCrs)

    // Get placement stops (prefer forecast times from detail if available).
    val placementStops = if (detail != null && detail.serviceGuid == train.serviceGuid) {
        placementStopsFromDetail(detail)
    } else {
        train.stops
    }

    val place = placeTrain(placementStops, nowHhmm)
    if (place == null) {
        // Not yet started — window around origin.
        val window = windowAroundStation(diagram, ends.originCrs)
        return ResolvedRouteWindow(
            window = window,
            windowKey = "at:${ends.originCrs}",
            selectedServiceGuid = track.serviceGuid,
            sideBranches = emptyList(),
        )
    }

    // Prefer the train OD spine; if place is off that path, fall back to corridor through place.
    var path = spine
    if (!placeOnPath(spine, place)) {
        val anchor = when (place) {
            is TrainPlace.AtStation -> place.crs
            is TrainPlace.Between -> place.fromCrs
        }
        path = corridorThroughStation(diagram, anchor)
        if (path.size < 2) path = spine
    }

    val window = windowAroundPlace(path, place)
    return ResolvedRouteWindow(
        window = if (window.isNotEmpty()) window else path,
        windowKey = windowKeyForPlace(place),
        selectedServiceGuid = track.serviceGuid,
        sideBranches = emptyList(),
    )
}

private fun placeOnPath(spine: List<String>, place: TrainPlace): Boolean {
    return when (place) {
        is TrainPlace.AtStation -> spine.contains(place.crs)
        is TrainPlace.Between -> spine.contains(place.fromCrs) && spine.contains(place.toCrs)
    }
}

/**
 * Convert ServiceDetail stops to NetworkStop-like list with forecast-preferring times.
 * This matches FE placementStopsFromRows.
 */
private fun placementStopsFromDetail(detail: ServiceDetail): List<com.ukrailtracker.localtimetable.domain.model.NetworkStop> {
    return detail.stops.mapNotNull { stop ->
        val crs = stop.crs ?: return@mapNotNull null
        com.ukrailtracker.localtimetable.domain.model.NetworkStop(
            crs = crs,
            arr = stop.forecastArr ?: stop.publicArr,
            dep = stop.forecastDep ?: stop.publicDep,
        )
    }
}
