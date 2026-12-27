package com.ukrailtracker.localtimetable.domain.commute

/** One ordered stage in the declarative [ContextRankingEngine] pipeline (KDD-010). */
fun interface CommuteRankingRule {
    fun evaluate(
        context: CommuteContextSnapshot,
        config: CommuteRuleConfig,
        state: RankingAccumulator,
    )
}

/** Mutable accumulator passed through the rule stages within a single evaluation. */
class RankingAccumulator(
    private val maxCards: Int,
) {
    private val seen = LinkedHashSet<CardKey>()
    val candidates = mutableListOf<RankedCommuteCardSpec>()

    val isFull: Boolean get() = candidates.size >= maxCards

    fun add(
        originCrs: String,
        destinationCrs: String?,
        targetKeyMinutes: Int?,
        context: CommuteContextSnapshot,
        config: CommuteRuleConfig,
        trace: RuleTrace,
    ): Boolean {
        if (isFull) return false
        val overriddenDest = applyDestinationOverride(originCrs, destinationCrs, context)
        val key = CardKey(originCrs, overriddenDest).normalized()
        if (!seen.add(key)) return false

        val distance = context.nearbyStations.firstOrNull { it.crs == key.originCrs }?.distanceMetres
        val remotePreview =
            (distance == null || distance > config.unpinnedWalkUpRadiusMetres) &&
                targetKeyMinutes != null &&
                context.nowKeyMinutes < targetKeyMinutes &&
                key.originCrs !in context.nowOverrideOrigins

        val afterKey = if (remotePreview && targetKeyMinutes != null) {
            maxOf(context.nowKeyMinutes, targetKeyMinutes - config.targetPreviewLeadMinutes)
        } else {
            context.nowKeyMinutes
        }

        candidates.add(
            RankedCommuteCardSpec(
                originCrs = key.originCrs,
                destinationCrs = key.destinationCrs,
                queryAfterHhmm = keyMinutesToHhmm(afterKey),
                isRemotePreview = remotePreview,
                targetDepartureHhmm = if (remotePreview && targetKeyMinutes != null) {
                    keyMinutesToHhmm(targetKeyMinutes)
                } else {
                    null
                },
                trace = trace,
            ),
        )
        return true
    }

    private fun applyDestinationOverride(
        originCrs: String,
        defaultDestination: String?,
        context: CommuteContextSnapshot,
    ): String? {
        val activeOverride = context.todayOverride?.takeIf { it.serviceDate == context.serviceDate }
            ?: return defaultDestination
        return when (val dest = activeOverride.destinationOverridesByOrigin[originCrs]) {
            is DestinationOverride.SpecificCrs -> dest.crs
            DestinationOverride.AllDepartures -> null
            null -> defaultDestination
        }
    }
}

/**
 * Converts a London service-day key (`0..1439`, where `0` is `04:00`) to `HHMM`.
 */
fun keyMinutesToHhmm(keyMinutes: Int): String {
    val clamped = keyMinutes.coerceIn(0, 1439)
    val totalMinutes = (clamped + 4 * 60) % 1440
    val h = totalMinutes / 60
    val m = totalMinutes % 60
    return "%02d%02d".format(h, m)
}

/** Stage 1: Today's explicit Card #1 promotion (expires at 04:00 London cutover). */
object TodayOverrideRule : CommuteRankingRule {
    override fun evaluate(
        context: CommuteContextSnapshot,
        config: CommuteRuleConfig,
        state: RankingAccumulator,
    ) {
        val active = context.todayOverride?.takeIf { it.serviceDate == context.serviceDate } ?: return
        val top = active.promotedTopCard ?: return
        state.add(
            originCrs = top.originCrs,
            destinationCrs = top.destinationCrs,
            targetKeyMinutes = context.activeWindows
                .firstOrNull { it.originCrs == top.originCrs && it.isActiveAt(context.nowKeyMinutes) }
                ?.targetDepartureKeyMinutes,
            context = context,
            config = config,
            trace = RuleTrace("today_override", "Pinned for today"),
        )
    }
}

