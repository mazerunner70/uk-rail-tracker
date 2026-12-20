package com.ukrailtracker.localtimetable.domain.session

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.board.BoardProjector
import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardFailure
import com.ukrailtracker.localtimetable.domain.model.BoardProjection
import com.ukrailtracker.localtimetable.domain.model.BoardRequest
import com.ukrailtracker.localtimetable.domain.model.BoardResult
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import com.ukrailtracker.localtimetable.domain.time.ServiceDayClock
import java.time.Duration
import java.time.ZonedDateTime

object BoardSession {

    fun reduce(state: BoardSessionState, event: BoardEvent): BoardStep = when (event) {
        is BoardEvent.Opened -> onOpened(event)
        is BoardEvent.RefreshRequested -> onRefresh(state, event.now)
        is BoardEvent.Tick -> onTick(state, event.now)
        is BoardEvent.BoardLoaded -> onBoardLoaded(state, event)
        is BoardEvent.OtherModeLoaded -> onOtherModeLoaded(state, event)
        is BoardEvent.ModeChanged -> onModeChanged(state, event)
        is BoardEvent.CallingPointsLoaded -> BoardStep(state, emptyList())
    }

    private fun onOpened(event: BoardEvent.Opened): BoardStep {
        val crs = event.crs.trim().uppercase()
        val requestId = 1
        val state = BoardSessionState.openDefaults(crs).copy(
            requestId = requestId,
            loadStartedAt = event.now,
        )
        return BoardStep(state, listOf(load(requestId, crs, BoardMode.Departures)))
    }

    private fun onRefresh(state: BoardSessionState, now: ZonedDateTime): BoardStep {
        if (inFlight(state)) return BoardStep(state, emptyList())
        val requestId = state.requestId + 1
        val load = if (state.hasGoodBoard) SessionLoad.Refreshing else SessionLoad.Loading
        val next = state.copy(
            requestId = requestId,
            otherModeRequestId = null,
            awaitingOtherMode = false,
            load = load,
            error = null,
            loadStartedAt = if (state.hasGoodBoard) state.loadStartedAt else now,
            stillLoading = false,
            freshnessSlot = if (state.hasGoodBoard) state.freshnessSlot else BoardSessionState.FRESHNESS_LOADING,
            pane = if (state.hasGoodBoard) state.pane else BoardPane.Loading,
        )
        return BoardStep(next, listOf(load(requestId, state.crs, state.mode)))
    }

    private fun onTick(state: BoardSessionState, now: ZonedDateTime): BoardStep {
        if (state.hasGoodBoard || state.load != SessionLoad.Loading || state.loadStartedAt == null) {
            return BoardStep(state, emptyList())
        }
        val elapsed = Duration.between(state.loadStartedAt, now)
        if (elapsed.seconds < 5) {
            return BoardStep(
                state.copy(
                    stillLoading = false,
                    freshnessSlot = BoardSessionState.FRESHNESS_LOADING,
                ),
                emptyList(),
            )
        }
        return BoardStep(
            state.copy(
                stillLoading = true,
                freshnessSlot = BoardSessionState.FRESHNESS_STILL_LOADING,
            ),
            emptyList(),
        )
    }

    private fun onBoardLoaded(state: BoardSessionState, event: BoardEvent.BoardLoaded): BoardStep {
        if (event.requestId != state.requestId || state.awaitingOtherMode) {
            return BoardStep(state, emptyList())
        }
        return when (val result = event.result) {
            is BoardResult.Success -> onActiveSuccess(state, result.answer, event.now)
            is BoardResult.Failure -> onActiveFailure(state, result.kind)
        }
    }

    private fun onActiveSuccess(
        state: BoardSessionState,
        answer: BoardAnswer,
        now: ZonedDateTime,
    ): BoardStep {
        val projection = project(answer, state.mode, now)
        if (projection.upcomingRows.isNotEmpty()) {
            return BoardStep(
                readyRows(state, projection),
                emptyList(),
            )
        }
        val otherMode = otherMode(state.mode)
        val otherId = state.requestId + 1
        val waiting = state.copy(
            projection = projection,
            hasGoodBoard = true,
            error = null,
            load = SessionLoad.Loading,
            pane = BoardPane.Loading,
            freshnessSlot = state.freshnessSlot ?: BoardSessionState.FRESHNESS_LOADING,
            awaitingOtherMode = true,
            otherModeRequestId = otherId,
            otherModeHasUpcoming = false,
        )
        return BoardStep(waiting, listOf(load(otherId, state.crs, otherMode)))
    }

