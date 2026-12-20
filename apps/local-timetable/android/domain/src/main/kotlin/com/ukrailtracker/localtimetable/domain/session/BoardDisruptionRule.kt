package com.ukrailtracker.localtimetable.domain.session

import com.ukrailtracker.localtimetable.domain.model.BoardRowModel
import com.ukrailtracker.localtimetable.domain.model.RowStatus

object BoardDisruptionRule {

    fun from(crs: String, upcoming: List<BoardRowModel>): BoardDisruption {
        if (upcoming.isEmpty()) {
            return BoardDisruption(
                crs = crs,
                severity = DisruptionSeverity.Green,
                cancelledCount = 0,
                delayedCount = 0,
                maxDelayMinutes = 0,
            )
        }
        val cancelled = upcoming.count { isCancelled(it) }
        val delayedRows = upcoming.filter { isDelayed(it) }
        val delayed = delayedRows.size
        val maxDelay = delayedRows.maxOfOrNull { it.delayMinutes ?: 0 } ?: 0
        return BoardDisruption(
            crs = crs,
            severity = severityOf(cancelled, delayed, maxDelay, upcoming.size),
            cancelledCount = cancelled,
            delayedCount = delayed,
            maxDelayMinutes = maxDelay,
        )
    }

    private fun isCancelled(row: BoardRowModel): Boolean =
        row.isCancelled ||
            row.status == RowStatus.Cancelled ||
            row.status == RowStatus.Deactivated

    private fun isDelayed(row: BoardRowModel): Boolean =
        !isCancelled(row) &&
            row.status == RowStatus.Delayed &&
            (row.delayMinutes ?: 0) > 0

    private fun severityOf(
        cancelled: Int,
        delayed: Int,
        maxDelay: Int,
        upcomingCount: Int,
    ): DisruptionSeverity = when {
        cancelled > 0 -> DisruptionSeverity.Red
        maxDelay >= 15 -> DisruptionSeverity.Red
        delayed > 0 && delayed * 2 >= upcomingCount -> DisruptionSeverity.Red
        delayed > 0 -> DisruptionSeverity.Amber
        else -> DisruptionSeverity.Green
    }
}
