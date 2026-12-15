package com.ukrailtracker.localtimetable.domain.spine

import com.ukrailtracker.localtimetable.domain.model.NetworkTrain

data class SideBranch(
    val junctionCrs: String,
    val stations: List<String>,
)

data class ForkCandidate(
    val atCrs: String,
    val nextCrs: String,
)

data class MergeSpineResult(
    val spine: List<String>,
    val forks: List<ForkCandidate>,
)

data class MergedStationWindow(
    val window: List<String>,
    val spine: List<String>,
    val sideBranches: List<SideBranch>,
)

private const val START = "__S__"

/** Ordered public CRS codes from a train's stops. */
fun callingCrsList(train: NetworkTrain): List<String> {
    val out = mutableListOf<String>()
    for (stop in train.stops) {
        val crs = stop.crs?.trim()?.uppercase()
        if (!crs.isNullOrEmpty()) out.add(crs)
    }
    return out
}

/** Calling-stop lists for trains that include S. */
fun journeysThroughStation(
    trains: List<NetworkTrain>,
    selectedCrs: String,
): List<List<String>> {
    val s = selectedCrs.trim().uppercase()
    if (s.isEmpty()) return emptyList()
    val out = mutableListOf<List<String>>()
    for (train in trains) {
        val list = callingCrsList(train)
        if (list.contains(s)) out.add(list)
    }
    return out
}

/** Undirected adjacency from consecutive calling stops. */
fun adjacentGraph(journeys: List<List<String>>): Map<String, Set<String>> {
    val graph = mutableMapOf<String, MutableSet<String>>()
    fun link(a: String, b: String) {
        if (a == b) return
        graph.getOrPut(a) { mutableSetOf() }.add(b)
        graph.getOrPut(b) { mutableSetOf() }.add(a)
    }
    for (journey in journeys) {
        for (i in 0 until journey.size - 1) {
            link(journey[i], journey[i + 1])
        }
    }
    return graph
}

private fun bumpSucc(
    succ: MutableMap<String, MutableMap<String, Int>>,
    from: String,
    to: String,
) {
    val row = succ.getOrPut(from) { mutableMapOf() }
    row[to] = (row[to] ?: 0) + 1
}

private fun reaches(
    succ: Map<String, Map<String, Int>>,
    from: String,
    target: String,
    seen: MutableSet<String> = mutableSetOf(),
): Boolean {
    if (from == target) return true
    if (seen.contains(from)) return false
    seen.add(from)
    for (next in succ[from]?.keys.orEmpty()) {
        if (reaches(succ, next, target, seen)) return true
    }
    return false
}

/** Successors of cur that are not reachable via another successor (closest forks). */
private fun immediateSuccessors(
    succ: Map<String, Map<String, Int>>,
    cur: String,
): List<String> {
    val raw = succ[cur]?.keys?.toList().orEmpty()
    return raw.filter { crs ->
        !raw.any { other -> other != crs && reaches(succ, other, crs) }
    }
}

private fun pickPrimary(
    succ: Map<String, Map<String, Int>>,
    cur: String,
    candidates: List<String>,
): String {
    val counts = succ[cur].orEmpty()
    return candidates.sortedWith { a, b ->
        val diff = (counts[b] ?: 0) - (counts[a] ?: 0)
        if (diff != 0) diff else a.compareTo(b)
    }.first()
}

/**
 * Merge sequences ordered away from S into one chain.
 * On incomparable forks, keep majority/lex primary; record others as forks at cur.
 */
fun mergeAwayFromS(sides: List<List<String>>): Pair<List<String>, List<ForkCandidate>> {
    val succ = mutableMapOf<String, MutableMap<String, Int>>()
    for (side in sides) {
        if (side.isEmpty()) continue
        bumpSucc(succ, START, side[0])
        for (i in 0 until side.size - 1) {
            bumpSucc(succ, side[i], side[i + 1])
        }
    }
    val chain = mutableListOf<String>()
    val forks = mutableListOf<ForkCandidate>()
    val seen = mutableSetOf<String>()
    var cur = START
    while (true) {
        val immediate = immediateSuccessors(succ, cur).filter { !seen.contains(it) }
        if (immediate.isEmpty()) break
        val primary = pickPrimary(succ, cur, immediate)
        for (other in immediate) {
            if (other == primary) continue
            forks.add(ForkCandidate(atCrs = cur, nextCrs = other))
        }
        chain.add(primary)
        seen.add(primary)
        cur = primary
    }
    return Pair(chain, forks)
}

