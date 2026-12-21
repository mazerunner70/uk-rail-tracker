package com.ukrailtracker.localtimetable.domain.session

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.board.BoardPagePlanner
import com.ukrailtracker.localtimetable.domain.board.BoardProjector
import com.ukrailtracker.localtimetable.domain.board.MergeOutcome
import com.ukrailtracker.localtimetable.domain.board.PlannerInput
import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardFailure
import com.ukrailtracker.localtimetable.domain.model.BoardProjection
import com.ukrailtracker.localtimetable.domain.model.BoardRequest
import com.ukrailtracker.localtimetable.domain.model.BoardResult
import com.ukrailtracker.localtimetable.domain.model.BoardTrain
import com.ukrailtracker.localtimetable.domain.model.CallingPointsResult
import com.ukrailtracker.localtimetable.domain.model.RowStatus
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import com.ukrailtracker.localtimetable.domain.time.ServiceDayClock
import java.time.Duration
import java.time.ZonedDateTime

object BoardSession {

    const val PIN_HINT = "Pin a station with the star to use this"
    const val FIVE_PINS_NOTE = "Showing trains toward your 5 latest pins"

    fun reduce(state: BoardSessionState, event: BoardEvent): BoardStep = when (event) {
        is BoardEvent.Opened -> onOpened(event)
        is BoardEvent.RefreshRequested -> onRefresh(state, event.now)
        is BoardEvent.Tick -> onTick(state, event.now)
        is BoardEvent.BoardLoaded -> onBoardLoaded(state, event)
        is BoardEvent.OtherModeLoaded -> onOtherModeLoaded(state, event)
        is BoardEvent.ModeChanged -> onModeChanged(state, event)
        is BoardEvent.CallingPointsLoaded -> onCallingPointsLoaded(state, event)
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
        is BoardEvent.FilterChanged -> onFilterChanged(state, event)
        is BoardEvent.CallingAtTapped -> onCallingAtTapped(state)
        is BoardEvent.CallingAtPicked -> onCallingAtPicked(state, event)
        BoardEvent.CallingAtCleared -> onCallingAtCleared(state)
        is BoardEvent.ShowMore -> onShowMore(state, event.now)
        is BoardEvent.StripToggled -> onStripToggled(state, event.now)
        is BoardEvent.ShowEarlier -> onShowEarlier(state, event.now)
        is BoardEvent.PinToggled -> onPinToggled(state)
        is BoardEvent.FavouritesChanged -> onFavouritesChanged(state, event.ordered, event.now)
        is BoardEvent.RowToggled -> onRowToggled(state, event)
        is BoardEvent.CallingPointsRetry -> onCallingPointsRetry(state, event)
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
        val next = state.copy(
            load = SessionLoad.Loading,
            pane = BoardPane.Loading,
            freshnessSlot = BoardSessionState.FRESHNESS_LOADING,
            loadStartedAt = state.loadStartedAt ?: now,
            fromCache = false,
        )
        return startPlan(next, now, PlanPurpose.Upcoming, placeholders = false)
    }

    private fun onCacheHit(state: BoardSessionState, event: BoardEvent.CacheHit): BoardStep {
        val painted = applyAnswer(
            state = state,
            answer = event.entry.answer,
            now = event.now,
            options = ApplyAnswerOptions(
                fromCache = true,
                receivedAt = event.entry.fetchedAt,
                writeCache = false,
                showMore = false,
                ceilingNote = null,
            ),
        )
        val withLoad = painted.state.copy(
            load = SessionLoad.Refreshing,
            loadStartedAt = event.now,
        )
        val planned = startPlan(withLoad, event.now, currentPurpose(withLoad), placeholders = false)
        val effects = planned.effects.toMutableList()
        effects += BoardEffect.TouchCache(state.crs, event.now)
        if (painted.state.awaitingOtherMode) {
            val otherId = planned.state.requestId + 1
            val other = BoardPagePlanner.firstOtherModePage(state.crs, otherMode(state.mode), event.now)
            effects += BoardEffect.LoadBoard(otherId, other)
            return BoardStep(
                planned.state.copy(
                    requestId = otherId,
                    awaitingOtherMode = true,
                    otherModeRequestId = otherId,
                    pane = BoardPane.Loading,
                    load = SessionLoad.Loading,
                ),
                effects,
            )
        }
        return BoardStep(planned.state, effects)
    }

