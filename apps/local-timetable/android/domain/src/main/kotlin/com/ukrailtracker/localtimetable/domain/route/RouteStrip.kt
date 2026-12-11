package com.ukrailtracker.localtimetable.domain.route

import com.ukrailtracker.localtimetable.domain.model.NetworkDiagram
import com.ukrailtracker.localtimetable.domain.model.NetworkTrain
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import com.ukrailtracker.localtimetable.domain.spine.SideBranch
import com.ukrailtracker.localtimetable.domain.spine.WINDOW_RADIUS

/**
 * Route strip helpers ported from FE `routeStrip.ts`.
 * Window / spine geometry for the route strip UI.
 */

data class PlaceOnSpineResult(
    val progress: Double,
    val towardDest: Boolean,
)

data class TrainEnds(
    val originCrs: String,
    val destCrs: String,
)

enum class SegmentSeverity(val wire: String) {
    OnTime("on-time"),
    Minor("minor"),
    Severe("severe"),
}

data class StationAggregate(
    val crs: String,
    var atCount: Int,
    var approachingCount: Int,
    var worstStatus: StatusLabel?,
)

data class StripStation(
    val crs: String,
    var x: Double,
    var y: Double,
)

data class StripSegment(
    val fromCrs: String,
    val toCrs: String,
    val severity: SegmentSeverity,
    val x1: Double,
    val x2: Double,
    var y: Double,
)

data class StripTrainMarker(
    val serviceGuid: String,
    val x: Double,
    var y: Double,
    val angle: Double,
    val severity: SegmentSeverity,
    val progress: Double,
    val above: Boolean,
)

data class StripSideBranchLayout(
    val junctionCrs: String,
    val fromX: Double,
    var fromY: Double,
    val stations: List<StripStation>,
    val segments: List<StripSegment>,
)

data class StripLayout(
    val stations: List<StripStation>,
    val segments: List<StripSegment>,
    val markers: List<StripTrainMarker>,
    val sideBranches: List<StripSideBranchLayout>,
    val width: Double,
    val height: Double,
    val selectedProgress: Double?,
)

private const val STRIP_PAD_X = 48.0
private const val STRIP_Y = 80.0
private const val STRIP_HEIGHT = 160.0
private const val STRIP_PAD_Y = 24.0
private const val STATION_GAP = 120.0
private const val TRAIN_OFFSET_Y = 28.0
private const val TRAIN_STACK_GAP = 14.0
private const val SPUR_DROP_Y = 64.0
private const val SPUR_GAP = 72.0
private const val MATH_PI = Math.PI

// ---------------------------------------------------------------------------
// Adjacency / BFS spine path
// ---------------------------------------------------------------------------

fun adjacency(diagram: NetworkDiagram): Map<String, List<String>> {
    val links = mutableMapOf<String, MutableList<String>>()
    fun add(a: String, b: String) {
        val list = links.getOrPut(a) { mutableListOf() }
        if (!list.contains(b)) list.add(b)
    }
    for (corridor in diagram.corridors) {
        val seq = listOf(corridor.from) + corridor.via + corridor.to
        for (i in 0 until seq.size - 1) {
            val from = seq[i]
            val to = seq[i + 1]
            add(from, to)
            add(to, from)
        }
    }
    return links
}

fun spinePath(diagram: NetworkDiagram, origin: String, dest: String): List<String> {
    if (origin == dest) return listOf(origin)
    val links = adjacency(diagram)
    val prev = mutableMapOf<String, String?>(origin to null)
    val queue = ArrayDeque<String>()
    queue.add(origin)
    while (queue.isNotEmpty()) {
        val crs = queue.removeFirst()
        for (neighbor in links[crs].orEmpty()) {
            if (prev.containsKey(neighbor)) continue
            prev[neighbor] = crs
            queue.add(neighbor)
        }
    }
    if (!prev.containsKey(dest)) return listOf(origin, dest)
    val path = mutableListOf<String>()
    var cur: String? = dest
    while (cur != null) {
        path.add(cur)
        cur = prev[cur]
    }
    path.reverse()
    return path
}

