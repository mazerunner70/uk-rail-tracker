package com.ukrailtracker.localtimetable.ui.nearby

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.board.BoardProjector
import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardRowModel
import com.ukrailtracker.localtimetable.domain.model.RowStatus
import com.ukrailtracker.localtimetable.domain.model.Station
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import com.ukrailtracker.localtimetable.ui.station.BoardRowMapper
import java.time.ZonedDateTime

object NearbyPeekCopy {
    const val YOU_ARE_HERE = "You're here"
    const val YOU_ARE_HERE_NAME = "You're here"
    const val PEEK_NAME_PREFIX = "Next departure: "

    fun firstUpcomingNonCancelled(
        answer: BoardAnswer,
        now: ZonedDateTime,
    ): BoardRowModel? {
        val cutover = LondonServiceDayClock.validCutover(answer.cutover)
        val clock = LondonServiceDayClock { now }
        val projection = BoardProjector.project(
            answer,
            BoardMode.Departures,
            clock.nowKey(cutover),
        )
        return projection.upcomingRows.firstOrNull { row ->
            !row.isCancelled &&
                row.status != RowStatus.Cancelled &&
                row.status != RowStatus.Deactivated
        }
    }

    fun line(
        row: BoardRowModel,
        stationsByCrs: Map<String, Station>,
    ): String {
        val time = BoardRowMapper.clockLabel(row.scheduledHhmm)
        val dest = BoardRowMapper.placeName(row.destCrs, stationsByCrs)
        val delay = when {
            row.status == RowStatus.Delayed && (row.delayMinutes ?: 0) >= 1 ->
                "+${row.delayMinutes}"
            else -> null
        }
        val platform = row.platformDisplay
            .takeIf { it.isNotBlank() && it != BoardRowModel.PLATFORM_DASH }
        return listOfNotNull(time, delay, dest, platform).joinToString(" · ")
    }

    fun accessibleName(line: String): String = "$PEEK_NAME_PREFIX$line"
}