    private fun onRefresh(state: BoardSessionState, now: ZonedDateTime): BoardStep {
        if (inFlight(state)) return BoardStep(state, emptyList())
        val load = if (state.hasGoodBoard) SessionLoad.Refreshing else SessionLoad.Loading
        val next = state.copy(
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
        return startPlan(next, now, currentPurpose(next), placeholders = false)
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
        if (state.inFlightIds.isNotEmpty() && event.requestId !in state.inFlightIds) {
            return BoardStep(state, emptyList())
        }
        if (state.inFlightIds.isEmpty() && event.requestId != state.requestId) {
            return BoardStep(state, emptyList())
        }
        val pending = state.pendingResults + (event.requestId to event.result)
        val remaining = state.inFlightIds - event.requestId
        if (remaining.isNotEmpty()) {
            return BoardStep(
                state.copy(pendingResults = pending, inFlightIds = remaining),
                emptyList(),
            )
        }
        return completePlan(
            state.copy(pendingResults = pending, inFlightIds = emptySet()),
            event.now,
        )
    }

    private fun completePlan(state: BoardSessionState, now: ZonedDateTime): BoardStep {
        val results = state.pendingResults
        val successes = results.values.mapNotNull { (it as? BoardResult.Success)?.answer }
        val failures = results.values.mapNotNull { (it as? BoardResult.Failure)?.kind }
        val cleared = state.copy(
            pendingResults = emptyMap(),
            inFlightRequests = emptyMap(),
            inFlightStripIds = emptySet(),
        )
        if (successes.isEmpty()) {
            val kind = failures.firstOrNull() ?: BoardFailure.Network
            return onActiveFailure(cleared, kind, now)
        }
        val merged = mergePlan(state, successes)
        val note = favouriteFailureNote(failures.size, successes.size, cleared)
        val applied = applyAnswer(
            state = cleared.copy(
                favouriteNote = note ?: fivePinsNote(cleared),
                lastRefreshFailed = failures.isNotEmpty(),
            ),
            answer = merged.answer,
            now = now,
            options = ApplyAnswerOptions(
                fromCache = false,
                receivedAt = now,
                writeCache = isDefaultView(cleared) && failures.isEmpty(),
                showMore = merged.showMore,
                ceilingNote = merged.ceilingNote,
            ),
        )
        val withStrip = if (cleared.stripExpanded) {
            applied.state.copy(stripSlot = true)
        } else {
            applied.state
        }
        return BoardStep(withStrip, applied.effects)
    }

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
                    inFlightIds = emptySet(),
                    pendingResults = emptyMap(),
                    inFlightRequests = emptyMap(),
                    inFlightStripIds = emptySet(),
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
                inFlightIds = emptySet(),
                pendingResults = emptyMap(),
                inFlightRequests = emptyMap(),
                inFlightStripIds = emptySet(),
                showMore = false,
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
        if (event.mode == state.mode) return BoardStep(state, emptyList())
        var next = state.copy(
            mode = event.mode,
            otherModeRequestId = null,
            awaitingOtherMode = false,
            error = null,
            stillLoading = false,
            stripExpanded = false,
            stripPageCount = 0,
            stripSlot = false,
            planPurpose = PlanPurpose.Upcoming,
        )
        if (event.mode == BoardMode.Arrivals &&
            (next.filterKind == BoardFilter.TowardStar || next.filterKind == BoardFilter.CallingAt)
        ) {
            next = next.copy(
                filterKind = BoardFilter.All,
                filter = BoardSessionState.FILTER_ALL,
                callingAtCrs = null,
            )
        }
        val held = next.lastGoodByMode[event.mode]
        if (held != null && fillsPage(held, event.mode, next.pageCount, event.now)) {
            val applied = applyAnswer(
                state = next.copy(fromCache = false, lastRefreshFailed = false),
                answer = held,
                now = event.now,
                options = ApplyAnswerOptions(
                    fromCache = false,
                    receivedAt = next.receivedAt ?: event.now,
                    writeCache = false,
                    showMore = held.hasMoreAfter,
                    ceilingNote = if (held.ceilingCut) BoardPagePlanner.CEILING_NOTE else null,
                ),
            )
            return applied
        }
        val loading = next.copy(
            load = SessionLoad.Loading,
            pane = BoardPane.Loading,
            loadStartedAt = event.now,
            freshnessSlot = if (next.hasGoodBoard) next.freshnessSlot else BoardSessionState.FRESHNESS_LOADING,
            lastGoodAnswer = held ?: next.lastGoodAnswer,
        )
        return startPlan(loading, event.now, PlanPurpose.Upcoming, placeholders = true)
    }

