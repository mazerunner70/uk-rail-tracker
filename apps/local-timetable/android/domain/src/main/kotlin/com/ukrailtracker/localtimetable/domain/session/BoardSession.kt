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
        is BoardEvent.CacheHit -> onCacheHit(state, event)
        is BoardEvent.CacheMiss -> onCacheMiss(state, event.now)
        is BoardEvent.ScreenStarted -> BoardStep(
            state.copy(screenStarted = true, lastPollAt = event.now),
            emptyList(),
        )
        is BoardEvent.ScreenStopped -> BoardStep(
            state.copy(screenStarted = false),
            emptyList(),
        )
        BoardEvent.ChipDismissed -> BoardStep(
            state.copy(chipVisible = false, disruptionSlot = state.disruptionSlot),
            emptyList(),
        )
    }

    private fun onOpened(event: BoardEvent.Opened): BoardStep {
        val crs = event.crs.trim().uppercase()
        val clock: ServiceDayClock = LondonServiceDayClock { event.now }
        val serviceDate = clock.serviceDate(LondonServiceDayClock.DEFAULT_CUTOVER)
        val state = BoardSessionState.openDefaults(crs).copy(
            loadStartedAt = event.now,
        )
        return BoardStep(state, listOf(BoardEffect.ReadCache(crs, serviceDate)))
    }

    private fun onCacheMiss(state: BoardSessionState, now: ZonedDateTime): BoardStep {
        val requestId = 1
        val next = state.copy(
            requestId = requestId,
            load = SessionLoad.Loading,
            pane = BoardPane.Loading,
            freshnessSlot = BoardSessionState.FRESHNESS_LOADING,
            loadStartedAt = state.loadStartedAt ?: now,
            fromCache = false,
        )
        return BoardStep(next, listOf(load(requestId, state.crs, state.mode)))
    }

    private fun onCacheHit(state: BoardSessionState, event: BoardEvent.CacheHit): BoardStep {
        val painted = applyAnswer(
            state = state,
            answer = event.entry.answer,
            now = event.now,
            fromCache = true,
            receivedAt = event.entry.fetchedAt,
            writeCache = false,
        )
        val requestId = 1
        val withLoad = painted.state.copy(
            requestId = requestId,
            load = SessionLoad.Refreshing,
            loadStartedAt = event.now,
        )
        val effects = mutableListOf<BoardEffect>(
            load(requestId, state.crs, state.mode),
            BoardEffect.TouchCache(state.crs, event.now),
        )
        if (painted.state.awaitingOtherMode) {
            effects += painted.effects
        }
        return BoardStep(withLoad, effects)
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
            lastPollAt = now,
        )
        return BoardStep(next, listOf(load(requestId, state.crs, state.mode)))
    }

    private fun onTick(state: BoardSessionState, now: ZonedDateTime): BoardStep {
        if (state.hasGoodBoard && state.lastGoodAnswer != null && state.receivedAt != null) {
            return BoardStep(reproject(state, now), emptyList())
        }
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
        if (event.requestId != state.requestId) {
            return BoardStep(state, emptyList())
        }
        return when (val result = event.result) {
            is BoardResult.Success -> onActiveSuccess(state, result.answer, event.now)
            is BoardResult.Failure -> onActiveFailure(state, result.kind, event.now)
        }
    }

    private fun onActiveSuccess(
        state: BoardSessionState,
        answer: BoardAnswer,
        now: ZonedDateTime,
    ): BoardStep = applyAnswer(
        state = state,
        answer = answer,
        now = now,
        fromCache = false,
        receivedAt = now,
        writeCache = isDefaultView(state),
    )

    private fun onActiveFailure(
        state: BoardSessionState,
        kind: BoardFailure,
        now: ZonedDateTime,
    ): BoardStep {
        if (state.hasGoodBoard && state.lastGoodAnswer != null && state.receivedAt != null) {
            val kept = reproject(
                state.copy(
                    load = SessionLoad.Ready,
                    error = null,
                    awaitingOtherMode = false,
                    otherModeRequestId = null,
                    fromCache = false,
                    lastRefreshFailed = true,
                    freshnessSlot = null,
                    stillLoading = false,
                ),
                now,
            )
            return BoardStep(kept, emptyList())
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
                freshness = null,
                disruption = null,
                chipVisible = false,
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
        val decorated = when (val result = event.result) {
            is BoardResult.Failure -> {
                state.copy(
                    load = SessionLoad.Ready,
                    error = null,
                    awaitingOtherMode = false,
                    otherModeRequestId = null,
                    otherModeHasUpcoming = false,
                    pane = BoardPane.NoMoreToday,
                    hasGoodBoard = true,
                    freshnessSlot = null,
                    stillLoading = false,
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
                )
            }
        }
        return BoardStep(withFreshnessAndChip(decorated, event.now), emptyList())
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
            lastGoodAnswer = null,
            receivedAt = null,
            fromCache = false,
            lastRefreshFailed = false,
            freshness = null,
            disruption = null,
            chipVisible = false,
            hasGoodBoard = false,
        )
        return BoardStep(next, listOf(load(requestId, state.crs, event.mode)))
    }

    private fun applyAnswer(
        state: BoardSessionState,
        answer: BoardAnswer,
        now: ZonedDateTime,
        fromCache: Boolean,
        receivedAt: ZonedDateTime,
        writeCache: Boolean,
    ): BoardStep {
        val projection = project(answer, state.mode, now)
        val base = state.copy(
            lastGoodAnswer = answer,
            receivedAt = receivedAt,
            fromCache = fromCache,
            lastRefreshFailed = false,
            projection = projection,
            hasGoodBoard = true,
            error = null,
            stillLoading = false,
            freshnessSlot = null,
        )
        if (projection.upcomingRows.isNotEmpty()) {
            val ready = withFreshnessAndChip(
                base.copy(
                    load = if (fromCache) SessionLoad.Refreshing else SessionLoad.Ready,
                    pane = BoardPane.Rows,
                    awaitingOtherMode = false,
                    otherModeRequestId = null,
                    otherModeHasUpcoming = false,
                ),
                now,
            )
            val effects = if (writeCache) listOf(write(state, answer, now)) else emptyList()
            return BoardStep(ready, effects)
        }
        val otherMode = otherMode(state.mode)
        val otherId = (if (state.requestId == 0) 1 else state.requestId) + 1
        val waiting = withFreshnessAndChip(
            base.copy(
                load = SessionLoad.Loading,
                pane = BoardPane.Loading,
                awaitingOtherMode = true,
                otherModeRequestId = otherId,
                otherModeHasUpcoming = false,
            ),
            now,
        )
        val effects = mutableListOf<BoardEffect>(load(otherId, state.crs, otherMode))
        if (writeCache) effects += write(state, answer, now)
        return BoardStep(waiting, effects)
    }

    private fun reproject(state: BoardSessionState, now: ZonedDateTime): BoardSessionState {
        val answer = state.lastGoodAnswer ?: return state
        val projection = project(answer, state.mode, now)
        val pane = when {
            projection.upcomingRows.isNotEmpty() -> BoardPane.Rows
            state.pane == BoardPane.NoData -> BoardPane.NoData
            state.awaitingOtherMode -> state.pane
            else -> BoardPane.NoMoreToday
        }
        return withFreshnessAndChip(
            state.copy(
                projection = projection,
                pane = pane,
                hasGoodBoard = true,
            ),
            now,
        )
    }

    private fun withFreshnessAndChip(
        state: BoardSessionState,
        now: ZonedDateTime,
    ): BoardSessionState {
        val receivedAt = state.receivedAt ?: return state.copy(freshness = null)
        val freshness = BoardFreshnessPolicy.choose(
            fromCacheAwaitingLive = state.fromCache,
            lastRefreshFailed = state.lastRefreshFailed,
            receivedAt = receivedAt,
            now = now,
            previousState = state.freshness?.state,
        )
        val upcoming = state.projection?.upcomingRows.orEmpty()
        val disruption = BoardDisruptionRule.from(state.crs, upcoming)
        val dismissed = state.disruption != null &&
            !state.chipVisible &&
            state.disruption.severity != DisruptionSeverity.Green
        val showChip = disruption.severity != DisruptionSeverity.Green && !dismissed
        val hidePill = state.pane == BoardPane.NoData ||
            ((state.pane == BoardPane.FirstLoadError || state.pane == BoardPane.NotReady) && !state.hasGoodBoard)
        return state.copy(
            freshness = if (hidePill) null else freshness,
            disruption = disruption,
            chipVisible = showChip,
            disruptionSlot = showChip,
            freshnessSlot = if (hidePill) null else state.freshnessSlot,
        )
    }

    private fun write(
        state: BoardSessionState,
        answer: BoardAnswer,
        now: ZonedDateTime,
    ): BoardEffect.WriteCache {
        val serviceDate = answer.serviceDate.ifBlank { answer.calendarDate }
        return BoardEffect.WriteCache(state.crs, serviceDate, answer, now)
    }

    private fun isDefaultView(state: BoardSessionState): Boolean =
        state.mode == BoardMode.Departures && state.filter == BoardSessionState.FILTER_ALL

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