private fun spineIndex(spine: List<String>): Map<String, Int> {
    return spine.withIndex().associate { (i, crs) -> crs to i }
}

// ---------------------------------------------------------------------------
// placeOnSpine
// ---------------------------------------------------------------------------

fun placeOnSpine(place: TrainPlace, spine: List<String>): PlaceOnSpineResult? {
    val index = spineIndex(spine)
    if (spine.size < 2) {
        if (place is TrainPlace.AtStation && index.containsKey(place.crs)) {
            return PlaceOnSpineResult(progress = 0.0, towardDest = true)
        }
        return null
    }
    val last = spine.size - 1
    when (place) {
        is TrainPlace.AtStation -> {
            val at = index[place.crs] ?: return null
            val toward = place.towardCrs?.let { index[it] }
            val towardDest = toward == null || toward >= at
            return PlaceOnSpineResult(progress = at.toDouble() / last, towardDest = towardDest)
        }
        is TrainPlace.Between -> {
            val from = index[place.fromCrs]
            val to = index[place.toCrs]
            // Hop fully on the strip.
            if (from != null && to != null) {
                val span = kotlin.math.abs(to - from)
                if (span == 0) return PlaceOnSpineResult(progress = from.toDouble() / last, towardDest = true)
                val local = if (from < to) place.fraction else 1 - place.fraction
                val lo = minOf(from, to)
                val progress = (lo + local * span) / last
                return PlaceOnSpineResult(progress = progress, towardDest = from < to)
            }
            // Entering the window.
            if (from == null && to != null) {
                val prev = maxOf(0, to - 1)
                val progress = (prev + place.fraction * (to - prev)) / last
                return PlaceOnSpineResult(progress = progress, towardDest = true)
            }
            // Leaving the window.
            if (from != null && to == null) {
                val next = minOf(last, from + 1)
                val progress = (from + place.fraction * (next - from)) / last
                return PlaceOnSpineResult(progress = progress, towardDest = next >= from)
            }
            return null
        }
    }
}

// ---------------------------------------------------------------------------
// trainsOnSpine
// ---------------------------------------------------------------------------

fun trainsOnSpine(
    trains: List<NetworkTrain>,
    spine: List<String>,
    nowHhmm: String,
): List<NetworkTrain> {
    return trains.filter { train ->
        val place = placeTrain(train.stops, nowHhmm) ?: return@filter false
        placeOnSpine(place, spine) != null
    }
}

// ---------------------------------------------------------------------------
// trainEnds
// ---------------------------------------------------------------------------

fun trainEnds(train: NetworkTrain): TrainEnds? {
    val origin = train.originCrs
        ?: train.stops.firstOrNull { it.crs != null }?.crs
        ?: return null
    val dest = train.destCrs
        ?: train.stops.lastOrNull { it.crs != null }?.crs
        ?: return null
    return TrainEnds(originCrs = origin, destCrs = dest)
}

// ---------------------------------------------------------------------------
// journeyProgress (along the train's own CRS spine)
// ---------------------------------------------------------------------------

fun journeyProgress(train: NetworkTrain, nowHhmm: String): Double? {
    val spine = train.stops.mapNotNull { it.crs }
    if (spine.size < 2) return null
    val place = placeTrain(train.stops, nowHhmm) ?: return null
    return placeOnSpine(place, spine)?.progress
}

// ---------------------------------------------------------------------------
// windowKeyForPlace
// ---------------------------------------------------------------------------

fun windowKeyForPlace(place: TrainPlace): String = when (place) {
    is TrainPlace.AtStation -> "at:${place.crs}"
    is TrainPlace.Between -> "between:${place.fromCrs}|${place.toCrs}"
}

// ---------------------------------------------------------------------------
// windowAroundPlace
// ---------------------------------------------------------------------------

private fun sliceWindow(spine: List<String>, startIdx: Int, endIdx: Int): List<String> {
    val lo = maxOf(0, startIdx)
    val hi = minOf(spine.size - 1, endIdx)
    if (hi < lo) return emptyList()
    return spine.subList(lo, hi + 1)
}

