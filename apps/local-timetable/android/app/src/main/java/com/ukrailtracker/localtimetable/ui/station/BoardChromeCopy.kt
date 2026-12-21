package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.board.BoardPagePlanner
import com.ukrailtracker.localtimetable.domain.model.CallingPointStop
import com.ukrailtracker.localtimetable.domain.model.Station
import com.ukrailtracker.localtimetable.domain.session.BoardFilter
import com.ukrailtracker.localtimetable.domain.session.BoardSession
import com.ukrailtracker.localtimetable.domain.session.BoardSessionState
import com.ukrailtracker.localtimetable.domain.session.ExpandState

object ModeSwitchCopy {
    fun label(mode: BoardMode): String = when (mode) {
        BoardMode.Departures -> "Departures"
        BoardMode.Arrivals -> "Arrivals"
    }

    fun accessibleName(mode: BoardMode, selected: Boolean): String {
        val name = label(mode)
        return if (selected) "$name, selected" else name
    }
}

object ChipRowCopy {
    const val ALL = "All"
    const val TOWARD = "Toward ★"
    const val NEXT_60 = "Next 60 min"
    const val CALLING_AT_IDLE = "Calling at…"
    const val DEPARTURES_ONLY = "Departures only"

    fun allName(selected: Boolean): String = if (selected) "All, selected" else "All"

    fun towardName(selected: Boolean, unavailable: Boolean): String = when {
        unavailable -> "Toward favourites, unavailable: pin a station first"
        selected -> "Toward favourites, selected"
        else -> "Toward favourites"
    }

    fun nextSixtyName(selected: Boolean): String =
        if (selected) "Next 60 minutes, selected" else "Next 60 minutes"

    fun callingAtName(stationName: String?, selected: Boolean): String = when {
        selected && !stationName.isNullOrBlank() -> "Calling at $stationName"
        else -> CALLING_AT_IDLE
    }

    fun callingAtLabel(stationName: String?, selected: Boolean): String = when {
        selected && !stationName.isNullOrBlank() -> "Calling at $stationName ✕"
        else -> CALLING_AT_IDLE
    }
}

object PinStarCopy {
    fun accessibleName(stationName: String, pinned: Boolean): String =
        if (pinned) "Unpin $stationName" else "Pin $stationName"

    fun message(stationName: String, pinned: Boolean): String =
        if (pinned) "Pinned $stationName" else "Removed $stationName from pins"
}

object EarlierStripCopy {
    fun collapsedLabel(mode: BoardMode, filter: BoardFilter, count: Int): String {
        val earlier = if (mode == BoardMode.Arrivals) "Earlier arrivals" else "Earlier"
        return if (filter == BoardFilter.TowardStar) earlier else "$earlier · $count trains"
    }

    fun collapsedName(mode: BoardMode): String =
        if (mode == BoardMode.Arrivals) "Earlier arrivals, collapsed" else "Earlier, collapsed"

    fun expandedName(mode: BoardMode): String =
        if (mode == BoardMode.Arrivals) "Earlier arrivals, expanded" else "Earlier, expanded"

    const val SHOW = "Show"
    const val HIDE = "Hide"
    const val SHOW_EARLIER = "Show earlier"
    const val CUTOVER = "Start of today's timetable"
    const val NOW = "Now"
}

object FilterEmptyCopy {
    const val NEXT_60 = "No trains in the next 60 minutes."
    const val TOWARD = "No trains toward your pinned stations."
    const val SHOW_ALL = "Show all"
    const val CLEAR_FILTER = "Clear filter"

    fun callingAt(stationName: String): String =
        "No trains from here stop at $stationName. Only trains that stop there are shown."
}

object CallingPointsCopy {
    const val LOADING = "Loading stops…"
    const val FAILED = "Couldn't load stops"
    const val TRY_AGAIN = "Try again"
    const val TRACK_TRAIN = "Track train"
    const val ALERT = "Coming soon"
    const val SHOW_MORE = "Show more"
}

object CallingAtPickerCopy {
    const val PENDING_KEY = "pending_calling_at_crs"
    const val RESET_KEY = "board_reset_on_return"

    fun route(fromCrs: String): String = "calling-at/${fromCrs.trim().uppercase()}"

    fun refuses(fromCrs: String, pickedCrs: String): Boolean =
        fromCrs.trim().uppercase() == pickedCrs.trim().uppercase()
}