private fun splitJourney(
    journey: List<String>,
    s: String,
): Pair<List<String>, List<String>>? {
    val at = journey.indexOf(s)
    if (at < 0) return null
    return Pair(journey.subList(0, at), journey.subList(at + 1, journey.size))
}

private fun bumpVote(votes: MutableMap<String, Int>, crs: String?) {
    if (crs == null) return
    votes[crs] = (votes[crs] ?: 0) + 1
}

private fun topVote(votes: Map<String, Int>, exclude: String? = null): String? {
    var best: String? = null
    var bestN = -1
    for ((crs, n) in votes) {
        if (exclude != null && crs == exclude) continue
        if (n > bestN || (n == bestN && best != null && crs < best) || (n == bestN && best == null)) {
            best = crs
            bestN = n
        }
    }
    return best
}

/**
 * Choose two distinct neighbours of S as spine poles so bidirectional
 * journeys cannot place the same geographic path on both Left and Right.
 *
 * Only when journeys approach S from both temporal sides (before and after).
 * Inventing a second pole from the same side (e.g. skipped-stop insert) would
 * split one geographic approach across Left* and Right* and duplicate CRS.
 */
fun polesAtS(
    journeys: List<List<String>>,
    s: String,
): Pair<String?, String?> {
    val beforeVotes = mutableMapOf<String, Int>()
    val afterVotes = mutableMapOf<String, Int>()
    for (journey in journeys) {
        val split = splitJourney(journey, s) ?: continue
        bumpVote(beforeVotes, split.first.lastOrNull())
        bumpVote(afterVotes, split.second.firstOrNull())
    }
    if (beforeVotes.isEmpty() || afterVotes.isEmpty()) {
        return Pair(null, null)
    }
    // Prefer "after S" as the right pole, "before S" as left — but force distinct.
    var rightPole = topVote(afterVotes)
    var leftPole = topVote(beforeVotes, rightPole)
    if (leftPole != null && rightPole != null && leftPole == rightPole) {
        val altRight = topVote(afterVotes, leftPole)
        val altLeft = topVote(beforeVotes, rightPole)
        if (altRight != null) rightPole = altRight
        else if (altLeft != null) leftPole = altLeft
    }
    if (leftPole == null || rightPole == null || leftPole == rightPole) {
        return Pair(null, null)
    }
    return Pair(leftPole, rightPole)
}

/** Journey halves around S: (before, after), each possibly empty. */
private typealias Split = Pair<List<String>, List<String>>

/**
 * With distinct poles, route each journey onto the side whose pole it visits first,
 * as away-from-S sequences.
 */
private fun assignByPoles(
    split: Split,
    leftPole: String?,
    rightPole: String?,
    lefts: MutableList<List<String>>,
    rights: MutableList<List<String>>,
) {
    val before = split.first.lastOrNull()
    val after = split.second.firstOrNull()
    if (before == leftPole && split.first.isNotEmpty()) {
        lefts.add(split.first.reversed())
    } else if (after == leftPole && split.second.isNotEmpty()) {
        lefts.add(split.second)
    }
    if (after == rightPole && split.second.isNotEmpty()) {
        rights.add(split.second)
    } else if (before == rightPole && split.first.isNotEmpty()) {
        rights.add(split.first.reversed())
    }
}

