package com.ukrailtracker.localtimetable.domain.session

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardProjection
import com.ukrailtracker.localtimetable.domain.model.BoardRequest
import com.ukrailtracker.localtimetable.domain.model.BoardResult
import com.ukrailtracker.localtimetable.domain.model.CallingPointStop
import com.ukrailtracker.localtimetable.domain.model.CallingPointsResult
import java.time.ZonedDateTime

enum class SessionLoad { Idle, Loading, Refreshing, Ready, Failed }

enum class SessionError { FirstLoad, NotReady }

enum class BoardPane { Loading, FirstLoadError, NotReady, Rows, FilterEmpty, NoData, NoMoreToday }

enum class BoardFilter { All, Next60, TowardStar, CallingAt }

enum class PlanPurpose { Upcoming, Strip, Both }

enum class ExpandStatus { Loading, Loaded, Failed }

data class ExpandState(
    val guid: String,
    val runDate: String,
    val status: ExpandStatus,
    val stops: List<CallingPointStop> = emptyList(),
) {
    companion object {
        fun key(guid: String, runDate: String): String = "$guid|$runDate"
    }
}

enum class Freshness { Live, Cached, Stale }

enum class DisruptionSeverity { Green, Amber, Red }

data class FreshnessView(
    val state: Freshness,
    val shortAge: String,
    val spokenAge: String,
    val announce: Freshness?,
)

data class BoardDisruption(
    val crs: String,
    val severity: DisruptionSeverity,
    val cancelledCount: Int,
    val delayedCount: Int,
    val maxDelayMinutes: Int,
)

data class BoardCacheEntry(
    val formatVersion: Int,
    val crs: String,
    val serviceDate: String,
    val cutover: String,
    val fetchedAt: ZonedDateTime,
    val lastOpenedAt: ZonedDateTime,
    val answer: BoardAnswer,
) {
    companion object {
        const val FORMAT_VERSION = 1
    }
}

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
    val lastGoodAnswer: BoardAnswer? = null,
    val receivedAt: ZonedDateTime? = null,
    val fromCache: Boolean = false,
    val lastRefreshFailed: Boolean = false,
    val freshness: FreshnessView? = null,
    val disruption: BoardDisruption? = null,
    val chipVisible: Boolean = false,
    val screenStarted: Boolean = false,
    val lastPollAt: ZonedDateTime? = null,
    val filterKind: BoardFilter = BoardFilter.All,
    val callingAtCrs: String? = null,
    val pageCount: Int = 1,
    val stripPageCount: Int = 0,
    val stripExpanded: Boolean = false,
    val lastGoodByMode: Map<BoardMode, BoardAnswer> = emptyMap(),
    val inFlightIds: Set<Int> = emptySet(),
    val planPurpose: PlanPurpose = PlanPurpose.Upcoming,
    val expansions: Map<String, ExpandState> = emptyMap(),
    val favouriteNote: String? = null,
    val ceilingNote: String? = null,
    val pinned: Boolean = false,
    val orderedFavourites: List<String> = emptyList(),
    val pendingResults: Map<Int, BoardResult> = emptyMap(),
    val inFlightRequests: Map<Int, BoardRequest> = emptyMap(),
    val inFlightStripIds: Set<Int> = emptySet(),
    val showMore: Boolean = false,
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
            lastGoodAnswer = null,
            receivedAt = null,
            fromCache = false,
            lastRefreshFailed = false,
            freshness = null,
            disruption = null,
            chipVisible = false,
            screenStarted = false,
            lastPollAt = null,
            filterKind = BoardFilter.All,
            callingAtCrs = null,
            pageCount = 1,
            stripPageCount = 0,
            stripExpanded = false,
            lastGoodByMode = emptyMap(),
            inFlightIds = emptySet(),
            planPurpose = PlanPurpose.Upcoming,
            expansions = emptyMap(),
            favouriteNote = null,
            ceilingNote = null,
            pinned = false,
            orderedFavourites = emptyList(),
            pendingResults = emptyMap(),
            inFlightRequests = emptyMap(),
            inFlightStripIds = emptySet(),
            showMore = false,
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
    data class CacheHit(val entry: BoardCacheEntry, val now: ZonedDateTime) : BoardEvent
    data class CacheMiss(val now: ZonedDateTime) : BoardEvent
    data class ScreenStarted(val now: ZonedDateTime) : BoardEvent
    data class ScreenStopped(val now: ZonedDateTime) : BoardEvent
    data object ChipDismissed : BoardEvent
    data class FilterChanged(val filter: BoardFilter, val now: ZonedDateTime) : BoardEvent
    data class CallingAtTapped(val now: ZonedDateTime) : BoardEvent
    data class CallingAtPicked(val crs: String, val now: ZonedDateTime) : BoardEvent
    data object CallingAtCleared : BoardEvent
    data class ShowMore(val now: ZonedDateTime) : BoardEvent
    data class StripToggled(val now: ZonedDateTime) : BoardEvent
    data class ShowEarlier(val now: ZonedDateTime) : BoardEvent
    data class PinToggled(val now: ZonedDateTime) : BoardEvent
    data class FavouritesChanged(val ordered: List<String>, val now: ZonedDateTime) : BoardEvent
    data class RowToggled(val guid: String, val runDate: String) : BoardEvent
    data class CallingPointsRetry(val guid: String, val runDate: String) : BoardEvent
}

sealed interface BoardEffect {
    data class LoadBoard(val requestId: Int, val request: BoardRequest) : BoardEffect
    data class LoadCallingPoints(val guid: String, val runDate: String) : BoardEffect
    data class ReadCache(val crs: String, val serviceDate: String) : BoardEffect
    data class WriteCache(
        val crs: String,
        val serviceDate: String,
        val answer: BoardAnswer,
        val fetchedAt: ZonedDateTime,
    ) : BoardEffect
    data class TouchCache(val crs: String, val openedAt: ZonedDateTime) : BoardEffect
    data class WriteFavourites(val crs: String, val pin: Boolean) : BoardEffect
    data class NavigateExplore(val serviceGuid: String) : BoardEffect
    data object OpenCallingAtPicker : BoardEffect
}

data class BoardStep(
    val state: BoardSessionState,
    val effects: List<BoardEffect>,
)
