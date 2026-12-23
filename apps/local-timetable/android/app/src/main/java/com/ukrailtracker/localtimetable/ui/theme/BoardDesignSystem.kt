package com.ukrailtracker.localtimetable.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.model.CallingPointStop
import com.ukrailtracker.localtimetable.domain.model.RowStatus
import com.ukrailtracker.localtimetable.domain.model.Station
import com.ukrailtracker.localtimetable.domain.session.ExpandState
import com.ukrailtracker.localtimetable.domain.session.ExpandStatus
import com.ukrailtracker.localtimetable.domain.session.Freshness
import com.ukrailtracker.localtimetable.domain.session.FreshnessView
import com.ukrailtracker.localtimetable.ui.station.BoardChromeMapper
import com.ukrailtracker.localtimetable.ui.station.BoardRowMapper
import com.ukrailtracker.localtimetable.ui.station.BoardRowUi
import com.ukrailtracker.localtimetable.ui.station.BoardUiTestTags
import com.ukrailtracker.localtimetable.ui.station.CallingPointsCopy
import com.ukrailtracker.localtimetable.ui.station.ChipKind
import com.ukrailtracker.localtimetable.ui.station.ChipRowCopy
import com.ukrailtracker.localtimetable.ui.station.ChipState
import com.ukrailtracker.localtimetable.ui.station.DisruptionChipState
import com.ukrailtracker.localtimetable.ui.station.EarlierStripCopy
import com.ukrailtracker.localtimetable.ui.station.ModeSwitchCopy
import com.ukrailtracker.localtimetable.ui.station.PinState
import com.ukrailtracker.localtimetable.ui.station.StripState

object NeonRow {
    val stripWidth: Dp = 3.dp
    val verticalPadding: Dp = 8.dp
    val horizontalPadding: Dp = 10.dp
    const val STRIP_WIDTH_PX = 3
}

object BoardChromeMetrics {
    const val MIN_TOUCH_DP = 48
}

object FreshnessPillCopy {
    fun visible(view: FreshnessView): String =
        "${stateWord(view.state)} · ${view.shortAge}"

    fun spoken(view: FreshnessView): String =
        "${stateWord(view.state)}, updated ${view.spokenAge}"

    fun color(state: Freshness): Color = when (state) {
        Freshness.Live -> NeonGreen
        Freshness.Cached -> NeonMuted
        Freshness.Stale -> NeonAmber
    }

    fun stateWord(state: Freshness): String = when (state) {
        Freshness.Live -> "Live"
        Freshness.Cached -> "Cached"
        Freshness.Stale -> "Stale"
    }
}

@Composable
fun FreshnessPill(
    view: FreshnessView,
    modifier: Modifier = Modifier,
) {
    val spoken = FreshnessPillCopy.spoken(view)
    Text(
        text = FreshnessPillCopy.visible(view),
        style = MaterialTheme.typography.bodyMedium,
        color = FreshnessPillCopy.color(view.state),
        modifier = modifier
            .testTag(BoardUiTestTags.FRESHNESS_PILL)
            .semantics {
                contentDescription = spoken
                if (view.announce != null) {
                    liveRegion = LiveRegionMode.Polite
                }
            },
    )
}

@Composable
fun DisruptionChip(
    chip: DisruptionChipState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = chip.text,
            style = MaterialTheme.typography.bodyMedium,
            color = NeonAmber,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .sizeIn(
                    minWidth = BoardChromeMetrics.MIN_TOUCH_DP.dp,
                    minHeight = BoardChromeMetrics.MIN_TOUCH_DP.dp,
                )
                .semantics { contentDescription = chip.closeName },
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = chip.closeName,
                tint = NeonAmber,
            )
        }
    }
}

fun statusColor(status: RowStatus, cancelled: Boolean): Color = when {
    cancelled || status == RowStatus.Cancelled || status == RowStatus.Deactivated -> NeonMagenta
    status == RowStatus.Delayed -> NeonAmber
    status == RowStatus.OnTime -> NeonCyan
    else -> NeonMuted
}

