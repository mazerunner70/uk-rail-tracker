package com.ukrailtracker.localtimetable.ui.station

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ukrailtracker.localtimetable.R
import com.ukrailtracker.localtimetable.appContainer
import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.model.Station
import com.ukrailtracker.localtimetable.domain.session.BoardEvent
import com.ukrailtracker.localtimetable.domain.session.BoardFilter
import com.ukrailtracker.localtimetable.domain.session.BoardPane
import com.ukrailtracker.localtimetable.domain.session.ExpandState
import com.ukrailtracker.localtimetable.domain.session.FreshnessView
import com.ukrailtracker.localtimetable.ui.theme.BoardPlaceholderRow
import com.ukrailtracker.localtimetable.ui.theme.BoardRow
import com.ukrailtracker.localtimetable.ui.theme.CallingPointsPane
import com.ukrailtracker.localtimetable.ui.theme.ChipRow
import com.ukrailtracker.localtimetable.ui.theme.DisruptionChip
import com.ukrailtracker.localtimetable.ui.theme.EarlierStrip
import com.ukrailtracker.localtimetable.ui.theme.FreshnessPill
import com.ukrailtracker.localtimetable.ui.theme.ModeSwitch
import com.ukrailtracker.localtimetable.ui.theme.NeonBackground
import com.ukrailtracker.localtimetable.ui.theme.NeonCyan
import com.ukrailtracker.localtimetable.ui.theme.NeonMuted
import com.ukrailtracker.localtimetable.ui.theme.NeonOnBackground
import com.ukrailtracker.localtimetable.ui.theme.PinStar

@Composable
fun StationDetailRoute(
    crsCode: String,
    onBack: () -> Unit,
    onSearchStations: () -> Unit = {},
    onLiveTrack: (() -> Unit)? = null,
    pendingCallingAtCrs: String? = null,
    resetOnReturn: Boolean = false,
    onCallingAtConsumed: () -> Unit = {},
    onResetConsumed: () -> Unit = {},
    onOpenCallingAtPicker: () -> Unit = {},
    onTrackTrain: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val container = context.appContainer()
    val viewModel: StationBoardViewModel = viewModel(
        factory = StationBoardViewModel.factory(
            crsCode = crsCode,
            stationRepository = container.stationRepository,
            boardRepository = container.boardRepository,
            locationProvider = container.locationProvider,
            timingRecorder = container.boardTimingRecorder,
            now = { container.serviceDayClock.now() },
            boardCache = container.boardCache,
            chipDismissalStore = container.chipDismissalStore,
            favouritesStore = container.favouritesStore,
        ),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val stationInfo by viewModel.stationInfo.collectAsStateWithLifecycle()
    val openPicker by viewModel.openCallingAtPicker.collectAsStateWithLifecycle()
    val exploreGuid by viewModel.navigateExploreGuid.collectAsStateWithLifecycle()
    val stationCatalogue by viewModel.stationCatalogue.collectAsStateWithLifecycle()
    val callingAtCrs by viewModel.callingAtCrs.collectAsStateWithLifecycle()
    var sheetOpen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onScreenStarted()
                Lifecycle.Event.ON_STOP -> viewModel.onScreenStopped()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onScreenStopped()
        }
    }
    LaunchedEffect(pendingCallingAtCrs) {
        if (!pendingCallingAtCrs.isNullOrBlank()) {
            viewModel.applyPendingCallingAt(pendingCallingAtCrs)
            onCallingAtConsumed()
        }
    }
    LaunchedEffect(resetOnReturn) {
        if (resetOnReturn) {
            viewModel.resetVisit()
            onResetConsumed()
        }
    }
    LaunchedEffect(openPicker) {
        if (openPicker) {
            onOpenCallingAtPicker()
            viewModel.consumeCallingAtPicker()
        }
    }
    LaunchedEffect(exploreGuid) {
        val guid = exploreGuid
        if (!guid.isNullOrBlank()) {
            onTrackTrain(guid)
            viewModel.consumeExplore()
        }
    }

    StationBoardScreen(
        state = state,
        stationInfo = if (sheetOpen) stationInfo else null,
        stationsByCrs = stationCatalogue,
        callingAtCrs = callingAtCrs,
        menuOpen = menuOpen,
        onEvent = { event ->
            viewModel.onEvent(stamp(event, container.serviceDayClock.now()))
        },
        onTrackTrain = { guid -> viewModel.trackTrain(guid) },
        actions = StationBoardActions(
            onBack = onBack,
            onOverflow = { menuOpen = true },
            onStationInfoOpen = {
                menuOpen = false
                sheetOpen = true
            },
            onStationInfoDismiss = { sheetOpen = false },
            onSearchStations = onSearchStations,
            onOpenStationMap = { url ->
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            },
        ),
        onMenuDismiss = { menuOpen = false },
        modifier = modifier,
    )
}