object BoardChromeMapper {
    fun chips(
        state: BoardSessionState,
        stationsByCrs: Map<String, Station>,
    ): List<ChipState> {
        val arrivals = state.mode == BoardMode.Arrivals
        val towardUnavailable = BoardPagePlanner.chosenFavourites(
            state.crs,
            state.orderedFavourites,
        ).isEmpty()
        val callingName = state.callingAtCrs?.let { BoardRowMapper.placeName(it, stationsByCrs) }
        return listOf(
            ChipState(
                kind = ChipKind.All,
                label = ChipRowCopy.ALL,
                accessibleName = ChipRowCopy.allName(state.filterKind == BoardFilter.All),
                selected = state.filterKind == BoardFilter.All,
                dimmed = false,
                unavailable = false,
            ),
            ChipState(
                kind = ChipKind.TowardStar,
                label = ChipRowCopy.TOWARD,
                accessibleName = ChipRowCopy.towardName(
                    selected = state.filterKind == BoardFilter.TowardStar,
                    unavailable = towardUnavailable && !arrivals,
                ),
                selected = state.filterKind == BoardFilter.TowardStar,
                dimmed = arrivals,
                unavailable = towardUnavailable && !arrivals,
            ),
            ChipState(
                kind = ChipKind.Next60,
                label = ChipRowCopy.NEXT_60,
                accessibleName = ChipRowCopy.nextSixtyName(state.filterKind == BoardFilter.Next60),
                selected = state.filterKind == BoardFilter.Next60,
                dimmed = false,
                unavailable = false,
            ),
            ChipState(
                kind = ChipKind.CallingAt,
                label = ChipRowCopy.callingAtLabel(
                    callingName,
                    state.filterKind == BoardFilter.CallingAt,
                ),
                accessibleName = ChipRowCopy.callingAtName(
                    callingName,
                    state.filterKind == BoardFilter.CallingAt,
                ),
                selected = state.filterKind == BoardFilter.CallingAt,
                dimmed = arrivals,
                unavailable = false,
                showClose = state.filterKind == BoardFilter.CallingAt,
            ),
        )
    }

    fun pin(stationName: String, pinned: Boolean, message: String? = null): PinState = PinState(
        pinned = pinned,
        accessibleName = PinStarCopy.accessibleName(stationName, pinned),
        message = message,
    )

    fun strip(
        state: BoardSessionState,
        stationsByCrs: Map<String, Station>,
        expansions: Map<String, ExpandState>,
    ): StripState? {
        val projection = state.projection ?: return null
        if (!state.stripSlot && !state.stripExpanded && projection.earlierCount <= 0) return null
        val count = if (state.filterKind == BoardFilter.TowardStar) null else projection.earlierCount
        val label = if (state.stripExpanded) {
            EarlierStripCopy.expandedName(state.mode).substringBefore(",")
        } else {
            EarlierStripCopy.collapsedLabel(state.mode, state.filterKind, projection.earlierCount)
        }
        val rows = if (state.stripExpanded) {
            BoardRowMapper.mapAll(
                rows = projection.earlierRows,
                stationsByCrs = stationsByCrs,
                expansions = expansions,
                pastStrip = true,
            )
        } else {
            emptyList()
        }
        val atCutover = state.stripExpanded && !projection.hasMoreBefore
        return StripState(
            label = label,
            accessibleName = if (state.stripExpanded) {
                EarlierStripCopy.expandedName(state.mode)
            } else {
                EarlierStripCopy.collapsedName(state.mode)
            },
            expanded = state.stripExpanded,
            count = count,
            rows = rows,
            showEarlier = state.stripExpanded && projection.hasMoreBefore,
            atCutover = atCutover,
            emptyHour = state.stripExpanded && rows.isEmpty() && projection.hasMoreBefore,
        )
    }

    fun showMore(state: BoardSessionState): Boolean {
        if (state.filterKind == BoardFilter.Next60) return false
        if (state.ceilingNote != null) return false
        val answer = state.lastGoodAnswer ?: return false
        if (answer.ceilingCut) return false
        return state.showMore
    }

    fun callingPointPassed(stopIndex: Int, thisStationIndex: Int): Boolean =
        thisStationIndex >= 0 && stopIndex >= 0 && stopIndex < thisStationIndex

    fun thisStationIndex(stops: List<CallingPointStop>, thisCrs: String): Int {
        val code = thisCrs.trim().uppercase()
        return stops.indexOfFirst { it.crs?.trim()?.uppercase() == code }
    }

    fun filterEmptyKind(filter: BoardFilter): MessageKind = when (filter) {
        BoardFilter.Next60 -> MessageKind.FilterEmptyNext60
        BoardFilter.TowardStar -> MessageKind.FilterEmptyToward
        BoardFilter.CallingAt -> MessageKind.FilterEmptyCallingAt
        BoardFilter.All -> MessageKind.NoMoreToday
    }

    fun pinHint(): String = BoardSession.PIN_HINT
}
