package com.ukrailtracker.localtimetable.ui.station

/** Stable Compose test tags for board UI Robolectric tests (AC5.10). */
object BoardUiTestTags {
    const val BOARD_LIST = "board_list"
    const val BOARD_ROW_PREFIX = "board_row:"
    const val CHIP_PREFIX = "board_chip:"
    const val EARLIER_STRIP = "earlier_strip"
    const val PIN_STAR = "pin_star"
    const val MODE_DEPARTURES = "mode_departures"
    const val MODE_ARRIVALS = "mode_arrivals"
    const val REFRESH = "refresh_board"
    const val OVERFLOW = "overflow_menu"
    const val SHOW_MORE = "show_more"
    const val FRESHNESS_PILL = "freshness_pill"

    fun boardRow(key: String): String = BOARD_ROW_PREFIX + key

    fun chip(kind: ChipKind): String = CHIP_PREFIX + kind.name
}