private fun stamp(event: BoardEvent, now: java.time.ZonedDateTime): BoardEvent = when (event) {
    is BoardEvent.RefreshRequested -> event.copy(now = now)
    is BoardEvent.ModeChanged -> event.copy(now = now)
    is BoardEvent.FilterChanged -> event.copy(now = now)
    is BoardEvent.CallingAtTapped -> event.copy(now = now)
    is BoardEvent.CallingAtPicked -> event.copy(now = now)
    is BoardEvent.ShowMore -> event.copy(now = now)
    is BoardEvent.StripToggled -> event.copy(now = now)
    is BoardEvent.ShowEarlier -> event.copy(now = now)
    is BoardEvent.PinToggled -> event.copy(now = now)
    else -> event
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StationBoardScreen(
    state: StationBoardUiState,
    onEvent: (BoardEvent) -> Unit,
    actions: StationBoardActions,
    stationInfo: StationInfoState? = null,
    menuOpen: Boolean = false,
    onMenuDismiss: () -> Unit = {},
    onTrackTrain: (String) -> Unit = {},
    stationsByCrs: Map<String, Station> = emptyMap(),
    callingAtCrs: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NeonBackground),
    ) {
        when (state) {
            StationBoardUiState.NotFound -> {
                BoardTopBar(
                    title = stringResource(R.string.station_detail_title),
                    subtitle = null,
                    freshness = null,
                    showBoardActions = false,
                    menuOpen = false,
                    onBack = actions.onBack,
                    onRefresh = {},
                    onOverflow = {},
                    onMenuDismiss = {},
                    onStationInfo = {},
                )
                Text(
                    text = stringResource(R.string.station_not_found),
                    color = NeonMuted,
                    modifier = Modifier.padding(24.dp),
                )
            }
            StationBoardUiState.Loading -> {
                BoardTopBar(
                    title = stringResource(R.string.station_detail_title),
                    subtitle = null,
                    freshness = stringResource(R.string.station_board_loading_slot),
                    showBoardActions = true,
                    menuOpen = menuOpen,
                    onBack = actions.onBack,
                    onRefresh = {},
                    onOverflow = actions.onOverflow,
                    onMenuDismiss = onMenuDismiss,
                    onStationInfo = actions.onStationInfoOpen,
                )
                PlaceholderList()
            }
            is StationBoardUiState.Content -> {
                BoardTopBar(
                    title = state.header.name,
                    subtitle = subtitle(state.header),
                    freshness = if (state.freshness == null) {
                        state.freshnessSlot ?: state.header.freshnessSlot
                    } else {
                        null
                    },
                    freshnessView = state.freshness,
                    pin = state.pin ?: state.header.pin,
                    showBoardActions = true,
                    menuOpen = menuOpen,
                    onBack = actions.onBack,
                    onRefresh = {
                        onEvent(BoardEvent.RefreshRequested(java.time.ZonedDateTime.now()))
                    },
                    onOverflow = actions.onOverflow,
                    onMenuDismiss = onMenuDismiss,
                    onStationInfo = actions.onStationInfoOpen,
                    onPin = { onEvent(BoardEvent.PinToggled(java.time.ZonedDateTime.now())) },
                )
                BoardChrome(
                    mode = state.mode,
                    chips = state.chips,
                    strip = state.strip,
                    favouriteNote = state.favouriteNote,
                    onEvent = onEvent,
                    onTrackTrain = onTrackTrain,
                )
                state.chip?.let { chip ->
                    DisruptionChip(
                        chip = chip,
                        onDismiss = { onEvent(BoardEvent.ChipDismissed) },
                    )
                }
                (state.pin ?: state.header.pin)?.message?.let { message ->
                    Text(
                        text = message,
                        color = NeonMuted,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
                state.strip?.takeIf { it.expanded || state.pane != BoardPane.Loading }?.let { strip ->
                    EarlierStrip(
                        strip = strip,
                        onToggle = { onEvent(BoardEvent.StripToggled(java.time.ZonedDateTime.now())) },
                        onShowEarlier = { onEvent(BoardEvent.ShowEarlier(java.time.ZonedDateTime.now())) },
                        onRowToggle = { guid, runDate -> onEvent(BoardEvent.RowToggled(guid, runDate)) },
                        expansions = state.expansions,
                        thisCrs = state.header.crs,
                        callingAtCrs = callingAtCrs,
                        stationsByCrs = stationsByCrs,
                        onRetry = { guid, runDate ->
                            onEvent(BoardEvent.CallingPointsRetry(guid, runDate))
                        },
                        onTrackTrain = onTrackTrain,
                    )
                }
                if (state.pane == BoardPane.Loading) {
                    PlaceholderList()
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        items(state.rows, key = { it.key }) { row ->
                            BoardRow(
                                row = row,
                                onToggle = {
                                    val guid = row.serviceGuid ?: return@BoardRow
                                    onEvent(BoardEvent.RowToggled(guid, row.runDate))
                                },
                            )
                            val guid = row.serviceGuid
                            if (row.expanded && guid != null) {
                                val expansion = state.expansions[ExpandState.key(guid, row.runDate)]
                                if (expansion != null) {
                                    CallingPointsPane(
                                        expansion = expansion,
                                        thisCrs = state.header.crs,
                                        callingAtCrs = callingAtCrs,
                                        stationsByCrs = stationsByCrs,
                                        cancelled = row.isCancelled,
                                        onRetry = {
                                            onEvent(BoardEvent.CallingPointsRetry(guid, row.runDate))
                                        },
                                        onTrackTrain = { onTrackTrain(guid) },
                                    )
                                }
                            }
                        }
                        if (state.showMore) {
                            item {
                                TextButton(
                                    onClick = { onEvent(BoardEvent.ShowMore(java.time.ZonedDateTime.now())) },
                                    modifier = Modifier
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .semantics { contentDescription = CallingPointsCopy.SHOW_MORE },
                                ) {
                                    Text(CallingPointsCopy.SHOW_MORE, color = NeonCyan)
                                }
                            }
                        }
                        state.ceilingNote?.let { note ->
                            item { Text(text = note, color = NeonMuted, modifier = Modifier.padding(8.dp)) }
                        }
                    }
                }
            }
            is StationBoardUiState.Message -> {
                BoardTopBar(
                    title = state.header.name,
                    subtitle = subtitle(state.header),
                    freshness = if (state.hideModeChipsFreshness) null else state.header.freshnessSlot,
                    freshnessView = if (state.hideModeChipsFreshness) null else state.freshness,
                    pin = state.pin ?: state.header.pin,
                    showBoardActions = true,
                    menuOpen = menuOpen,
                    onBack = actions.onBack,
                    onRefresh = {
                        onEvent(BoardEvent.RefreshRequested(java.time.ZonedDateTime.now()))
                    },
                    onOverflow = actions.onOverflow,
                    onMenuDismiss = onMenuDismiss,
                    onStationInfo = actions.onStationInfoOpen,
                    onPin = { onEvent(BoardEvent.PinToggled(java.time.ZonedDateTime.now())) },
                )
                if (!state.hideModeChipsFreshness) {
                    BoardChrome(
                        mode = state.mode,
                        chips = state.chips,
                        strip = state.strip,
                        favouriteNote = null,
                        onEvent = onEvent,
                        onTrackTrain = onTrackTrain,
                    )
                }
                state.chip?.let { chip ->
                    DisruptionChip(
                        chip = chip,
                        onDismiss = { onEvent(BoardEvent.ChipDismissed) },
                    )
                }
                if (!state.hideModeChipsFreshness) {
                    state.strip?.let { strip ->
                        EarlierStrip(
                            strip = strip,
                            onToggle = { onEvent(BoardEvent.StripToggled(java.time.ZonedDateTime.now())) },
                            onShowEarlier = { onEvent(BoardEvent.ShowEarlier(java.time.ZonedDateTime.now())) },
                            onRowToggle = { guid, runDate -> onEvent(BoardEvent.RowToggled(guid, runDate)) },
                            thisCrs = state.header.crs,
                            callingAtCrs = callingAtCrs,
                            stationsByCrs = stationsByCrs,
                            onTrackTrain = onTrackTrain,
                        )
                    }
                }
                MessagePane(
                    message = state,
                    onTryAgain = {
                        onEvent(BoardEvent.RefreshRequested(java.time.ZonedDateTime.now()))
                    },
                    onSearchStations = actions.onSearchStations,
                    onShowOtherMode = {
                        val other = if (state.mode == BoardMode.Departures) {
                            BoardMode.Arrivals
                        } else {
                            BoardMode.Departures
                        }
                        onEvent(BoardEvent.ModeChanged(other, java.time.ZonedDateTime.now()))
                    },
                    onShowAll = {
                        onEvent(BoardEvent.FilterChanged(BoardFilter.All, java.time.ZonedDateTime.now()))
                    },
                    onClearFilter = { onEvent(BoardEvent.CallingAtCleared) },
                )
            }
        }
    }

    if (stationInfo != null) {
        StationInfoSheet(
            info = stationInfo,
            onDismiss = actions.onStationInfoDismiss,
            onOpenMap = actions.onOpenStationMap,
        )
    }
}