/** Away-from-S paths for the left and right sides. */
private fun awayPaths(
    journeys: List<List<String>>,
    s: String,
    leftPole: String?,
    rightPole: String?,
): Pair<List<List<String>>, List<List<String>>> {
    val usePoles = leftPole != null && rightPole != null && leftPole != rightPole
    val lefts = mutableListOf<List<String>>()
    val rights = mutableListOf<List<String>>()
    for (journey in journeys) {
        val split = splitJourney(journey, s) ?: continue
        if (usePoles) {
            assignByPoles(split, leftPole, rightPole, lefts, rights)
        } else {
            // One-sided / single-neighbour: classic merge (preserves insert-skipped stops).
            if (split.first.isNotEmpty()) lefts.add(split.first.reversed())
            if (split.second.isNotEmpty()) rights.add(split.second)
        }
    }
    return Pair(lefts, rights)
}

/** Re-merge the right side after removing paths that start with [banned] (the left's first hop). */
private fun mergeRightWithout(
    rights: List<List<String>>,
    banned: String,
): Pair<List<String>, List<ForkCandidate>> {
    val filteredRights = rights
        .map { side -> if (side.firstOrNull() == banned) side.drop(1) else side }
        .filter { it.isNotEmpty() }
    // Prefer reassigning journeys that headed the banned way onto the other pole.
    return mergeAwayFromS(
        filteredRights.ifEmpty { rights.filter { it.firstOrNull() != banned } },
    )
}

private fun forksFromS(forks: List<ForkCandidate>, s: String): List<ForkCandidate> =
    forks.map { fork ->
        ForkCandidate(atCrs = if (fork.atCrs == START) s else fork.atCrs, nextCrs = fork.nextCrs)
    }

/**
 * Spine = reverse(Left*) + [S] + Right* from merging all journeys through S.
 * Orient sides with distinct poles so opposing OD directions do not mirror.
 */
fun mergeSpine(
    journeys: List<List<String>>,
    selectedCrs: String,
): MergeSpineResult {
    val s = selectedCrs.trim().uppercase()
    val (leftPole, rightPole) = polesAtS(journeys, s)
    val (lefts, rights) = awayPaths(journeys, s, leftPole, rightPole)
    val (leftChain, leftForks) = mergeAwayFromS(lefts)
    var (rightChain, rightForks) = mergeAwayFromS(rights)
    // Safety: never allow the same first hop on both sides (mirrored spine).
    if (leftChain.isNotEmpty() && rightChain.isNotEmpty() && leftChain[0] == rightChain[0]) {
        val remerged = mergeRightWithout(rights, leftChain[0])
        rightChain = remerged.first
        rightForks = remerged.second
    }
    val spine = leftChain.reversed() + s + rightChain
    return MergeSpineResult(spine, forksFromS(leftForks, s) + forksFromS(rightForks, s))
}

fun windowAroundMergedSpine(
    spine: List<String>,
    selectedCrs: String,
    radius: Int = WINDOW_RADIUS,
): List<String> {
    val s = selectedCrs.trim().uppercase()
    val at = spine.indexOf(s)
    if (at < 0) return if (s.isNotEmpty()) listOf(s) else emptyList()
    val lo = maxOf(0, at - radius)
    val hi = minOf(spine.size - 1, at + radius)
    return spine.subList(lo, hi + 1)
}

private fun hopDistanceOnSpine(
    spine: List<String>,
    fromCrs: String,
    toCrs: String,
): Int? {
    val a = spine.indexOf(fromCrs)
    val b = spine.indexOf(toCrs)
    if (a < 0 || b < 0) return null
    return kotlin.math.abs(a - b)
}

/**
 * Grow a branch from junction via firstStep, away from the spine.
 * Stops when hop budget from S (via junction) is exhausted or next hop is a fork/end.
 */
private fun growBranch(
    junctionCrs: String,
    firstStep: String,
    graph: Map<String, Set<String>>,
    spineSet: Set<String>,
    hopsFromSToJunction: Int,
    radius: Int,
): List<String> {
    val budget = radius - hopsFromSToJunction
    if (budget <= 0) return emptyList()
    val stations = mutableListOf<String>()
    var prev = junctionCrs
    var cur = firstStep
    for (hops in 1..budget) {
        if (spineSet.contains(cur) && cur != junctionCrs) break
        stations.add(cur)
        val neighbours = (graph[cur] ?: emptySet()).filter { it != prev }
        // Stop at further multi-way choice or dead end (KDD-003 v1).
        if (neighbours.size != 1) break
        prev = cur
        cur = neighbours[0]
    }
    return stations
}

