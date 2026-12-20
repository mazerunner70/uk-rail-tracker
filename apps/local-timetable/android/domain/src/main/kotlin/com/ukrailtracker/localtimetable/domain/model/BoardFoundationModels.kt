package com.ukrailtracker.localtimetable.domain.model

import com.ukrailtracker.localtimetable.domain.board.BoardMode

enum class BoardFailure {
    Missing,
    Deleted,
    Locked,
    OlderSchema,
    BadRequest,
    SignInRequired,
    Network,
    Timeout,
    ServerError,
    Decode,
}

data class BoardRequest(
    val crs: String,
    val mode: BoardMode,
    val toCrs: String? = null,
    val after: String? = null,
    val before: String? = null,
    val limit: Int? = null,
)

sealed interface BoardResult {
    data class Success(val answer: BoardAnswer) : BoardResult
    data class Failure(val kind: BoardFailure) : BoardResult

    val answerOrNull: BoardAnswer?
        get() = (this as? Success)?.answer

    val kindOrNull: BoardFailure?
        get() = (this as? Failure)?.kind
}

data class CallingPointStop(
    val crs: String?,
    val publicArr: String? = null,
    val publicDep: String? = null,
    val forecastArr: String? = null,
    val forecastDep: String? = null,
    val platform: String? = null,
    val platformSuppressed: Boolean = false,
)

data class CallingPointsView(
    val serviceGuid: String,
    val runDate: String,
    val stops: List<CallingPointStop>,
)

sealed interface CallingPointsResult {
    data class Success(val view: CallingPointsView) : CallingPointsResult
    data object NotFound : CallingPointsResult
    data class Failure(val kind: BoardFailure) : CallingPointsResult
}

enum class RowStatus {
    Scheduled,
    OnTime,
    Delayed,
    Cancelled,
    Deactivated,
}

enum class EmptyState {
    NoData,
    NoMoreToday,
    NoMatch,
}

enum class RowSection {
    Upcoming,
    Earlier,
    ;

    val wire: String
        get() = when (this) {
            Upcoming -> "upcoming"
            Earlier -> "earlier"
        }
}

data class BoardRowModel(
    val key: String,
    val serviceGuid: String?,
    val trainUid: String,
    val callIndex: Int,
    val runDate: String,
    val scheduledHhmm: String,
    val expectedHhmm: String?,
    val effectiveKey: Int,
    val originCrs: String,
    val destCrs: String,
    val platform: String?,
    val platformDisplay: String,
    val status: RowStatus,
    val delayMinutes: Int?,
    val wireDelayMinutes: Int?,
    val callingHint: List<String>,
    val operatorName: String = OPERATOR_NAME,
    val isCancelled: Boolean,
    val upcoming: Boolean,
    val section: RowSection,
    val mode: BoardMode,
) {
    companion object {
        const val OPERATOR_NAME = "West Midlands Trains"
        const val PLATFORM_DASH = "\u2014"
    }
}

data class BoardProjection(
    val rows: List<BoardRowModel>,
    val upcomingRows: List<BoardRowModel>,
    val earlierRows: List<BoardRowModel>,
    val emptyState: EmptyState?,
    val otherModeHasUpcoming: Boolean,
    val serviceDate: String,
    val cutover: String,
    val hasMoreBefore: Boolean,
    val hasMoreAfter: Boolean,
    val earlierCount: Int,
    val appliedLimit: Int,
    val ceilingCut: Boolean,
)