@Composable
private fun BoardChrome(
    mode: BoardMode,
    chips: List<ChipState>,
    strip: StripState?,
    favouriteNote: String?,
    onEvent: (BoardEvent) -> Unit,
    onTrackTrain: (String) -> Unit,
) {
    ModeSwitch(
        mode = mode,
        onMode = { onEvent(BoardEvent.ModeChanged(it, java.time.ZonedDateTime.now())) },
    )
    ChipRow(
        chips = chips,
        onChip = { kind ->
            when (kind) {
                ChipKind.All -> onEvent(BoardEvent.FilterChanged(BoardFilter.All, java.time.ZonedDateTime.now()))
                ChipKind.TowardStar -> onEvent(
                    BoardEvent.FilterChanged(BoardFilter.TowardStar, java.time.ZonedDateTime.now()),
                )
                ChipKind.Next60 -> onEvent(
                    BoardEvent.FilterChanged(BoardFilter.Next60, java.time.ZonedDateTime.now()),
                )
                ChipKind.CallingAt -> onEvent(BoardEvent.CallingAtTapped(java.time.ZonedDateTime.now()))
            }
        },
        onClearCallingAt = { onEvent(BoardEvent.CallingAtCleared) },
    )
    favouriteNote?.let { note ->
        Text(text = note, color = NeonMuted, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
    }
}

@Composable
private fun BoardTopBar(
    title: String,
    subtitle: String?,
    freshness: String?,
    freshnessView: FreshnessView? = null,
    pin: PinState? = null,
    showBoardActions: Boolean,
    menuOpen: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOverflow: () -> Unit,
    onMenuDismiss: () -> Unit,
    onStationInfo: () -> Unit,
    onPin: () -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = NeonCyan,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = NeonCyan,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NeonMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (freshnessView != null) {
                FreshnessPill(
                    view = freshnessView,
                    modifier = Modifier.padding(end = 4.dp),
                )
            } else if (freshness != null) {
                Text(
                    text = freshness,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NeonMuted,
                    modifier = Modifier.padding(end = 4.dp),
                )
            }
            if (showBoardActions) {
                pin?.let { PinStar(pin = it, onToggle = onPin) }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics { contentDescription = StationBoardChrome.REFRESH_BOARD },
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = StationBoardChrome.REFRESH_BOARD,
                        tint = NeonCyan,
                    )
                }
                Box {
                    IconButton(
                        onClick = onOverflow,
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .semantics { contentDescription = StationBoardChrome.MORE_OPTIONS },
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = StationBoardChrome.MORE_OPTIONS,
                            tint = NeonCyan,
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = onMenuDismiss) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.station_info)) },
                            onClick = onStationInfo,
                        )
                    }
                }
            }
        }
        pin?.message?.let { message ->
            Text(text = message, color = NeonMuted, modifier = Modifier.padding(horizontal = 12.dp))
        }
    }
}