    private fun onFilterChanged(state: BoardSessionState, event: BoardEvent.FilterChanged): BoardStep {
        if (event.filter == state.filterKind) return BoardStep(state, emptyList())
        if (state.mode == BoardMode.Arrivals &&
            (event.filter == BoardFilter.TowardStar || event.filter == BoardFilter.CallingAt)
        ) {
            return BoardStep(state, emptyList())
        }
        if (event.filter == BoardFilter.CallingAt) {
            return onCallingAtTapped(state)
        }
        if (event.filter == BoardFilter.TowardStar &&
            BoardPagePlanner.chosenFavourites(state.crs, state.orderedFavourites).isEmpty()
        ) {
            return BoardStep(state.copy(favouriteNote = PIN_HINT), emptyList())
        }
        val next = state.copy(
            filterKind = event.filter,
            filter = filterLabel(event.filter, state.callingAtCrs),
            callingAtCrs = if (event.filter == BoardFilter.CallingAt) state.callingAtCrs else null,
            pageCount = 1,
            favouriteNote = fivePinsNote(
                state.copy(filterKind = event.filter),
            ),
        )
        return startPlan(next, event.now, currentPurpose(next), placeholders = true)
    }

    private fun onCallingAtTapped(state: BoardSessionState): BoardStep {
        if (state.mode == BoardMode.Arrivals) return BoardStep(state, emptyList())
        return BoardStep(state, listOf(BoardEffect.OpenCallingAtPicker))
    }

    private fun onCallingAtPicked(state: BoardSessionState, event: BoardEvent.CallingAtPicked): BoardStep {
        val crs = event.crs.trim().uppercase()
        if (crs.isBlank() || crs == state.crs) return BoardStep(state, emptyList())
        val next = state.copy(
            filterKind = BoardFilter.CallingAt,
            callingAtCrs = crs,
            filter = "Calling at $crs",
            pageCount = 1,
        )
        return startPlan(next, event.now, currentPurpose(next), placeholders = true)
    }

    private fun onCallingAtCleared(state: BoardSessionState): BoardStep {
        if (state.filterKind != BoardFilter.CallingAt) return BoardStep(state, emptyList())
        val now = state.receivedAt ?: state.loadStartedAt ?: return BoardStep(
            state.copy(
                filterKind = BoardFilter.All,
                callingAtCrs = null,
                filter = BoardSessionState.FILTER_ALL,
            ),
            emptyList(),
        )
        val next = state.copy(
            filterKind = BoardFilter.All,
            callingAtCrs = null,
            filter = BoardSessionState.FILTER_ALL,
            pageCount = 1,
        )
        return startPlan(next, now, currentPurpose(next), placeholders = true)
    }

    private fun onShowMore(state: BoardSessionState, now: ZonedDateTime): BoardStep {
        if (state.filterKind == BoardFilter.Next60) return BoardStep(state, emptyList())
        if (state.ceilingNote != null) return BoardStep(state, emptyList())
        val next = state.copy(pageCount = state.pageCount + 1)
        return startPlan(next, now, currentPurpose(next), placeholders = true)
    }

