package com.ukrailtracker.localtimetable.domain.commute

import kotlin.math.abs

/** Local-only ride history entry backing Room `travelled_trains` (SCRUM-99, KDD-010). */
data class TravelledTrainRecord(
    val serviceDate: String,
    val originCrs: String,
    val destinationCrs: String,
    val serviceKey: String,
    val scheduledDepMinutes: Int,
    /** ISO day of week `1` (Mon) .. `7` (Sun). */
    val dayOfWeek: Int,
    val recordedAtEpochMs: Long,
)

data class HabitualRowCandidate(
    val serviceKey: String,
    val scheduledKey: Int,
    val expectedKey: Int,
    val expectedHhmm: String,
    val delayAtCallMinutes: Int,
    val cancelled: Boolean,
    val isPreferredUsual: Boolean = false,
)

data class OvertakeAnnotation(
    val preferredServiceKey: String,
    val preferredLabel: String,
    val beatingServiceKey: String,
    val beatingLabel: String = "Leaves sooner",
)

/**
 * Habitual `★ Usual` matching, strict chronological 4-row slicing, and overtaken warning
 * detection (SCRUM-100, KDD-010).
 */
object HabitualTrainMatcher {
    private const val MS_PER_DAY = 86_400_000L

    fun isHabitualUsual(
        scheduledDepMinutes: Int,
        todayDayOfWeek: Int,
        nowEpochMs: Long,
        history: List<TravelledTrainRecord>,
        config: CommuteRuleConfig = CommuteRuleConfig.DEFAULT_V0_6,
    ): Boolean {
        val cutoffMs = nowEpochMs - config.usualHistoryLookbackDays * MS_PER_DAY
        val matching = history.filter {
            it.recordedAtEpochMs >= cutoffMs &&
                abs(it.scheduledDepMinutes - scheduledDepMinutes) <= config.usualSlotToleranceMinutes
        }
        val sameWeekdayHits = matching.count { it.dayOfWeek == todayDayOfWeek }
        if (sameWeekdayHits >= config.usualSameWeekdayMinHits) return true
        val isWeekdayToday = todayDayOfWeek in 1..5
        if (isWeekdayToday && matching.count { it.dayOfWeek in 1..5 } >= config.usualAllWeekdayMinHits) {
            return true
        }
        return false
    }

    /**
     * Picks a contiguous slice of up to [CommuteRuleConfig.homeDisplayRows] in strict chronological
     * order, shifting forward only when needed to keep an upcoming `★ Usual` row (within next 6 rows)
     * visible without dropping the first catchable row.
     */
    fun selectChronologicalSlice(
        rows: List<HabitualRowCandidate>,
        config: CommuteRuleConfig = CommuteRuleConfig.DEFAULT_V0_6,
    ): List<HabitualRowCandidate> {
        val display = config.homeDisplayRows
        if (rows.size <= display) return rows
        val usualIdx = rows.take(6).indexOfFirst { it.isPreferredUsual }
        val start = if (usualIdx >= display) 0 else 0
        return rows.subList(start, minOf(rows.size, start + display))
    }

    fun detectOvertaken(
        rows: List<HabitualRowCandidate>,
        nowKey: Int,
    ): List<OvertakeAnnotation> {
        val catchable = rows.filter { !it.cancelled && it.expectedKey >= nowKey }
        return rows.filter { it.isPreferredUsual }.mapNotNull { p ->
            val beating = catchable
                .filter { q ->
                    q.serviceKey != p.serviceKey && (
                        p.cancelled ||
                            (p.delayAtCallMinutes > 0 && q.expectedKey < p.expectedKey &&
                                (q.scheduledKey > p.scheduledKey || p.expectedKey - q.expectedKey >= 2))
                        )
                }
                .minByOrNull { it.expectedKey }
                ?: return@mapNotNull null
            val label = if (p.cancelled) {
                "★ Usual · Cancelled — ${beating.expectedHhmm} running"
            } else {
                "★ Usual · Delayed past ${beating.expectedHhmm}"
            }
            OvertakeAnnotation(
                preferredServiceKey = p.serviceKey,
                preferredLabel = label,
                beatingServiceKey = beating.serviceKey,
            )
        }
    }
}