@Composable
private fun PlaceholderList() {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        repeat(6) { BoardPlaceholderRow() }
    }
}

@Composable
private fun MessagePane(
    message: StationBoardUiState.Message,
    onTryAgain: () -> Unit,
    onSearchStations: () -> Unit,
    onShowOtherMode: () -> Unit,
    onShowAll: () -> Unit,
    onClearFilter: () -> Unit,
) {
    val copy = when (message.kind) {
        MessageKind.FirstLoadError -> stringResource(R.string.station_board_first_load_error)
        MessageKind.NotReady -> stringResource(R.string.station_board_not_ready)
        MessageKind.NoData -> stringResource(R.string.station_board_no_data)
        MessageKind.NoMoreToday -> if (message.mode == BoardMode.Arrivals) {
            stringResource(R.string.station_board_no_more_arrivals)
        } else {
            stringResource(R.string.station_board_no_more_departures)
        }
        MessageKind.FilterEmptyNext60 -> FilterEmptyCopy.NEXT_60
        MessageKind.FilterEmptyToward -> FilterEmptyCopy.TOWARD
        MessageKind.FilterEmptyCallingAt -> FilterEmptyCopy.callingAt(message.callingAtName ?: "that station")
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = copy, color = NeonOnBackground, style = MaterialTheme.typography.bodyLarge)
        when (message.kind) {
            MessageKind.FirstLoadError, MessageKind.NotReady -> {
                TextButton(
                    onClick = onTryAgain,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics { contentDescription = StationBoardChrome.TRY_AGAIN },
                ) {
                    Text(stringResource(R.string.station_board_try_again), color = NeonCyan)
                }
            }
            MessageKind.NoData -> {
                TextButton(
                    onClick = onSearchStations,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics { contentDescription = StationBoardChrome.SEARCH_STATIONS },
                ) {
                    Text(stringResource(R.string.station_board_search_stations), color = NeonCyan)
                }
            }
            MessageKind.NoMoreToday -> {
                if (message.otherModeHasUpcoming) {
                    val label = if (message.mode == BoardMode.Departures) {
                        stringResource(R.string.station_board_show_arrivals)
                    } else {
                        stringResource(R.string.station_board_show_departures)
                    }
                    TextButton(
                        onClick = onShowOtherMode,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Text(label, color = NeonCyan)
                    }
                }
            }
            MessageKind.FilterEmptyNext60, MessageKind.FilterEmptyToward -> {
                TextButton(
                    onClick = onShowAll,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(FilterEmptyCopy.SHOW_ALL, color = NeonCyan)
                }
            }
            MessageKind.FilterEmptyCallingAt -> {
                TextButton(
                    onClick = onClearFilter,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(FilterEmptyCopy.CLEAR_FILTER, color = NeonCyan)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StationInfoSheet(
    info: StationInfoState,
    onDismiss: () -> Unit,
    onOpenMap: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NeonBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SheetLine(stringResource(R.string.station_crs), info.code)
            SheetLine(stringResource(R.string.station_operator), info.operator)
            SheetLine(stringResource(R.string.station_address), info.address)
            SheetLine(stringResource(R.string.station_accessibility), info.accessibility)
            val mapUrl = info.stationMapUrl
            if (info.showMap && mapUrl != null) {
                TextButton(
                    onClick = { onOpenMap(mapUrl) },
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.station_open_map), color = NeonCyan)
                }
            }
        }
    }
}

@Composable
private fun SheetLine(label: String, value: String) {
    Column {
        Text(text = label, color = NeonMuted, style = MaterialTheme.typography.bodyMedium)
        Text(text = value, color = NeonOnBackground, style = MaterialTheme.typography.bodyLarge)
    }
}

private fun subtitle(header: HeaderState): String {
    val distance = header.distanceMetres
    return if (distance != null && distance > 0) {
        "${header.crs} · $distance m"
    } else {
        header.crs
    }
}

object StationBoardCopy {
    const val FIRST_LOAD_ERROR = "Couldn't load the board. Check your connection."
    const val NOT_READY = "Timetable is being updated. Try again in a moment."
    const val NO_DATA = "The timetable covers West Midlands Trains only."
    const val NO_MORE_DEPARTURES = "No more departures today"
    const val NO_MORE_ARRIVALS = "No more arrivals today"
}
