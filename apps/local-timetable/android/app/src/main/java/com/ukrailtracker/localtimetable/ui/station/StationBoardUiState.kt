package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.model.RowStatus
import com.ukrailtracker.localtimetable.domain.session.BoardFilter
import com.ukrailtracker.localtimetable.domain.session.BoardPane
import com.ukrailtracker.localtimetable.domain.session.ExpandState
import com.ukrailtracker.localtimetable.domain.session.FreshnessView

enum class MessageKind {
    FirstLoadError,
    NotReady,
    NoData,
    NoMoreToday,
    FilterEmptyNext60,
    FilterEmptyToward,
    FilterEmptyCallingAt,
}

enum class ChipKind { All, TowardStar, Next60, CallingAt }

data class ChipState(
    val kind: ChipKind,
    val label: String,
    val accessibleName: String,
    val selected: Boolean,
    val dimmed: Boolean,
    val unavailable: Boolean,
    val showClose: Boolean = false,
)

data class StripState(
    val label: String,
    val accessibleName: String,
    val expanded: Boolean,
    val count: Int?,
    val rows: List<BoardRowUi> = emptyList(),
    val showEarlier: Boolean = false,
    val atCutover: Boolean = false,
    val emptyHour: Boolean = false,
)

data class PinState(
    val pinned: Boolean,
    val accessibleName: String,
    val message: String? = null,
)

sealed interface StationBoardUiState {
    data object NotFound : StationBoardUiState
    data object Loading : StationBoardUiState
    data class Message(
        val header: HeaderState,
        val kind: MessageKind,
        val otherModeHasUpcoming: Boolean,
        val hideModeChipsFreshness: Boolean,
        val stripSlot: Boolean = false,
        val mode: BoardMode = BoardMode.Departures,
        val freshness: FreshnessView? = null,
        val chip: DisruptionChipState? = null,
        val chips: List<ChipState> = emptyList(),
        val strip: StripState? = null,
        val pin: PinState? = null,
        val filterKind: BoardFilter = BoardFilter.All,
        val callingAtName: String? = null,
    ) : StationBoardUiState
    data class Content(
        val header: HeaderState,
        val rows: List<BoardRowUi>,
        val pane: BoardPane,
        val freshnessSlot: String?,
        val stationInfo: StationInfoState?,
        val freshness: FreshnessView? = null,
        val chip: DisruptionChipState? = null,
        val mode: BoardMode = BoardMode.Departures,
        val chips: List<ChipState> = emptyList(),
        val strip: StripState? = null,
        val pin: PinState? = null,
        val showMore: Boolean = false,
        val expansions: Map<String, ExpandState> = emptyMap(),
        val favouriteNote: String? = null,
        val ceilingNote: String? = null,
    ) : StationBoardUiState
}

data class DisruptionChipState(
    val text: String,
    val closeName: String,
) {
    companion object {
        const val CLOSE_NAME = "Dismiss disruption"
    }
}

data class HeaderState(
    val name: String,
    val crs: String,
    val distanceMetres: Int?,
    val youAreHere: Boolean,
    val pinSlot: Boolean,
    val freshnessSlot: String?,
    val pin: PinState? = null,
)

data class BoardRowUi(
    val key: String,
    val spokenPhrase: String,
    val scheduledLabel: String,
    val expectedLabel: String?,
    val delayLabel: String?,
    val placeName: String,
    val platformDisplay: String,
    val operatorName: String,
    val statusWord: String,
    val status: RowStatus,
    val isCancelled: Boolean,
    val callingHint: String? = null,
    val showChevron: Boolean = false,
    val expanded: Boolean = false,
    val serviceGuid: String? = null,
    val runDate: String = "",
    val arrivalsFrom: Boolean = false,
    val pastStrip: Boolean = false,
)

data class StationInfoState(
    val code: String,
    val operator: String,
    val address: String,
    val accessibility: String,
    val stationMapUrl: String?,
) {
    val showMap: Boolean get() = !stationMapUrl.isNullOrBlank()
}

data class StationBoardActions(
    val onBack: () -> Unit = {},
    val onOverflow: () -> Unit = {},
    val onStationInfoOpen: () -> Unit = {},
    val onStationInfoDismiss: () -> Unit = {},
    val onSearchStations: () -> Unit = {},
    val onOpenStationMap: (String) -> Unit = {},
)

object StationBoardChrome {
    const val MORE_OPTIONS = "More options"
    const val REFRESH_BOARD = "Refresh board"
    const val TRY_AGAIN = "Try again"
    const val SEARCH_STATIONS = "Search stations"
    const val STATION_INFO = "Station info"
    const val MIN_TOUCH_DP = 48
}