@Composable
fun BoardRow(
    row: BoardRowUi,
    modifier: Modifier = Modifier,
    onToggle: (() -> Unit)? = null,
) {
    val color = statusColor(row.status, row.isCancelled)
    val timeColor = if (row.pastStrip) NeonMuted else NeonOnBackground
    val place = if (row.arrivalsFrom) "from ${row.placeName}" else row.placeName
    val spoken = buildString {
        append(row.spokenPhrase)
        if (row.showChevron) {
            append(if (row.expanded) ", expanded" else ", collapsed")
        }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag(BoardUiTestTags.boardRow(row.key))
            .sizeIn(
                minWidth = BoardChromeMetrics.MIN_TOUCH_DP.dp,
                minHeight = BoardChromeMetrics.MIN_TOUCH_DP.dp,
            )
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .then(
                if (row.showChevron && onToggle != null) {
                    Modifier.clickable(onClick = onToggle)
                } else {
                    Modifier
                },
            )
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(NeonRow.stripWidth)
                .height(40.dp)
                .background(color),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(
                    horizontal = NeonRow.horizontalPadding,
                    vertical = NeonRow.verticalPadding,
                ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = row.scheduledLabel,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                    color = timeColor,
                )
                row.expectedLabel?.let { expected ->
                    Text(
                        text = expected,
                        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                        color = if (row.pastStrip) NeonMuted else color,
                    )
                }
                row.delayLabel?.let { delay ->
                    Text(
                        text = delay,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NeonAmber,
                    )
                }
                Text(
                    text = place,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        textDecoration = if (row.isCancelled) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                    color = NeonOnBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = row.platformDisplay,
                    style = MaterialTheme.typography.bodyLarge,
                    color = NeonOnBackground,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = row.operatorName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NeonMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val hint = row.callingHint
                if (!hint.isNullOrBlank()) {
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NeonMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                Text(
                    text = row.statusWord,
                    style = MaterialTheme.typography.bodyMedium,
                    color = color,
                )
                if (row.showChevron) {
                    Icon(
                        imageVector = if (row.expanded) {
                            Icons.Default.KeyboardArrowUp
                        } else {
                            Icons.Default.KeyboardArrowDown
                        },
                        contentDescription = if (row.expanded) "expanded" else "collapsed",
                        tint = NeonCyan,
                    )
                }
            }
        }
    }
}

@Composable
fun BoardPlaceholderRow(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(NeonRow.stripWidth)
                .height(40.dp)
                .background(NeonMuted),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(
                    horizontal = NeonRow.horizontalPadding,
                    vertical = NeonRow.verticalPadding,
                ),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(14.dp)
                    .background(NeonSurface),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.45f)
                    .height(12.dp)
                    .background(NeonSurface),
            )
        }
    }
}