    private fun onStripToggled(state: BoardSessionState, now: ZonedDateTime): BoardStep {
        if (state.stripExpanded) {
            val collapsed = reproject(
                state.copy(
                    stripExpanded = false,
                    stripPageCount = 0,
                    stripSlot = state.projection?.earlierCount?.let { it > 0 } ?: false,
                    planPurpose = PlanPurpose.Upcoming,
                ),
                now,
            )
            return BoardStep(collapsed, emptyList())
        }
        val next = state.copy(
            stripExpanded = true,
            stripPageCount = 1,
            stripSlot = true,
        )
        return startPlan(next, now, PlanPurpose.Both, placeholders = true)
    }

    private fun onShowEarlier(state: BoardSessionState, now: ZonedDateTime): BoardStep {
        if (!state.stripExpanded) return BoardStep(state, emptyList())
        val next = state.copy(stripPageCount = state.stripPageCount + 1)
        return startPlan(next, now, PlanPurpose.Both, placeholders = true)
    }

    private fun onPinToggled(state: BoardSessionState): BoardStep {
        val pin = !state.pinned
        return BoardStep(
            state.copy(pinned = pin),
            listOf(BoardEffect.WriteFavourites(state.crs, pin)),
        )
    }

    private fun onFavouritesChanged(
        state: BoardSessionState,
        ordered: List<String>,
        now: ZonedDateTime,
    ): BoardStep {
        val normalised = ordered.map { it.trim().uppercase() }.filter { it.isNotBlank() }
        val pinned = normalised.any { it == state.crs }
        val withPins = state.copy(
            orderedFavourites = normalised,
            pinned = pinned,
            favouriteNote = fivePinsNote(state.copy(orderedFavourites = normalised)),
            pinSlot = true,
        )
        if (state.filterKind != BoardFilter.TowardStar) {
            return BoardStep(withPins, emptyList())
        }
        val chosen = BoardPagePlanner.chosenFavourites(state.crs, normalised)
        if (chosen.isNotEmpty()) {
            return BoardStep(withPins, emptyList())
        }
        val reset = withPins.copy(
            filterKind = BoardFilter.All,
            filter = BoardSessionState.FILTER_ALL,
            favouriteNote = PIN_HINT,
            pageCount = 1,
        )
        return startPlan(reset, now, currentPurpose(reset), placeholders = true)
    }

    private fun onRowToggled(state: BoardSessionState, event: BoardEvent.RowToggled): BoardStep {
        val key = ExpandState.key(event.guid, event.runDate)
        val existing = state.expansions[key]
        if (existing != null) {
            if (existing.status == ExpandStatus.Loading) return BoardStep(state, emptyList())
            return BoardStep(state.copy(expansions = state.expansions - key), emptyList())
        }
        val row = state.projection?.rows?.firstOrNull {
            it.serviceGuid == event.guid && it.runDate == event.runDate
        } ?: return BoardStep(state, emptyList())
        if (row.isCancelled || row.status == RowStatus.Cancelled || row.status == RowStatus.Deactivated) {
            return BoardStep(state, emptyList())
        }
        val expansion = ExpandState(event.guid, event.runDate, ExpandStatus.Loading)
        return BoardStep(
            state.copy(expansions = state.expansions + (key to expansion)),
            listOf(BoardEffect.LoadCallingPoints(event.guid, event.runDate)),
        )
    }

    private fun onCallingPointsRetry(
        state: BoardSessionState,
        event: BoardEvent.CallingPointsRetry,
    ): BoardStep {
        val key = ExpandState.key(event.guid, event.runDate)
        val existing = state.expansions[key] ?: return BoardStep(state, emptyList())
        if (existing.status == ExpandStatus.Loading) return BoardStep(state, emptyList())
        val expansion = existing.copy(status = ExpandStatus.Loading, stops = emptyList())
        return BoardStep(
            state.copy(expansions = state.expansions + (key to expansion)),
            listOf(BoardEffect.LoadCallingPoints(event.guid, event.runDate)),
        )
    }