data class SideBranchesAtWindowArgs(
    val spineWindow: List<String>,
    val fullSpine: List<String>,
    val graph: Map<String, Set<String>>,
    val forks: List<ForkCandidate>,
    val selectedCrs: String,
    val radius: Int = WINDOW_RADIUS,
)

/** True when [nextCrs] is the spine predecessor or successor of [junctionCrs]. */
private fun isSpineNeighbour(fullSpine: List<String>, junctionCrs: String, nextCrs: String): Boolean {
    if (!fullSpine.contains(nextCrs)) return false
    val ji = fullSpine.indexOf(junctionCrs)
    if (ji < 0) return false
    val pred = if (ji > 0) fullSpine[ji - 1] else null
    val succ = if (ji < fullSpine.size - 1) fullSpine[ji + 1] else null
    return nextCrs == pred || nextCrs == succ
}

/** Branch off [junctionCrs] via [nextCrs], or null when it is not in the window, a duplicate or empty. */
private fun sideBranchFrom(
    args: SideBranchesAtWindowArgs,
    s: String,
    seen: MutableSet<String>,
    junctionCrs: String,
    nextCrs: String,
): SideBranch? {
    if (!args.spineWindow.contains(junctionCrs)) return null
    if (isSpineNeighbour(args.fullSpine, junctionCrs, nextCrs)) return null
    if (!seen.add("$junctionCrs|$nextCrs")) return null
    val dist = hopDistanceOnSpine(args.fullSpine, s, junctionCrs) ?: 0
    val stations = growBranch(
        junctionCrs,
        nextCrs,
        args.graph,
        args.fullSpine.toSet(),
        dist,
        args.radius,
    )
    return if (stations.isEmpty()) null else SideBranch(junctionCrs, stations)
}

/** Alternatives present in G but not recorded during merge: non-spine neighbours of window stations. */
private fun windowAlternatives(args: SideBranchesAtWindowArgs): List<Pair<String, String>> =
    args.spineWindow.flatMap { crs ->
        val ji = args.fullSpine.indexOf(crs)
        val pred = if (ji > 0) args.fullSpine[ji - 1] else null
        val succ = if (ji >= 0 && ji < args.fullSpine.size - 1) args.fullSpine[ji + 1] else null
        args.graph[crs].orEmpty()
            .filter { it != pred && it != succ }
            .map { crs to it }
    }

fun sideBranchesAtWindow(args: SideBranchesAtWindowArgs): List<SideBranch> {
    val s = args.selectedCrs.trim().uppercase()
    val seen = mutableSetOf<String>()
    val fromForks = args.forks.map { (if (it.atCrs == START) s else it.atCrs) to it.nextCrs }
    return (fromForks + windowAlternatives(args)).mapNotNull { (junctionCrs, nextCrs) ->
        sideBranchFrom(args, s, seen, junctionCrs, nextCrs)
    }
}

/** Full KDD-003 station-tap resolution from network trains. */
fun mergedStationWindow(
    trains: List<NetworkTrain>,
    selectedCrs: String,
    radius: Int = WINDOW_RADIUS,
): MergedStationWindow? {
    val s = selectedCrs.trim().uppercase()
    if (s.isEmpty()) return null
    val journeys = journeysThroughStation(trains, s)
    if (journeys.isEmpty()) return null
    val graph = adjacentGraph(journeys)
    val (spine, forks) = mergeSpine(journeys, s)
    if (spine.isEmpty()) return null
    val window = windowAroundMergedSpine(spine, s, radius)
    val sideBranches = sideBranchesAtWindow(
        SideBranchesAtWindowArgs(
            spineWindow = window,
            fullSpine = spine,
            graph = graph,
            forks = forks,
            selectedCrs = s,
            radius = radius,
        )
    )
    return MergedStationWindow(window, spine, sideBranches)
}
