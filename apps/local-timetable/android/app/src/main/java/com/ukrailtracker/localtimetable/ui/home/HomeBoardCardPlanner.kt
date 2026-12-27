package com.ukrailtracker.localtimetable.ui.home

import com.ukrailtracker.localtimetable.domain.commute.CommuteContextSnapshot
import com.ukrailtracker.localtimetable.domain.commute.CommuteRuleConfig
import com.ukrailtracker.localtimetable.domain.commute.ContextRankingEngine
import com.ukrailtracker.localtimetable.domain.commute.RuleTrace

/** One `GET /board` request planned for a Home commute card (SCRUM-92, KDD-010). */
data class HomeBoardCardRequest(
    val originCrs: String,
    val toCrs: String?,
    val afterHhmm: String,
    val mode: String = "departures",
    val displayRows: Int,
    val fetchLimit: Int,
    val isRemotePreview: Boolean,
    val targetDepartureHhmm: String?,
    val trace: RuleTrace,
)

data class HomeBoardPlan(
    val requests: List<HomeBoardCardRequest>,
    val showEnableGpsCta: Boolean,
    val isColdStart: Boolean,
)

/**
 * Adapts [ContextRankingEngine] output into bounded `GET /board` request specs for `Home`
 * (at most 3 cards × 4 displayed rows, fetching 8 when habitual history exists).
 */
class HomeBoardCardPlanner(
    private val engine: ContextRankingEngine = ContextRankingEngine(),
    private val config: CommuteRuleConfig = CommuteRuleConfig.DEFAULT_V0_6,
) {
    fun plan(
        context: CommuteContextSnapshot,
        pairsWithHistory: Set<Pair<String, String?>> = emptySet(),
    ): HomeBoardPlan {
        val ranked = engine.rank(context, config)
        val requests = ranked.cards.take(config.maxHomeCards).map { card ->
            val safeToCrs = card.destinationCrs?.takeIf { it != card.originCrs }
            val hasHistory = (card.originCrs to safeToCrs) in pairsWithHistory
            HomeBoardCardRequest(
                originCrs = card.originCrs,
                toCrs = safeToCrs,
                afterHhmm = card.queryAfterHhmm,
                displayRows = config.homeDisplayRows,
                fetchLimit = if (hasHistory) config.boardFetchLimitWithHistory else config.homeDisplayRows,
                isRemotePreview = card.isRemotePreview,
                targetDepartureHhmm = card.targetDepartureHhmm,
                trace = card.trace,
            )
        }
        return HomeBoardPlan(
            requests = requests,
            showEnableGpsCta = ranked.showEnableGpsCta,
            isColdStart = ranked.isColdStart,
        )
    }
}