fun windowAroundPlace(
    spine: List<String>,
    place: TrainPlace,
    radius: Int = WINDOW_RADIUS,
): List<String> {
    val index = spineIndex(spine)
    when (place) {
        is TrainPlace.AtStation -> {
            val at = index[place.crs] ?: return spine.toList()
            return sliceWindow(spine, at - radius, at + radius)
        }
        is TrainPlace.Between -> {
            val from = index[place.fromCrs]
            val to = index[place.toCrs]
            if (from == null || to == null) return spine.toList()
            val lo = minOf(from, to)
            val hi = maxOf(from, to)
            return sliceWindow(spine, lo - radius, hi + radius)
        }
    }
}

// ---------------------------------------------------------------------------
// corridorThroughStation
// ---------------------------------------------------------------------------

private fun walkHopChain(
    links: Map<String, List<String>>,
    start: String,
    prev: String,
    limit: Int,
): List<String> {
    val out = mutableListOf<String>()
    var cur = start
    var back = prev
    for (i in 0 until limit) {
        out.add(cur)
        val nexts = (links[cur] ?: emptyList()).filter { it != back }
        if (nexts.size != 1) break
        back = cur
        cur = nexts[0]
    }
    return out
}

fun corridorThroughStation(diagram: NetworkDiagram, crs: String): List<String> {
    var best = listOf(crs)

    // Prefer the longest schematic line containing crs.
    for (line in diagram.lines) {
        if (!line.stations.contains(crs)) continue
        if (line.stations.size > best.size) best = line.stations
    }
    if (best.size > 1) return best

    for (corridor in diagram.corridors) {
        val seq = listOf(corridor.from) + corridor.via + corridor.to
        if (!seq.contains(crs)) continue
        if (seq.size > best.size) best = seq
    }
    if (best.size > 2) return best

    val links = adjacency(diagram)
    val neighbors = (links[crs] ?: emptyList()).sorted()
    if (neighbors.isEmpty()) return best
    val before = walkHopChain(links, neighbors[0], crs, WINDOW_RADIUS).reversed()
    val after = if (neighbors.size >= 2) {
        walkHopChain(links, neighbors[1], crs, WINDOW_RADIUS)
    } else {
        emptyList()
    }
    return before + crs + after
}

// ---------------------------------------------------------------------------
// windowAroundStation
// ---------------------------------------------------------------------------

fun windowAroundStation(
    diagram: NetworkDiagram,
    crs: String,
    radius: Int = WINDOW_RADIUS,
): List<String> {
    val spine = corridorThroughStation(diagram, crs)
    val index = spineIndex(spine)
    val at = index[crs] ?: return listOf(crs)
    return sliceWindow(spine, at - radius, at + radius)
}

// ---------------------------------------------------------------------------
// stationAggregates
// ---------------------------------------------------------------------------

private fun worseStatus(left: StatusLabel?, right: StatusLabel?): StatusLabel? {
    val rank = mapOf(
        StatusLabel.OnTime to 0,
        StatusLabel.Delayed to 1,
        StatusLabel.Cancelled to 2,
        StatusLabel.Deactivated to 3,
    )
    if (right == null) return left
    if (left == null) return right
    return if ((rank[right] ?: 0) >= (rank[left] ?: 0)) right else left
}

fun stationAggregates(
    window: List<String>,
    trains: List<NetworkTrain>,
    nowHhmm: String,
): List<StationAggregate> {
    val index = spineIndex(window)
    val rows = window.map { crs ->
        StationAggregate(crs = crs, atCount = 0, approachingCount = 0, worstStatus = null)
    }
    for (train in trains) {
        val place = placeTrain(train.stops, nowHhmm) ?: continue
        when (place) {
            is TrainPlace.AtStation -> {
                val at = index[place.crs] ?: continue
                val row = rows[at]
                row.atCount += 1
                row.worstStatus = worseStatus(row.worstStatus, train.statusLabel)
            }
            is TrainPlace.Between -> {
                val to = index[place.toCrs] ?: continue
                val row = rows[to]
                row.approachingCount += 1
                row.worstStatus = worseStatus(row.worstStatus, train.statusLabel)
            }
        }
    }
    return rows
}

