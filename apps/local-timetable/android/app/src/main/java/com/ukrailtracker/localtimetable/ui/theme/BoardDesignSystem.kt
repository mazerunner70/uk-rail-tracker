package com.ukrailtracker.localtimetable.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ukrailtracker.localtimetable.domain.model.RowStatus
import com.ukrailtracker.localtimetable.domain.session.Freshness
import com.ukrailtracker.localtimetable.domain.session.FreshnessView
import com.ukrailtracker.localtimetable.ui.station.BoardRowUi
import com.ukrailtracker.localtimetable.ui.station.DisruptionChipState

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
        modifier = modifier.semantics {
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
) {
    val color = statusColor(row.status, row.isCancelled)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = row.spokenPhrase }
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
                    color = NeonOnBackground,
                )
                row.expectedLabel?.let { expected ->
                    Text(
                        text = expected,
                        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                        color = color,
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
                    text = row.placeName,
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
            ) {
                Text(
                    text = row.operatorName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NeonMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = row.statusWord,
                    style = MaterialTheme.typography.bodyMedium,
                    color = color,
                )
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
