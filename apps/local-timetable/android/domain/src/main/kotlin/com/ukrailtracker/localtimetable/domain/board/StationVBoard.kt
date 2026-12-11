package com.ukrailtracker.localtimetable.domain.board

import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardStopTimes
import com.ukrailtracker.localtimetable.domain.model.BoardTrain
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import com.ukrailtracker.localtimetable.domain.route.RouteTrack

/** FE `BoardMode` — departures vs arrivals on the route LED board. */
enum class BoardMode {
    Departures,
    Arrivals,
}

const val VBOARD_ROW_LIMIT = 4

/**
 * Compact LED row from `GET /board` (FE `StationBoardRow`).
 * [placeCrs] is destination for departures, origin for arrivals.
 */
data class StationVBoardRow(
    val serviceGuid: String?,
    val placeCrs: String,
    val scheduledTimeLabel: String,
    val expectedLabel: String,
    val platform: String?,
    val status: StatusLabel,
    /** Digits-only HHMM used for sort / upcoming filter. */
    val sortHhmm: String,
)

/** Digits-only HHMM from a public/forecast time string (FE `hhmm4`). */
fun hhmm4(value: String?): String? {
    if (value.isNullOrBlank()) return null
    val digits = value.filter { it in '0'..'9' }
    return if (digits.length >= 4) digits.take(4) else null
}

/** Format digits HHMM (or HH:MM) as HH:MM for the LED board. */
fun boardClockLabel(value: String?): String {
    val digits = hhmm4(value) ?: return "—"
    return "${digits.take(2)}:${digits.drop(2)}"
}

/** True when sort time is still upcoming relative to London now (overnight wrap ±12h). */
fun isUpcomingHhmm(sortHhmm: String, nowHhmm: String): Boolean {
    val scheduled = minutesOf(sortHhmm) ?: return false
    val now = minutesOf(nowHhmm) ?: return false
    var delta = scheduled - now
    if (delta > 12 * 60) delta -= 24 * 60
    if (delta < -12 * 60) delta += 24 * 60
    return delta >= 0
}

/**
 * CRS for the route LED board: station track, else train next/reached
 * (FE `boardCrsForTrack`).
 */
fun boardCrsForTrack(
    track: RouteTrack,
    nextCrs: String? = null,
    reachedCrs: String? = null,
): String? = when (track) {
    is RouteTrack.Station -> track.crs.trim().uppercase().ifBlank { null }
    is RouteTrack.Train -> {
        val next = nextCrs?.trim()?.uppercase()?.ifBlank { null }
        if (next != null) next
        else reachedCrs?.trim()?.uppercase()?.ifBlank { null }
    }
}

/**
 * Project GET /board into compact LED rows for departures or arrivals.
 * Arrivals reuse the same payload (arr times + origin); no server mode param.
 */
fun projectStationVBoard(
    answer: BoardAnswer,
    mode: BoardMode,
    nowHhmm: String,
    limit: Int = VBOARD_ROW_LIMIT,
): List<StationVBoardRow> {
    val cap = limit.coerceAtLeast(0)
    val nowMins = minutesOf(nowHhmm) ?: 0
    return answer.trains
        .mapNotNull { toVBoardRow(it, mode) }
        .filter { isUpcomingHhmm(it.sortHhmm, nowHhmm) }
        .sortedBy { row ->
            val am = minutesOf(row.sortHhmm) ?: 0
            ((am - nowMins) + 24 * 60) % (24 * 60)
        }
        .take(cap)
}

private fun toVBoardRow(train: BoardTrain, mode: BoardMode): StationVBoardRow? {
    val sortHhmm = scheduledHhmm(train.board, mode) ?: return null
    val placeCrs = when (mode) {
        BoardMode.Departures -> train.destCrs.trim().uppercase()
        BoardMode.Arrivals -> train.originCrs.trim().uppercase()
    }
    if (placeCrs.isBlank()) return null
    val scheduledTimeLabel = boardClockLabel(sortHhmm)
    return StationVBoardRow(
        serviceGuid = train.serviceGuid?.trim()?.takeIf { it.isNotEmpty() },
        placeCrs = placeCrs,
        scheduledTimeLabel = scheduledTimeLabel,
        expectedLabel = expectedLabel(train.board, train.statusLabel, mode, scheduledTimeLabel),
        platform = effectivePlatform(train.board),
        status = train.statusLabel,
        sortHhmm = sortHhmm,
    )
}

private fun scheduledHhmm(board: BoardStopTimes, mode: BoardMode): String? {
    val raw = when (mode) {
        BoardMode.Departures -> firstNonBlank(board.publicDep, board.dep, board.publicArr, board.arr)
        BoardMode.Arrivals -> firstNonBlank(board.publicArr, board.arr, board.publicDep, board.dep)
    }
    return hhmm4(raw)
}

private fun expectedLabel(
    board: BoardStopTimes,
    status: StatusLabel,
    mode: BoardMode,
    scheduledFallback: String,
): String {
    if (status == StatusLabel.Cancelled || status == StatusLabel.Deactivated) {
        return "Cancelled"
    }
    val forecast = when (mode) {
        BoardMode.Departures -> firstNonBlank(board.forecastDep, board.forecastArr)
        BoardMode.Arrivals -> firstNonBlank(board.forecastArr, board.forecastDep)
    }
    if (forecast != null) {
        val clock = boardClockLabel(forecast)
        return if (clock == "—") scheduledFallback else clock
    }
    if (status == StatusLabel.Delayed) return "Delayed"
    return "On time"
}

private fun effectivePlatform(board: BoardStopTimes): String? =
    when {
        board.platformSuppressed -> null
        board.platform.isNullOrBlank() -> null
        else -> board.platform.trim()
    }

private fun firstNonBlank(vararg values: String?): String? =
    values.firstOrNull { !it.isNullOrBlank() }?.trim()

private fun minutesOf(hhmm: String): Int? {
    if (!hhmm.matches(Regex("^\\d{4}$"))) return null
    val hours = hhmm.take(2).toInt()
    val mins = hhmm.drop(2).toInt()
    if (hours > 23 || mins > 59) return null
    return hours * 60 + mins
}
