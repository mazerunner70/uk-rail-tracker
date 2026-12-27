package com.ukrailtracker.localtimetable.ui.home

import com.ukrailtracker.localtimetable.domain.commute.CommuteRuleConfig

/** One bounded `GET /board?crs=&toCrs=&mode=departures&limit=3` walk-up request (SCRUM-93). */
data class WalkUpBoardRequest(
    val originCrs: String,
    val toCrs: String,
    val mode: String = "departures",
    val limit: Int,
)

/**
 * Replaces the legacy `POST /pair` + per-service `GET /service` walk-up fan-out with at most
 * [CommuteRuleConfig.maxWalkUpDestinations] concurrent `GET /board?toCrs=` calls (KDD-010, SCRUM-40).
 */
class WalkUpBoardPlanner(
    private val config: CommuteRuleConfig = CommuteRuleConfig.DEFAULT_V0_6,
) {
    fun plan(
        originCrs: String,
        orderedDestinations: List<String>,
    ): List<WalkUpBoardRequest> {
        val origin = originCrs.trim().uppercase()
        if (origin.isBlank()) return emptyList()
        return orderedDestinations
            .map { it.trim().uppercase() }
            .filter { it.isNotBlank() && it != origin }
            .distinct()
            .take(config.maxWalkUpDestinations)
            .map { dest ->
                WalkUpBoardRequest(
                    originCrs = origin,
                    toCrs = dest,
                    limit = config.walkUpRows,
                )
            }
    }
}
