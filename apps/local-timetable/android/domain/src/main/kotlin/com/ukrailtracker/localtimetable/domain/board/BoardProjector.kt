package com.ukrailtracker.localtimetable.domain.board

import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardProjection
import com.ukrailtracker.localtimetable.domain.model.BoardRowModel
import com.ukrailtracker.localtimetable.domain.model.BoardStopTimes
import com.ukrailtracker.localtimetable.domain.model.BoardTrain
import com.ukrailtracker.localtimetable.domain.model.EmptyState
import com.ukrailtracker.localtimetable.domain.model.RowSection
import com.ukrailtracker.localtimetable.domain.model.RowStatus
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import java.time.ZonedDateTime

object BoardProjector {

    private val keys = LondonServiceDayClock {
        ZonedDateTime.of(2000, 1, 1, 0, 0, 0, 0, LondonServiceDayClock.LONDON)
    }

    fun project(answer: BoardAnswer, mode: BoardMode, nowKey: Int): BoardProjection {
        val cutover = LondonServiceDayClock.validCutover(answer.cutover)
        val serviceDate = answer.serviceDate.ifBlank { answer.calendarDate }
        val rows = answer.trains
            .mapNotNull { train -> toRow(train, mode, nowKey, cutover, serviceDate) }
            .sortedWith(displayOrder(mode, cutover))
        val upcomingRows = rows.filter { it.upcoming }
        val earlierRows = rows.filter { !it.upcoming }
        return BoardProjection(
            rows = rows,
            upcomingRows = upcomingRows,
            earlierRows = earlierRows,
            emptyState = emptyState(answer, upcomingRows),
            otherModeHasUpcoming = otherModeHasUpcoming(answer, mode, nowKey),
            serviceDate = serviceDate,
            cutover = cutover,
            hasMoreBefore = answer.hasMoreBefore,
            hasMoreAfter = answer.hasMoreAfter,
            earlierCount = answer.earlierCount,
            appliedLimit = answer.appliedLimit,
            ceilingCut = answer.ceilingCut,
        )
    }

    private fun otherModeHasUpcoming(answer: BoardAnswer, mode: BoardMode, nowKey: Int): Boolean {
        val other = if (mode == BoardMode.Departures) BoardMode.Arrivals else BoardMode.Departures
        val cutover = LondonServiceDayClock.validCutover(answer.cutover)
        val serviceDate = answer.serviceDate.ifBlank { answer.calendarDate }
        return answer.trains.any { train ->
            val row = toRow(train, other, nowKey, cutover, serviceDate)
            row != null && row.upcoming
        }
    }

    private fun emptyState(answer: BoardAnswer, upcomingRows: List<BoardRowModel>): EmptyState? {
        if (upcomingRows.isNotEmpty()) return null
        if (answer.trains.isEmpty() && !answer.toCrs.isNullOrBlank()) return EmptyState.NoMatch
        if (answer.trains.isEmpty()) return EmptyState.NoData
        return EmptyState.NoMoreToday
    }

    private fun toRow(
        train: BoardTrain,
        mode: BoardMode,
        nowKey: Int,
        cutover: String,
        serviceDate: String,
    ): BoardRowModel? {
        val cancelled = isCancelled(train)
        val times = modeTimes(train.board, mode)
        if (!cancelled && times.scheduled == null && times.expected == null) return null
        val scheduledHhmm = times.scheduled ?: times.expected ?: validHhmm(train.boardTime) ?: "0000"
        val expectedHhmm = times.expected
        val delay = LondonServiceDayClock.delayAtCall(scheduledHhmm, expectedHhmm)
        val effectiveKey = keys.effectiveKey(scheduledHhmm, expectedHhmm, cutover)
        val upcoming = LondonServiceDayClock.isUpcoming(effectiveKey, nowKey)
        val platform = effectivePlatform(train.board)
        val identity = train.serviceGuid?.takeIf { it.isNotBlank() } ?: train.trainUid
        return BoardRowModel(
            key = "$identity:${train.callIndex}",
            serviceGuid = train.serviceGuid?.takeIf { it.isNotBlank() },
            trainUid = train.trainUid,
            callIndex = train.callIndex,
            runDate = train.runDate.ifBlank { serviceDate },
            scheduledHhmm = scheduledHhmm,
            expectedHhmm = expectedHhmm,
            effectiveKey = effectiveKey,
            originCrs = train.originCrs.trim(),
            destCrs = train.destCrs.trim(),
            platform = platform,
            platformDisplay = platform ?: BoardRowModel.PLATFORM_DASH,
            status = rowStatus(train, expectedHhmm, delay),
            delayMinutes = if (delay >= 1) delay else null,
            wireDelayMinutes = train.delayMinutes,
            callingHint = train.nextCalls.map { it.crs }.take(3),
            isCancelled = cancelled,
            upcoming = upcoming,
            section = if (upcoming) RowSection.Upcoming else RowSection.Earlier,
            mode = mode,
        )
    }

    private fun modeTimes(board: BoardStopTimes, mode: BoardMode): ModeTimes {
        val scheduled = when (mode) {
            BoardMode.Departures -> validHhmm(board.publicDep)
            BoardMode.Arrivals -> validHhmm(board.publicArr)
        }
        val expected = when (mode) {
            BoardMode.Departures -> validHhmm(board.forecastDep)
            BoardMode.Arrivals -> validHhmm(board.forecastArr)
        }
        return ModeTimes(scheduled, expected)
    }

    private fun rowStatus(train: BoardTrain, expectedHhmm: String?, delay: Int): RowStatus {
        if (train.statusLabel == StatusLabel.Cancelled || !train.cancellationLabel.isNullOrBlank()) {
            return RowStatus.Cancelled
        }
        if (train.statusLabel == StatusLabel.Deactivated) return RowStatus.Deactivated
        if (expectedHhmm == null) return RowStatus.Scheduled
        if (delay >= 1) return RowStatus.Delayed
        return RowStatus.OnTime
    }

    private fun isCancelled(train: BoardTrain): Boolean =
        train.statusLabel == StatusLabel.Cancelled ||
            train.statusLabel == StatusLabel.Deactivated ||
            !train.cancellationLabel.isNullOrBlank()

    private fun effectivePlatform(board: BoardStopTimes): String? {
        if (board.platformSuppressed) return null
        val trimmed = board.platform?.trim().orEmpty()
        return trimmed.ifBlank { null }
    }

    private fun validHhmm(value: String?): String? {
        val trimmed = value?.trim().orEmpty()
        return if (LondonServiceDayClock.minutesOf(trimmed) != null) trimmed else null
    }

    private fun displayOrder(mode: BoardMode, cutover: String): Comparator<BoardRowModel> =
        compareBy<BoardRowModel> { keys.serviceDayKey(it.scheduledHhmm, cutover) }
            .thenBy { placeCrs(it, mode) }
            .thenBy(nullsLast()) { it.platform }
            .thenBy { it.key }

    private fun placeCrs(row: BoardRowModel, mode: BoardMode): String =
        if (mode == BoardMode.Departures) row.destCrs else row.originCrs

    private data class ModeTimes(val scheduled: String?, val expected: String?)
}