    private fun onCallingPointsLoaded(
        state: BoardSessionState,
        event: BoardEvent.CallingPointsLoaded,
    ): BoardStep {
        val key = ExpandState.key(event.guid, event.runDate)
        val existing = state.expansions[key] ?: return BoardStep(state, emptyList())
        val next = when (val result = event.result) {
            is CallingPointsResult.Success -> existing.copy(
                status = ExpandStatus.Loaded,
                stops = result.view.stops,
            )
            CallingPointsResult.NotFound, is CallingPointsResult.Failure -> existing.copy(
                status = ExpandStatus.Failed,
                stops = emptyList(),
            )
        }
        return BoardStep(state.copy(expansions = state.expansions + (key to next)), emptyList())
    }

    private fun startPlan(
        state: BoardSessionState,
        now: ZonedDateTime,
        purpose: PlanPurpose,
        placeholders: Boolean,
    ): BoardStep {
        val requests = BoardPagePlanner.plan(plannerInput(state, now, purpose))
        if (requests.isEmpty()) return BoardStep(state, emptyList())
        val upcomingCount = when (purpose) {
            PlanPurpose.Strip -> 0
            PlanPurpose.Upcoming -> requests.size
            PlanPurpose.Both -> BoardPagePlanner.plan(
                plannerInput(state, now, PlanPurpose.Upcoming),
            ).size
        }
        var nextId = state.requestId
        val effects = mutableListOf<BoardEffect>()
        val ids = mutableSetOf<Int>()
        val stripIds = mutableSetOf<Int>()
        val planned = mutableMapOf<Int, BoardRequest>()
        requests.forEachIndexed { index, request ->
            nextId += 1
            ids += nextId
            planned[nextId] = request
            if (index >= upcomingCount) stripIds += nextId
            effects += BoardEffect.LoadBoard(nextId, request)
        }
        val load = when {
            state.hasGoodBoard && placeholders -> SessionLoad.Refreshing
            state.hasGoodBoard -> SessionLoad.Refreshing
            else -> SessionLoad.Loading
        }
        val pane = if (placeholders || !state.hasGoodBoard) BoardPane.Loading else state.pane
        val next = state.copy(
            requestId = nextId,
            inFlightIds = ids,
            pendingResults = emptyMap(),
            inFlightRequests = planned,
            inFlightStripIds = stripIds,
            planPurpose = purpose,
            load = load,
            pane = pane,
            error = null,
            otherModeRequestId = null,
            awaitingOtherMode = false,
        )
        return BoardStep(next, effects)
    }

    private data class ApplyAnswerOptions(
        val fromCache: Boolean,
        val receivedAt: ZonedDateTime,
        val writeCache: Boolean,
        val showMore: Boolean,
        val ceilingNote: String?,
    )