// ---------------------------------------------------------------------------
// severity / selectedProgress / stripLayout
// ---------------------------------------------------------------------------

fun statusSeverity(label: StatusLabel?, problem: Boolean): SegmentSeverity {
    if (label == StatusLabel.Cancelled || label == StatusLabel.Deactivated) {
        return SegmentSeverity.Severe
    }
    if (label == StatusLabel.Delayed || problem) return SegmentSeverity.Minor
    return SegmentSeverity.OnTime
}

private fun worseSeverity(a: SegmentSeverity, b: SegmentSeverity): SegmentSeverity {
    val rank = mapOf(
        SegmentSeverity.OnTime to 0,
        SegmentSeverity.Minor to 1,
        SegmentSeverity.Severe to 2,
    )
    return if ((rank[a] ?: 0) >= (rank[b] ?: 0)) a else b
}

fun segmentSeverity(
    spine: List<String>,
    trains: List<NetworkTrain>,
    nowHhmm: String,
): List<SegmentSeverity> {
    val sevs = MutableList(maxOf(0, spine.size - 1)) { SegmentSeverity.OnTime }
    val index = spineIndex(spine)
    for (train in trains) {
        val place = placeTrain(train.stops, nowHhmm) ?: continue
        val severity = statusSeverity(train.statusLabel, train.problem)
        when (place) {
            is TrainPlace.AtStation -> {
                val at = index[place.crs] ?: continue
                if (at > 0) sevs[at - 1] = worseSeverity(sevs[at - 1], severity)
                if (at < spine.size - 1) sevs[at] = worseSeverity(sevs[at], severity)
            }
            is TrainPlace.Between -> {
                val from = index[place.fromCrs] ?: continue
                val to = index[place.toCrs] ?: continue
                val lo = minOf(from, to)
                val hi = maxOf(from, to)
                for (hop in lo until hi) {
                    sevs[hop] = worseSeverity(sevs[hop], severity)
                }
            }
        }
    }
    return sevs
}

fun selectedProgress(
    train: NetworkTrain?,
    spine: List<String>,
    nowHhmm: String,
): Double? {
    if (train == null) return null
    val place = placeTrain(train.stops, nowHhmm) ?: return null
    return placeOnSpine(place, spine)?.progress
}

/**
 * Layout geometry for the route strip Canvas — port of FE `stripLayout`.
 */
