package com.ukrailtracker.localtimetable.ui.station

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.mutableStateOf
import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.model.RowStatus
import com.ukrailtracker.localtimetable.domain.session.BoardFilter
import com.ukrailtracker.localtimetable.domain.session.BoardPane
import com.ukrailtracker.localtimetable.domain.session.Freshness
import com.ukrailtracker.localtimetable.domain.session.FreshnessView
import com.ukrailtracker.localtimetable.ui.theme.LocalTimetableTheme

class BoardUiStateHolder(initial: StationBoardUiState) {
    val state = mutableStateOf(initial)

    fun update(next: StationBoardUiState) {
        state.value = next
    }
}

class BoardUiTestHarness(private val composeRule: ComposeContentTestRule) {

    fun mount(
        initial: StationBoardUiState = BoardUiFixtures.content(),
        fontScale: Float = 1f,
        onEvent: (com.ukrailtracker.localtimetable.domain.session.BoardEvent) -> Unit = {},
    ): BoardUiStateHolder {
        val holder = BoardUiStateHolder(initial)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale),
            ) {
                LocalTimetableTheme {
                    val uiState by holder.state
                    StationBoardScreen(
                        state = uiState,
                        onEvent = onEvent,
                        actions = StationBoardActions(),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        return holder
    }
}

object BoardUiFixtures {
    const val STATION_NAME = "Birmingham New Street"
    const val LONG_DESTINATION = "International Connecting Service via A Very Long Destination Name"

    fun header(): HeaderState = HeaderState(
        name = STATION_NAME,
        crs = "BHM",
        distanceMetres = null,
        youAreHere = false,
        pinSlot = true,
        freshnessSlot = null,
    )

    fun livePill(announce: Freshness? = null): FreshnessView = FreshnessView(
        state = Freshness.Live,
        shortAge = "12 s",
        spokenAge = "12 seconds ago",
        announce = announce,
    )

    fun stalePill(announce: Freshness? = Freshness.Stale): FreshnessView = FreshnessView(
        state = Freshness.Stale,
        shortAge = "3 min",
        spokenAge = "3 minutes ago",
        announce = announce,
    )

    fun chips(): List<ChipState> = listOf(
        ChipState(
            kind = ChipKind.All,
            label = ChipRowCopy.ALL,
            accessibleName = ChipRowCopy.allName(selected = true),
            selected = true,
            dimmed = false,
            unavailable = false,
        ),
        ChipState(
            kind = ChipKind.Next60,
            label = ChipRowCopy.NEXT_60,
            accessibleName = ChipRowCopy.nextSixtyName(selected = false),
            selected = false,
            dimmed = false,
            unavailable = false,
        ),
        ChipState(
            kind = ChipKind.TowardStar,
            label = ChipRowCopy.TOWARD,
            accessibleName = ChipRowCopy.towardName(selected = false, unavailable = true),
            selected = false,
            dimmed = false,
            unavailable = true,
        ),
    )

    fun collapsedStrip(count: Int = 3): StripState = StripState(
        label = EarlierStripCopy.collapsedLabel(BoardMode.Departures, BoardFilter.All, count),
        accessibleName = EarlierStripCopy.collapsedName(BoardMode.Departures),
        expanded = false,
        count = count,
    )

    fun pin(pinned: Boolean = false): PinState = PinState(
        pinned = pinned,
        accessibleName = PinStarCopy.accessibleName(STATION_NAME, pinned),
    )

    fun row(
        index: Int,
        placeName: String,
        statusWord: String = "On time",
        status: RowStatus = RowStatus.OnTime,
        showChevron: Boolean = false,
        expanded: Boolean = false,
        serviceGuid: String? = null,
    ): BoardRowUi {
        val key = "row-$index"
        val spoken = "$index scheduled to $placeName platform 1 $statusWord"
        return BoardRowUi(
            key = key,
            spokenPhrase = spoken,
            scheduledLabel = "%02d:%02d".format(9 + index / 6, (index * 7) % 60),
            expectedLabel = null,
            delayLabel = null,
            placeName = placeName,
            platformDisplay = "1",
            operatorName = "West Midlands Railway",
            statusWord = statusWord,
            status = status,
            isCancelled = false,
            showChevron = showChevron,
            expanded = expanded,
            serviceGuid = serviceGuid ?: "guid-$index",
            runDate = "261214",
        )
    }

    fun upcomingRows(count: Int = 8): List<BoardRowUi> {
        return (0 until count).map { index ->
            when (index) {
                1 -> row(index, LONG_DESTINATION, statusWord = "Delayed", status = RowStatus.Delayed)
                4 -> row(index, "Coventry", showChevron = true, expanded = false, serviceGuid = "guid-expand")
                else -> row(index, "London Euston")
            }
        }
    }

    fun content(
        rows: List<BoardRowUi> = upcomingRows(),
        freshness: FreshnessView? = livePill(),
        pin: PinState? = pin(),
        showMore: Boolean = false,
        strip: StripState? = collapsedStrip(),
    ): StationBoardUiState.Content = StationBoardUiState.Content(
        header = header(),
        rows = rows,
        pane = BoardPane.Rows,
        freshnessSlot = null,
        stationInfo = null,
        freshness = freshness,
        mode = BoardMode.Departures,
        chips = chips(),
        strip = strip,
        pin = pin,
        showMore = showMore,
    )
}