@Composable
fun ModeSwitch(
    mode: BoardMode,
    onMode: (BoardMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(BoardMode.Departures, BoardMode.Arrivals).forEach { option ->
            val selected = option == mode
            val name = ModeSwitchCopy.accessibleName(option, selected)
            Text(
                text = ModeSwitchCopy.label(option),
                color = if (selected) NeonCyan else NeonMuted,
                style = MaterialTheme.typography.bodyLarge.copy(
                    textDecoration = if (selected) TextDecoration.Underline else TextDecoration.None,
                ),
                modifier = Modifier
                    .testTag(
                        if (option == BoardMode.Departures) {
                            BoardUiTestTags.MODE_DEPARTURES
                        } else {
                            BoardUiTestTags.MODE_ARRIVALS
                        },
                    )
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .background(if (selected) NeonSurface else Color.Transparent, RoundedCornerShape(8.dp))
                    .border(1.dp, if (selected) NeonCyan else NeonOutlineStrong, RoundedCornerShape(8.dp))
                    .clickable(enabled = !selected) { onMode(option) }
                    .semantics { contentDescription = name }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
fun ChipRow(
    chips: List<ChipState>,
    onChip: (ChipKind) -> Unit,
    onClearCallingAt: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        chips.forEach { chip ->
            val outline = if (chip.dimmed || chip.unavailable) NeonOutlineStrong else if (chip.selected) NeonCyan else NeonOutlineStrong
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .testTag(BoardUiTestTags.chip(chip.kind))
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .background(if (chip.selected) NeonSurface else Color.Transparent, RoundedCornerShape(8.dp))
                    .border(1.dp, outline, RoundedCornerShape(8.dp))
                    .clickable(enabled = !chip.dimmed && !chip.selected) { onChip(chip.kind) }
                    .semantics { contentDescription = chip.accessibleName }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Column {
                    Text(
                        text = chip.label,
                        color = if (chip.selected) NeonCyan else NeonMuted,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            textDecoration = if (chip.selected) {
                                TextDecoration.Underline
                            } else {
                                TextDecoration.None
                            },
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (chip.dimmed) {
                        Text(
                            text = ChipRowCopy.DEPARTURES_ONLY,
                            color = NeonMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                if (chip.showClose) {
                    IconButton(
                        onClick = onClearCallingAt,
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .semantics { contentDescription = "Clear filter" },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear filter",
                            tint = NeonCyan,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PinStar(
    pin: PinState,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onToggle,
        modifier = modifier
            .testTag(BoardUiTestTags.PIN_STAR)
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .focusable()
            .semantics { contentDescription = pin.accessibleName },
    ) {
        Icon(
            imageVector = if (pin.pinned) Icons.Filled.Star else Icons.Outlined.Star,
            contentDescription = pin.accessibleName,
            tint = NeonCyan,
        )
    }
}

@Composable
fun EarlierStrip(
    strip: StripState,
    onToggle: () -> Unit,
    onShowEarlier: () -> Unit,
    onRowToggle: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    expansions: Map<String, ExpandState> = emptyMap(),
    thisCrs: String = "",
    callingAtCrs: String? = null,
    stationsByCrs: Map<String, Station> = emptyMap(),
    onRetry: (String, String) -> Unit = { _, _ -> },
    onTrackTrain: (String) -> Unit = {},
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(BoardUiTestTags.EARLIER_STRIP)
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .clickable(onClick = onToggle)
                .semantics { contentDescription = strip.accessibleName },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = strip.label,
                color = NeonMuted,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (strip.expanded) EarlierStripCopy.HIDE else EarlierStripCopy.SHOW,
                color = NeonCyan,
            )
        }
        if (strip.expanded) {
            strip.rows.forEach { row ->
                BoardRow(
                    row = row,
                    onToggle = {
                        val guid = row.serviceGuid ?: return@BoardRow
                        onRowToggle(guid, row.runDate)
                    },
                )
                val guid = row.serviceGuid
                if (row.expanded && guid != null) {
                    val expansion = expansions[ExpandState.key(guid, row.runDate)]
                    if (expansion != null) {
                        CallingPointsPane(
                            expansion = expansion,
                            thisCrs = thisCrs,
                            callingAtCrs = callingAtCrs,
                            stationsByCrs = stationsByCrs,
                            cancelled = row.isCancelled,
                            onRetry = { onRetry(guid, row.runDate) },
                            onTrackTrain = { onTrackTrain(guid) },
                        )
                    }
                }
            }
            when {
                strip.atCutover -> Text(
                    text = EarlierStripCopy.CUTOVER,
                    color = NeonMuted,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                strip.showEarlier || strip.emptyHour -> TextButton(
                    onClick = onShowEarlier,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics { contentDescription = EarlierStripCopy.SHOW_EARLIER },
                ) {
                    Text(EarlierStripCopy.SHOW_EARLIER, color = NeonCyan)
                }
            }
            Text(
                text = EarlierStripCopy.NOW,
                color = NeonCyan,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
fun CallingPointsPane(
    expansion: ExpandState,
    thisCrs: String,
    callingAtCrs: String?,
    stationsByCrs: Map<String, Station>,
    cancelled: Boolean,
    onRetry: () -> Unit,
    onTrackTrain: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 8.dp)) {
        when (expansion.status) {
            ExpandStatus.Loading -> Text(CallingPointsCopy.LOADING, color = NeonMuted)
            ExpandStatus.Failed -> {
                Text(CallingPointsCopy.FAILED, color = NeonOnBackground)
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(CallingPointsCopy.TRY_AGAIN, color = NeonCyan)
                }
            }
            ExpandStatus.Loaded -> {
                val hereIndex = BoardChromeMapper.thisStationIndex(expansion.stops, thisCrs)
                expansion.stops.forEachIndexed { index, stop ->
                    CallingPointLine(
                        stop = stop,
                        thisCrs = thisCrs,
                        callingAtCrs = callingAtCrs,
                        stationsByCrs = stationsByCrs,
                        passed = BoardChromeMapper.callingPointPassed(index, hereIndex),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = onTrackTrain,
                        enabled = !cancelled && expansion.guid.isNotBlank(),
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .semantics { contentDescription = CallingPointsCopy.TRACK_TRAIN },
                    ) {
                        Text(CallingPointsCopy.TRACK_TRAIN, color = NeonCyan)
                    }
                    TextButton(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .semantics { contentDescription = CallingPointsCopy.ALERT },
                    ) {
                        Text(CallingPointsCopy.ALERT, color = NeonMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun CallingPointLine(
    stop: CallingPointStop,
    thisCrs: String,
    callingAtCrs: String?,
    stationsByCrs: Map<String, Station>,
    passed: Boolean,
) {
    val crs = stop.crs?.trim()?.uppercase().orEmpty()
    val name = BoardRowMapper.placeName(crs.ifBlank { "?" }, stationsByCrs)
    val booked = stop.publicDep ?: stop.publicArr
    val expected = stop.forecastDep ?: stop.forecastArr
    val here = crs == thisCrs.trim().uppercase()
    val calling = callingAtCrs != null && crs == callingAtCrs.trim().uppercase()
    val color = when {
        here || calling -> NeonCyan
        passed -> NeonMuted
        else -> NeonOnBackground
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = booked?.let(BoardRowMapper::clockLabel) ?: "—", color = color)
        expected?.let { Text(text = BoardRowMapper.clockLabel(it), color = color) }
        Text(text = name, color = color, modifier = Modifier.weight(1f))
        Text(text = stop.platform ?: "—", color = color)
    }
}