/** Stage 2: Pinned stations within 2 km sorted by distance; unpinned station within 500 m with trains. */
object GpsWalkUpAndProximityRule : CommuteRankingRule {
    override fun evaluate(
        context: CommuteContextSnapshot,
        config: CommuteRuleConfig,
        state: RankingAccumulator,
    ) {
        if (!context.gpsAvailable || context.nearbyStations.isEmpty()) return

        val pinnedOrigins = buildSet {
            context.homeCrs?.let(::add)
            context.workCrs?.let(::add)
            context.activeWindows.forEach { add(it.originCrs) }
            context.orderedJourneyPins.forEach { add(it.originCrs) }
            addAll(context.orderedStationPins)
        }

        val sortedNearby = context.nearbyStations.sortedBy { it.distanceMetres }

        // Unpinned walk-up promotion (<= 500 m only, must have trains)
        val unpinnedWalkUp = sortedNearby.firstOrNull {
            it.crs !in pinnedOrigins &&
                it.distanceMetres <= config.unpinnedWalkUpRadiusMetres &&
                it.hasTrains
        }
        if (unpinnedWalkUp != null) {
            val inferredDest = inferDirectionDestination(unpinnedWalkUp.crs, context)
            state.add(
                originCrs = unpinnedWalkUp.crs,
                destinationCrs = inferredDest,
                targetKeyMinutes = null,
                context = context,
                config = config,
                trace = RuleTrace("gps_unpinned_500m", "Nearby station"),
            )
        }

        // Pinned / profile stations within 2 km sorted by ascending distance
        sortedNearby
            .filter { it.crs in pinnedOrigins && it.distanceMetres <= config.pinnedProximityRadiusMetres }
            .forEach { nearby ->
                val window = context.activeWindows.firstOrNull {
                    it.originCrs == nearby.crs && it.isActiveAt(context.nowKeyMinutes)
                }
                val dest = window?.destinationCrs ?: inferDirectionDestination(nearby.crs, context)
                state.add(
                    originCrs = nearby.crs,
                    destinationCrs = dest,
                    targetKeyMinutes = window?.targetDepartureKeyMinutes,
                    context = context,
                    config = config,
                    trace = RuleTrace("gps_pinned_2km", "Near you"),
                )
            }
    }

    private fun inferDirectionDestination(
        originCrs: String,
        context: CommuteContextSnapshot,
    ): String? {
        if (originCrs == context.homeCrs) return context.workCrs
        if (originCrs == context.workCrs) return context.homeCrs
        return context.activeWindows
            .firstOrNull { it.isActiveAt(context.nowKeyMinutes) }
            ?.destinationCrs
            ?.takeIf { it != originCrs }
    }
}

/** Stage 3: Active time-of-day profile windows. */
object ActiveTimeProfileRule : CommuteRankingRule {
    override fun evaluate(
        context: CommuteContextSnapshot,
        config: CommuteRuleConfig,
        state: RankingAccumulator,
    ) {
        context.activeWindows
            .filter { it.isActiveAt(context.nowKeyMinutes) }
            .forEach { window ->
                state.add(
                    originCrs = window.originCrs,
                    destinationCrs = window.destinationCrs,
                    targetKeyMinutes = window.targetDepartureKeyMinutes,
                    context = context,
                    config = config,
                    trace = RuleTrace("active_window", "Commute window"),
                )
            }
    }
}

/** Stage 4: Permanent ordered OD pairs, then ordered favourite stations. */
object OrderedPinsFallbackRule : CommuteRankingRule {
    override fun evaluate(
        context: CommuteContextSnapshot,
        config: CommuteRuleConfig,
        state: RankingAccumulator,
    ) {
        context.orderedJourneyPins.forEach { pair ->
            state.add(
                originCrs = pair.originCrs,
                destinationCrs = pair.destinationCrs,
                targetKeyMinutes = null,
                context = context,
                config = config,
                trace = RuleTrace("pin_order", "Pinned journey"),
            )
        }
        context.orderedStationPins.forEach { crs ->
            state.add(
                originCrs = crs,
                destinationCrs = null,
                targetKeyMinutes = null,
                context = context,
                config = config,
                trace = RuleTrace("pin_order", "Pinned station"),
            )
        }
    }
}

/**
 * Pure JVM declarative rules engine selecting up to [CommuteRuleConfig.maxHomeCards] Home cards
 * from an immutable [CommuteContextSnapshot] (KDD-010).
 */
class ContextRankingEngine(
    private val rules: List<CommuteRankingRule> = DEFAULT_RULES,
) {
    fun rank(
        context: CommuteContextSnapshot,
        config: CommuteRuleConfig = CommuteRuleConfig.DEFAULT_V0_6,
    ): ContextRankingResult {
        val state = RankingAccumulator(config.maxHomeCards)
        for (rule in rules) {
            if (state.isFull) break
            rule.evaluate(context, config, state)
        }
        return ContextRankingResult(
            cards = state.candidates,
            showEnableGpsCta = !context.gpsAvailable,
            isColdStart = state.candidates.isEmpty(),
        )
    }

    companion object {
        val DEFAULT_RULES: List<CommuteRankingRule> = listOf(
            TodayOverrideRule,
            GpsWalkUpAndProximityRule,
            ActiveTimeProfileRule,
            OrderedPinsFallbackRule,
        )
    }
}
