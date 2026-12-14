package com.ukrailtracker.localtimetable.domain.usecase

import com.ukrailtracker.localtimetable.domain.model.Departure
import com.ukrailtracker.localtimetable.domain.model.DepartureBoard
import com.ukrailtracker.localtimetable.domain.model.DisruptionSeverity
import com.ukrailtracker.localtimetable.domain.model.DisruptionSummary
import com.ukrailtracker.localtimetable.domain.model.TrainStatus

/**
 * Derives a green / amber / red disruption summary from an ArrDep board.
 *
 * Thresholds (v1, board-only):
 * - Red: any cancellation, or max delay ≥ 15 min, or ≥ half of services delayed
 * - Amber: any delay
 * - Green: otherwise
 */
object DeriveBoardDisruption {

    fun from(board: DepartureBoard): DisruptionSummary =
        fromDepartures(board.departures)

    fun fromDepartures(departures: List<Departure>): DisruptionSummary {
        if (departures.isEmpty()) return emptyBoardSummary()

        val cancelled = departures.filter { it.status == TrainStatus.Cancelled }
        val delayed = departures.filter {
            it.status == TrainStatus.Delayed && (it.delayMinutes ?: 0) > 0
        }
        val maxDelay = delayed.maxOfOrNull { it.delayMinutes ?: 0 } ?: 0
        val affected = (cancelled + delayed)
            .map { it.operatorName.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        val severity = severityOf(cancelled.size, delayed.size, maxDelay, departures.size)
        return DisruptionSummary(
            severity = severity,
            headline = headlineFor(severity, cancelled.size, delayed.size, maxDelay),
            detail = detailFor(departures.size, cancelled.size, delayed.size, maxDelay, affected),
            affectedOperators = affected,
            cancelledCount = cancelled.size,
            delayedCount = delayed.size,
            maxDelayMinutes = maxDelay,
        )
    }

    private fun emptyBoardSummary() = DisruptionSummary(
        severity = DisruptionSeverity.Green,
        headline = "No services in the current window",
        detail = "Nothing scheduled on this board right now.",
        affectedOperators = emptyList(),
        cancelledCount = 0,
        delayedCount = 0,
        maxDelayMinutes = 0,
    )

    private fun severityOf(
        cancelled: Int,
        delayed: Int,
        maxDelay: Int,
        total: Int,
    ): DisruptionSeverity = when {
        cancelled > 0 -> DisruptionSeverity.Red
        maxDelay >= 15 -> DisruptionSeverity.Red
        delayed > 0 && delayed * 2 >= total -> DisruptionSeverity.Red
        delayed > 0 -> DisruptionSeverity.Amber
        else -> DisruptionSeverity.Green
    }

    private fun headlineFor(
        severity: DisruptionSeverity,
        cancelled: Int,
        delayed: Int,
        maxDelay: Int,
    ): String = when (severity) {
        DisruptionSeverity.Green -> "Good service"
        DisruptionSeverity.Amber ->
            if (maxDelay > 0) "Delays of up to $maxDelay min" else "Minor delays"
        DisruptionSeverity.Red -> when {
            cancelled > 0 && delayed > 0 -> "$cancelled cancelled · delays up to $maxDelay min"
            cancelled > 0 -> "$cancelled cancelled"
            else -> "Significant delays (up to $maxDelay min)"
        }
    }

    private fun detailFor(
        total: Int,
        cancelled: Int,
        delayed: Int,
        maxDelay: Int,
        affected: List<String>,
    ): String = buildString {
        append("$total services on the live board")
        if (cancelled > 0) append(". $cancelled cancelled")
        if (delayed > 0) {
            append(". $delayed delayed")
            if (maxDelay > 0) append(" (max +$maxDelay min)")
        }
        if (affected.isNotEmpty()) append(". Operators: ${affected.joinToString(", ")}")
        append('.')
    }
}