fun stripLayout(
    spine: List<String>,
    trains: List<NetworkTrain>,
    nowHhmm: String,
    selectedServiceGuid: String?,
    sideBranches: List<SideBranch> = emptyList(),
): StripLayout {
    val stations = spine.mapIndexed { i, crs ->
        StripStation(crs = crs, x = STRIP_PAD_X + i * STATION_GAP, y = STRIP_Y)
    }.toMutableList()
    val byCrs = stations.associateBy { it.crs }

    val segments = mutableListOf<StripSegment>()
    for (i in 0 until spine.size - 1) {
        val from = stations[i]
        val to = stations[i + 1]
        segments.add(
            StripSegment(
                fromCrs = spine[i],
                toCrs = spine[i + 1],
                severity = SegmentSeverity.OnTime,
                x1 = from.x,
                x2 = to.x,
                y = STRIP_Y,
            ),
        )
    }

    val spurLayouts = mutableListOf<StripSideBranchLayout>()
    var spurIndex = 0
    for (branch in sideBranches) {
        val junction = byCrs[branch.junctionCrs] ?: continue
        if (branch.stations.isEmpty()) continue
        val spurY = STRIP_Y + SPUR_DROP_Y + spurIndex * 36
        spurIndex += 1
        val spurStations = branch.stations.mapIndexed { i, crs ->
            StripStation(
                crs = crs,
                x = junction.x + (i + 1) * SPUR_GAP,
                y = spurY,
            )
        }.toMutableList()
        val spurSegments = mutableListOf(
            StripSegment(
                fromCrs = branch.junctionCrs,
                toCrs = branch.stations[0],
                severity = SegmentSeverity.OnTime,
                x1 = junction.x,
                x2 = spurStations[0].x,
                y = spurY,
            ),
        )
        for (i in 0 until spurStations.size - 1) {
            spurSegments.add(
                StripSegment(
                    fromCrs = branch.stations[i],
                    toCrs = branch.stations[i + 1],
                    severity = SegmentSeverity.OnTime,
                    x1 = spurStations[i].x,
                    x2 = spurStations[i + 1].x,
                    y = spurY,
                ),
            )
        }
        spurLayouts.add(
            StripSideBranchLayout(
                junctionCrs = branch.junctionCrs,
                fromX = junction.x,
                fromY = junction.y,
                stations = spurStations,
                segments = spurSegments,
            ),
        )
    }

    val markers = mutableListOf<StripTrainMarker>()
    val stackByLocation = mutableMapOf<String, Int>()

    fun placeMarker(
        train: NetworkTrain,
        on: PlaceOnSpineResult,
        path: List<String>,
        originX: Double,
        originY: Double,
        gap: Double,
    ) {
        val place = placeTrain(train.stops, nowHhmm) ?: return
        val above = on.towardDest
        val locationKey = "${windowKeyForPlace(place)}:${if (above) "above" else "below"}:$originY"
        val stack = stackByLocation[locationKey] ?: 0
        stackByLocation[locationKey] = stack + 1
        val x = originX + on.progress * maxOf(1, path.size - 1) * gap
        val y = originY + (if (above) -1 else 1) * (TRAIN_OFFSET_Y + stack * TRAIN_STACK_GAP)
        markers.add(
            StripTrainMarker(
                serviceGuid = train.serviceGuid,
                x = x,
                y = y,
                angle = if (above) 0.0 else MATH_PI,
                severity = statusSeverity(train.statusLabel, train.problem),
                progress = on.progress,
                above = above,
            ),
        )
    }

    for (train in trains) {
        val place = placeTrain(train.stops, nowHhmm) ?: continue
        val onMain = placeOnSpine(place, spine)
        if (onMain != null) {
            placeMarker(train, onMain, spine, STRIP_PAD_X, STRIP_Y, STATION_GAP)
            continue
        }
        for (spur in spurLayouts) {
            val branch = sideBranches.find { it.junctionCrs == spur.junctionCrs } ?: continue
            val path = listOf(branch.junctionCrs) + branch.stations
            val on = placeOnSpine(place, path) ?: continue
            val junction = byCrs[branch.junctionCrs] ?: continue
            val spurY = spur.stations.firstOrNull()?.y ?: (STRIP_Y + SPUR_DROP_Y)
            placeMarker(train, on, path, junction.x, spurY, SPUR_GAP)
            break
        }
    }

    val selected = selectedServiceGuid?.let { guid ->
        trains.find { it.serviceGuid == guid }
    }
    var width = STRIP_PAD_X * 2 + maxOf(0, spine.size - 1) * STATION_GAP
    for (spur in spurLayouts) {
        for (st in spur.stations) {
            width = maxOf(width, st.x + STRIP_PAD_X)
        }
    }
    var minY = STRIP_Y
    var maxY = STRIP_Y
    for (marker in markers) {
        minY = minOf(minY, marker.y)
        maxY = maxOf(maxY, marker.y)
    }
    for (spur in spurLayouts) {
        for (st in spur.stations) {
            minY = minOf(minY, st.y)
            maxY = maxOf(maxY, st.y)
        }
    }
    val top = minOf(0.0, minY - STRIP_PAD_Y)
    val bottom = maxOf(STRIP_HEIGHT, maxY + STRIP_PAD_Y + 28)
    val shift = -top
    if (shift > 0) {
        for (station in stations) station.y += shift
        for (segment in segments) segment.y += shift
        for (marker in markers) marker.y += shift
        for (spur in spurLayouts) {
            spur.fromY += shift
            for (st in spur.stations) st.y += shift
            for (seg in spur.segments) seg.y += shift
        }
    }

    return StripLayout(
        stations = stations,
        segments = segments,
        markers = markers,
        sideBranches = spurLayouts,
        width = maxOf(width, STRIP_PAD_X * 2),
        height = bottom + shift,
        selectedProgress = selectedProgress(selected, spine, nowHhmm),
    )
}