    private fun applyAnswer(
        state: BoardSessionState,
        answer: BoardAnswer,
        now: ZonedDateTime,
        options: ApplyAnswerOptions,
    ): BoardStep {
        val projection = project(answer, state.mode, now)
        val expansions = collapseCancelled(state.expansions, projection)
        val byMode = if (options.fromCache) {
            state.lastGoodByMode
        } else {
            state.lastGoodByMode + (state.mode to answer)
        }
        val base = state.copy(
            lastGoodAnswer = answer,
            lastGoodByMode = byMode,
            receivedAt = options.receivedAt,
            fromCache = options.fromCache,
            lastRefreshFailed = state.lastRefreshFailed && !options.fromCache,
            projection = projection,
            hasGoodBoard = true,
            error = null,
            stillLoading = false,
            freshnessSlot = null,
            expansions = expansions,
            ceilingNote = options.ceilingNote,
            showMore = options.showMore,
            stripSlot = projection.earlierCount > 0 || state.stripExpanded,
            pinSlot = true,
        )
        if (projection.upcomingRows.isNotEmpty()) {
            val ready = withFreshnessAndChip(
                base.copy(
                    load = if (options.fromCache) SessionLoad.Refreshing else SessionLoad.Ready,
                    pane = BoardPane.Rows,
                    awaitingOtherMode = false,
                    otherModeRequestId = null,
                    otherModeHasUpcoming = false,
                ),
                now,
            )
            val effects = if (options.writeCache) listOf(write(state, answer, now)) else emptyList()
            return BoardStep(ready.copy(pinSlot = true), effects)
        }
        if (state.filterKind != BoardFilter.All) {
            val empty = withFreshnessAndChip(
                base.copy(
                    load = SessionLoad.Ready,
                    pane = BoardPane.FilterEmpty,
                    awaitingOtherMode = false,
                    otherModeRequestId = null,
                    otherModeHasUpcoming = false,
                ),
                now,
            )
            return BoardStep(empty, emptyList())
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
        val otherRequest = BoardPagePlanner.firstOtherModePage(state.crs, otherMode, now)
        val effects = mutableListOf<BoardEffect>(BoardEffect.LoadBoard(otherId, otherRequest))
        if (options.writeCache) effects += write(state, answer, now)
        return BoardStep(waiting.copy(requestId = otherId), effects)
    }

    private fun reproject(state: BoardSessionState, now: ZonedDateTime): BoardSessionState {
        val answer = state.lastGoodAnswer ?: return state
        val projection = project(answer, state.mode, now)
        val pane = when {
            projection.upcomingRows.isNotEmpty() -> BoardPane.Rows
            state.filterKind != BoardFilter.All -> BoardPane.FilterEmpty
            state.pane == BoardPane.NoData -> BoardPane.NoData
            state.awaitingOtherMode -> state.pane
            else -> BoardPane.NoMoreToday
        }
        return withFreshnessAndChip(
            state.copy(
                projection = projection,
                pane = pane,
                hasGoodBoard = true,
                expansions = collapseCancelled(state.expansions, projection),
                stripSlot = projection.earlierCount > 0 || state.stripExpanded,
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

    private fun mergePlan(
        state: BoardSessionState,
        successes: List<BoardAnswer>,
    ): MergeOutcome {
        val requestedLimit = requestedLimit(state)
        if (state.planPurpose != PlanPurpose.Both) {
            return BoardPagePlanner.merge(
                answers = successes,
                requestedLimit = requestedLimit,
                pageCount = state.pageCount,
                strip = state.planPurpose == PlanPurpose.Strip,
            )
        }
        val upcoming = mutableListOf<BoardAnswer>()
        val strip = mutableListOf<BoardAnswer>()
        state.pendingResults.forEach { (id, result) ->
            val answer = (result as? BoardResult.Success)?.answer ?: return@forEach
            if (id in state.inFlightStripIds) strip += answer else upcoming += answer
        }
        val upcomingMerge = if (upcoming.isNotEmpty()) {
            BoardPagePlanner.merge(upcoming, requestedLimit, state.pageCount, strip = false)
        } else {
            null
        }
        val stripMerge = if (strip.isNotEmpty()) {
            BoardPagePlanner.merge(strip, requestedLimit = null, pageCount = state.pageCount, strip = true)
        } else {
            null
        }
        val base = upcomingMerge?.answer ?: stripMerge?.answer ?: successes.first()
        val seen = linkedMapOf<String, BoardTrain>()
        stripMerge?.answer?.trains.orEmpty().forEach { train ->
            seen[rowKey(train)] = train
        }
        upcomingMerge?.answer?.trains.orEmpty().forEach { train ->
            seen.putIfAbsent(rowKey(train), train)
        }
        val ceiling = upcomingMerge?.ceilingCut == true || stripMerge?.ceilingCut == true
        val combined = base.copy(
            trains = seen.values.toList(),
            hasMoreBefore = stripMerge?.answer?.hasMoreBefore ?: base.hasMoreBefore,
            hasMoreAfter = upcomingMerge?.answer?.hasMoreAfter ?: base.hasMoreAfter,
            earlierCount = maxOf(
                stripMerge?.answer?.earlierCount ?: 0,
                upcomingMerge?.answer?.earlierCount ?: 0,
            ),
            ceilingCut = ceiling,
        )
        return MergeOutcome(
            answer = combined,
            showMore = upcomingMerge?.showMore == true,
            ceilingCut = ceiling,
            ceilingNote = upcomingMerge?.ceilingNote ?: stripMerge?.ceilingNote,
        )
    }

    private fun rowKey(train: BoardTrain): String {
        val identity = train.serviceGuid?.takeIf { it.isNotBlank() } ?: train.trainUid
        return "$identity:${train.callIndex}"
    }

    private fun isDefaultView(state: BoardSessionState): Boolean =
        state.mode == BoardMode.Departures &&
            state.filterKind == BoardFilter.All &&
            state.planPurpose == PlanPurpose.Upcoming &&
            !state.stripExpanded

    private fun project(answer: BoardAnswer, mode: BoardMode, now: ZonedDateTime): BoardProjection {
        val clock: ServiceDayClock = LondonServiceDayClock { now }
        val cutover = LondonServiceDayClock.validCutover(answer.cutover)
        return BoardProjector.project(answer, mode, clock.nowKey(cutover))
    }

    private fun plannerInput(
        state: BoardSessionState,
        now: ZonedDateTime,
        purpose: PlanPurpose,
    ): PlannerInput = PlannerInput(
        crs = state.crs,
        mode = state.mode,
        filter = state.filterKind,
        callingAtCrs = state.callingAtCrs,
        pageCount = state.pageCount,
        stripPageCount = state.stripPageCount,
        orderedFavourites = state.orderedFavourites,
        now = now,
        cutover = state.lastGoodAnswer?.cutover ?: LondonServiceDayClock.DEFAULT_CUTOVER,
        purpose = purpose,
    )

    private fun currentPurpose(state: BoardSessionState): PlanPurpose =
        if (state.stripExpanded && state.stripPageCount > 0) PlanPurpose.Both else PlanPurpose.Upcoming

    private fun fillsPage(answer: BoardAnswer, mode: BoardMode, pageCount: Int, now: ZonedDateTime): Boolean {
        val projection = project(answer, mode, now)
        return projection.upcomingRows.size >= BoardPagePlanner.PAGE_SIZE * pageCount || !answer.hasMoreAfter
    }

    private fun requestedLimit(state: BoardSessionState): Int? =
        if (state.filterKind == BoardFilter.Next60) null else BoardPagePlanner.PAGE_SIZE * state.pageCount

    private fun inFlight(state: BoardSessionState): Boolean =
        state.inFlightIds.isNotEmpty() ||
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

    private fun collapseCancelled(
        expansions: Map<String, ExpandState>,
        projection: BoardProjection,
    ): Map<String, ExpandState> {
        val live = projection.rows.associateBy { ExpandState.key(it.serviceGuid.orEmpty(), it.runDate) }
        return expansions.filter { (key, _) ->
            val row = live[key] ?: return@filter false
            !row.isCancelled && row.status != RowStatus.Cancelled && row.status != RowStatus.Deactivated
        }
    }

    private fun filterLabel(filter: BoardFilter, callingAt: String?): String = when (filter) {
        BoardFilter.All -> BoardSessionState.FILTER_ALL
        BoardFilter.Next60 -> "Next 60 min"
        BoardFilter.TowardStar -> "Toward ★"
        BoardFilter.CallingAt -> "Calling at ${callingAt.orEmpty()}"
    }

    private fun fivePinsNote(state: BoardSessionState): String? {
        if (state.filterKind != BoardFilter.TowardStar) return state.favouriteNote?.takeIf { it == PIN_HINT }
        val remaining = state.orderedFavourites.count { it != state.crs }
        return if (remaining > BoardPagePlanner.MAX_FAVOURITES) FIVE_PINS_NOTE else null
    }

    private fun favouriteFailureNote(failed: Int, succeeded: Int, state: BoardSessionState): String? {
        if (state.filterKind != BoardFilter.TowardStar || failed == 0 || succeeded == 0) {
            return fivePinsNote(state)
        }
        return if (failed == 1) {
            "1 pinned station couldn't be checked"
        } else {
            "$failed pinned stations couldn't be checked"
        }
    }
}
