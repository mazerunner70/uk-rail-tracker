package com.ukrailtracker.localtimetable.domain.board

import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardStopTimes
import com.ukrailtracker.localtimetable.domain.model.BoardTrain
import com.ukrailtracker.localtimetable.domain.model.StatusLabel

/**
 * Pure projection of MCA/Kafka [BoardAnswer] into commute-facing board rows.
 * Platform is null when suppressed or unset ("Platform —" in UI).
 */
object StationBoardProjector {

    data class BoardRow(
        val serviceGuid: String?,
        val destinationCrs: String,
        val scheduledTimeLabel: String,
        val expectedLabel: String,
        val platform: String?,
        val status: StatusLabel,
        val delayMinutes: Int?,
        val problem: Boolean,
        val cancellationLabel: String?,
        val operatorName: String = OPERATOR_LM,
    )

    data class ProjectedBoard(
        val crs: String,
        val toCrs: String?,
        val calendarDate: String,
        val rows: List<BoardRow>,
    )

    fun project(answer: BoardAnswer, limit: Int = Int.MAX_VALUE): ProjectedBoard {
        val rows = answer.trains
            .asSequence()
            .map { it.toRow() }
            .take(limit.coerceAtLeast(0))
            .toList()
        return ProjectedBoard(
            crs = answer.crs.uppercase(),
            toCrs = answer.toCrs?.uppercase(),
            calendarDate = answer.calendarDate,
            rows = rows,
        )
    }

    fun BoardTrain.toRow(): BoardRow {
        val scheduled = board.scheduledDepartureLabel()
        val expected = board.expectedDepartureLabel(statusLabel, scheduled)
        return BoardRow(
            serviceGuid = serviceGuid?.takeIf { it.isNotBlank() },
            destinationCrs = destCrs.uppercase(),
            scheduledTimeLabel = scheduled,
            expectedLabel = expected,
            platform = board.effectivePlatform(),
            status = statusLabel,
            delayMinutes = delayMinutes,
            problem = problem,
            cancellationLabel = cancellationLabel,
        )
    }

    fun BoardStopTimes.effectivePlatform(): String? =
        when {
            platformSuppressed -> null
            platform.isNullOrBlank() -> null
            else -> platform.trim()
        }

    fun BoardStopTimes.scheduledDepartureLabel(): String =
        firstNonBlank(publicDep, dep, publicArr, arr) ?: "—"

    fun BoardStopTimes.expectedDepartureLabel(
        status: StatusLabel,
        scheduledFallback: String,
    ): String {
        if (status == StatusLabel.Cancelled || status == StatusLabel.Deactivated) {
            return "Cancelled"
        }
        val forecast = firstNonBlank(forecastDep, forecastArr)
        return when {
            forecast != null -> forecast
            status == StatusLabel.Delayed -> "Delayed"
            else -> "On time"
        }.ifBlank { scheduledFallback }
    }

    private fun firstNonBlank(vararg values: String?): String? =
        values.firstOrNull { !it.isNullOrBlank() }?.trim()

    const val OPERATOR_LM = "West Midlands Trains"
}
