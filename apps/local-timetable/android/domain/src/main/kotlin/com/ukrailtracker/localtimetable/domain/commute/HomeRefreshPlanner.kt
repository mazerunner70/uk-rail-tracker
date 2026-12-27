package com.ukrailtracker.localtimetable.domain.commute

/** Gating policy for the 15-min periodic `HomeRefreshWorker` `BoardCache` pre-warm (SCRUM-101). */
object HomeRefreshPlanner {
    fun shouldPreWarm(enabled: Boolean, batterySaverOn: Boolean): Boolean =
        enabled && !batterySaverOn

    fun preWarmCards(
        context: CommuteContextSnapshot,
        engine: ContextRankingEngine = ContextRankingEngine(),
        config: CommuteRuleConfig = CommuteRuleConfig.DEFAULT_V0_6,
    ): List<RankedCommuteCardSpec> =
        engine.rank(context, config).cards.take(config.maxHomeCards)
}