    private fun onActiveFailure(state: BoardSessionState, kind: BoardFailure): BoardStep {
        if (state.hasGoodBoard) {
            return BoardStep(
                state.copy(
                    load = SessionLoad.Ready,
                    error = null,
                    awaitingOtherMode = false,
                    otherModeRequestId = null,
                    pane = paneForGoodBoard(state.projection),
                    freshnessSlot = null,
                    stillLoading = false,
                ),
                emptyList(),
            )
        }
        val notReady = isNotReady(kind)
        return BoardStep(
            state.copy(
                load = SessionLoad.Failed,
                error = if (notReady) SessionError.NotReady else SessionError.FirstLoad,
                pane = if (notReady) BoardPane.NotReady else BoardPane.FirstLoadError,
                freshnessSlot = null,
                stillLoading = false,
                awaitingOtherMode = false,
                otherModeRequestId = null,
            ),
            emptyList(),
        )
    }

    private fun onOtherModeLoaded(
        state: BoardSessionState,
        event: BoardEvent.OtherModeLoaded,
    ): BoardStep {
        if (!state.awaitingOtherMode || event.requestId != state.otherModeRequestId) {
            return BoardStep(state, emptyList())
        }
        val first = state.projection
        return when (val result = event.result) {
            is BoardResult.Failure -> {
                val mentionOther = false
                BoardStep(
                    state.copy(
                        load = SessionLoad.Ready,
                        error = null,
                        awaitingOtherMode = false,
                        otherModeRequestId = null,
                        otherModeHasUpcoming = mentionOther,
                        pane = BoardPane.NoMoreToday,
                        hasGoodBoard = true,
                        freshnessSlot = null,
                        stillLoading = false,
                    ),
                    emptyList(),
                )
            }
            is BoardResult.Success -> {
                val other = project(result.answer, otherMode(state.mode), event.now)
                val otherUpcoming = other.upcomingRows.isNotEmpty()
                val pane = if (provenEmpty(first) && provenEmpty(other)) {
                    BoardPane.NoData
                } else {
                    BoardPane.NoMoreToday
                }
                BoardStep(
                    state.copy(
                        load = SessionLoad.Ready,
                        error = null,
                        awaitingOtherMode = false,
                        otherModeRequestId = null,
                        otherModeHasUpcoming = otherUpcoming,
                        pane = pane,
                        hasGoodBoard = true,
                        freshnessSlot = null,
                        stillLoading = false,
                    ),
                    emptyList(),
                )
            }
        }
    }

    private fun onModeChanged(state: BoardSessionState, event: BoardEvent.ModeChanged): BoardStep {
        if (inFlight(state)) return BoardStep(state, emptyList())
        val requestId = state.requestId + 1
        val next = state.copy(
            mode = event.mode,
            requestId = requestId,
            otherModeRequestId = null,
            awaitingOtherMode = false,
            load = SessionLoad.Loading,
            error = null,
            projection = null,
            otherModeHasUpcoming = false,
            loadStartedAt = event.now,
            stillLoading = false,
            freshnessSlot = BoardSessionState.FRESHNESS_LOADING,
            pane = BoardPane.Loading,
        )
        return BoardStep(next, listOf(load(requestId, state.crs, event.mode)))
    }

    private fun readyRows(state: BoardSessionState, projection: BoardProjection): BoardSessionState =
        state.copy(
            projection = projection,
            load = SessionLoad.Ready,
            error = null,
            hasGoodBoard = true,
            pane = BoardPane.Rows,
            freshnessSlot = null,
            stillLoading = false,
            awaitingOtherMode = false,
            otherModeRequestId = null,
            otherModeHasUpcoming = false,
        )

    private fun paneForGoodBoard(projection: BoardProjection?): BoardPane =
        if (projection != null && projection.upcomingRows.isNotEmpty()) {
            BoardPane.Rows
        } else {
            BoardPane.NoMoreToday
        }

    private fun project(answer: BoardAnswer, mode: BoardMode, now: ZonedDateTime): BoardProjection {
        val clock: ServiceDayClock = LondonServiceDayClock { now }
        val cutover = LondonServiceDayClock.validCutover(answer.cutover)
        return BoardProjector.project(answer, mode, clock.nowKey(cutover))
    }

    private fun load(requestId: Int, crs: String, mode: BoardMode): BoardEffect.LoadBoard =
        BoardEffect.LoadBoard(requestId, BoardRequest(crs = crs, mode = mode))

    private fun inFlight(state: BoardSessionState): Boolean =
        state.load == SessionLoad.Loading ||
            state.load == SessionLoad.Refreshing ||
            state.awaitingOtherMode

    private fun otherMode(mode: BoardMode): BoardMode =
        if (mode == BoardMode.Departures) BoardMode.Arrivals else BoardMode.Departures

    private fun provenEmpty(projection: BoardProjection?): Boolean {
        if (projection == null) return false
        if (projection.rows.isNotEmpty()) return false
        if (projection.earlierCount > 0) return false
        if (projection.hasMoreBefore || projection.hasMoreAfter) return false
        return true
    }

    private fun isNotReady(kind: BoardFailure): Boolean = when (kind) {
        BoardFailure.Missing,
        BoardFailure.Deleted,
        BoardFailure.Locked,
        BoardFailure.OlderSchema,
        -> true
        else -> false
    }
}
