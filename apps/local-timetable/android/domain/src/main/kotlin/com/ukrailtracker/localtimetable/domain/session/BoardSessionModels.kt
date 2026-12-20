package com.ukrailtracker.localtimetable.domain.session

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.model.BoardProjection
import com.ukrailtracker.localtimetable.domain.model.BoardRequest
import com.ukrailtracker.localtimetable.domain.model.BoardResult
import com.ukrailtracker.localtimetable.domain.model.CallingPointsResult
import java.time.ZonedDateTime

enum class SessionLoad { Idle, Loading, Refreshing, Ready, Failed }

enum class SessionError { FirstLoad, NotReady }

enum class BoardPane { Loading, FirstLoadError, NotReady, Rows, NoData, NoMoreToday }

data class BoardSessionState(
    val crs: String,
    val mode: BoardMode,
    val filter: String,
    val load: SessionLoad,
    val error: SessionError?,
    val requestId: Int,
    val otherModeRequestId: Int?,
    val projection: BoardProjection?,
    val otherModeHasUpcoming: Boolean,
    val loadStartedAt: ZonedDateTime?,
    val stillLoading: Boolean,
    val hasGoodBoard: Boolean,
    val freshnessSlot: String?,
    val disruptionSlot: Boolean,
    val stripSlot: Boolean,
    val pinSlot: Boolean,
    val youAreHereSlot: Boolean,
    val pane: BoardPane = BoardPane.Loading,
    val awaitingOtherMode: Boolean = false,
) {
    companion object {
        const val FILTER_ALL = "All"
        const val FRESHNESS_LOADING = "Loading"
        const val FRESHNESS_STILL_LOADING = "Still loading\u2026"

        fun openDefaults(crs: String): BoardSessionState = BoardSessionState(
            crs = crs,
            mode = BoardMode.Departures,
            filter = FILTER_ALL,
            load = SessionLoad.Loading,
            error = null,
            requestId = 0,
            otherModeRequestId = null,
            projection = null,
            otherModeHasUpcoming = false,
            loadStartedAt = null,
            stillLoading = false,
            hasGoodBoard = false,
            freshnessSlot = FRESHNESS_LOADING,
            disruptionSlot = false,
            stripSlot = false,
            pinSlot = false,
            youAreHereSlot = false,
            pane = BoardPane.Loading,
            awaitingOtherMode = false,
        )
    }
}

sealed interface BoardEvent {
    data class Opened(val crs: String, val now: ZonedDateTime) : BoardEvent
    data class RefreshRequested(val now: ZonedDateTime) : BoardEvent
    data class Tick(val now: ZonedDateTime) : BoardEvent
    data class BoardLoaded(
        val requestId: Int,
        val now: ZonedDateTime,
        val result: BoardResult,
    ) : BoardEvent
    data class OtherModeLoaded(
        val requestId: Int,
        val now: ZonedDateTime,
        val result: BoardResult,
    ) : BoardEvent
    data class ModeChanged(val mode: BoardMode, val now: ZonedDateTime) : BoardEvent
    data class CallingPointsLoaded(
        val guid: String,
        val runDate: String,
        val result: CallingPointsResult,
    ) : BoardEvent
}

sealed interface BoardEffect {
    data class LoadBoard(val requestId: Int, val request: BoardRequest) : BoardEffect
    data class LoadCallingPoints(val guid: String, val runDate: String) : BoardEffect
}

data class BoardStep(
    val state: BoardSessionState,
    val effects: List<BoardEffect>,
)
