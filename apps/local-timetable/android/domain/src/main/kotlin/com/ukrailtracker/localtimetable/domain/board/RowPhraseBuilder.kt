package com.ukrailtracker.localtimetable.domain.board

import com.ukrailtracker.localtimetable.domain.model.BoardRowModel
import com.ukrailtracker.localtimetable.domain.model.RowStatus

object RowPhraseBuilder {

    fun phrase(row: BoardRowModel, placeName: String): String {
        val time = clockLabel(row.scheduledHhmm)
        val place = placeName.trim().ifBlank { fallbackCrs(row) }
        val direction = if (row.mode == BoardMode.Arrivals) "from" else "to"
        val head = "$time $direction $place"
        if (row.isCancelled || row.status == RowStatus.Cancelled || row.status == RowStatus.Deactivated) {
            return "$head, cancelled"
        }
        val platform = platformFragment(row)
        val status = statusFragment(row)
        return "$head, $platform, $status"
    }

    private fun platformFragment(row: BoardRowModel): String {
        val platform = row.platform?.trim().orEmpty()
        return if (platform.isEmpty()) "platform not known" else "platform $platform"
    }

    private fun statusFragment(row: BoardRowModel): String = when (row.status) {
        RowStatus.OnTime -> "on time"
        RowStatus.Scheduled -> "scheduled"
        RowStatus.Delayed -> delayFragment(row.delayMinutes ?: 0)
        RowStatus.Cancelled, RowStatus.Deactivated -> "cancelled"
    }

    private fun delayFragment(minutes: Int): String {
        val count = if (minutes < 1) 1 else minutes
        return if (count == 1) "one minute late" else "$count minutes late".let { raw ->
            if (count == 2) "two minutes late" else raw
        }
    }

    private fun clockLabel(hhmm: String): String {
        val digits = hhmm.filter { it in '0'..'9' }.padStart(4, '0').takeLast(4)
        return "${digits.take(2)}:${digits.drop(2)}"
    }

    private fun fallbackCrs(row: BoardRowModel): String =
        if (row.mode == BoardMode.Arrivals) row.originCrs else row.destCrs
}
