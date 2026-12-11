package com.ukrailtracker.localtimetable.ui.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ukrailtracker.localtimetable.R
import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.board.StationVBoardRow
import com.ukrailtracker.localtimetable.domain.time.londonClockLabel
import kotlinx.coroutines.delay

private val VBoardBg = Color(0xFF000000)
private val VBoardAmber = Color(0xFFFFB000)
private val VBoardHeader = Color(0xFFE8E8E8)
private val VBoardMuted = Color(0xFF9A7A30)
private val VBoardMode = Color(0xFFF5F5F5)
private val VBoardBorder = Color(0xFF222222)

@Composable
fun StationVBoard(
    board: StationVBoardUi,
    onToggleMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var clock by remember { mutableStateOf(board.clockLabel.ifBlank { londonClockLabel() }) }
    LaunchedEffect(Unit) {
        while (true) {
            clock = londonClockLabel()
            delay(1_000)
        }
    }

    val modeLabel = when (board.mode) {
        BoardMode.Departures -> stringResource(R.string.explore_vboard_departures)
        BoardMode.Arrivals -> stringResource(R.string.explore_vboard_arrivals)
    }
    val placeHeader = when (board.mode) {
        BoardMode.Departures -> stringResource(R.string.explore_vboard_destination)
        BoardMode.Arrivals -> stringResource(R.string.explore_vboard_from)
    }
    val toggleDesc = stringResource(R.string.explore_vboard_mode_toggle, modeLabel)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(VBoardBg, RoundedCornerShape(4.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        VBoardHeaderRow(placeHeader = placeHeader)
        Spacer(Modifier.height(2.dp))
        when {
            board.loading -> {
                VBoardEmptyRow(stringResource(R.string.explore_vboard_loading))
            }
            board.rows.isEmpty() -> {
                val empty = if (board.held) {
                    stringResource(R.string.explore_vboard_empty)
                } else {
                    stringResource(R.string.explore_vboard_loading)
                }
                VBoardEmptyRow(empty)
            }
            else -> {
                board.rows.forEach { row ->
                    VBoardDataRow(row)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        HorizontalDivider(color = VBoardBorder, thickness = 1.dp)
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.weight(1f))
            Text(
                text = modeLabel,
                color = VBoardMode,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                letterSpacing = 1.sp,
                modifier = Modifier
                    .semantics {
                        contentDescription = toggleDesc
                        role = Role.Button
                    }
                    .clickable(onClick = onToggleMode)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = clock,
                color = VBoardHeader,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun VBoardHeaderRow(placeHeader: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        HeaderCell(stringResource(R.string.explore_vboard_time), Modifier.width(48.dp))
        HeaderCell(placeHeader, Modifier.weight(1f))
        HeaderCell(stringResource(R.string.explore_vboard_plat), Modifier.width(36.dp))
        HeaderCell(stringResource(R.string.explore_vboard_expected), Modifier.width(64.dp))
    }
}

@Composable
private fun HeaderCell(text: String, modifier: Modifier) {
    Text(
        text = text,
        color = VBoardHeader,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.8.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
private fun VBoardDataRow(row: StationVBoardRow) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = row.scheduledTimeLabel,
            color = VBoardAmber,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            maxLines = 1,
            modifier = Modifier.width(48.dp),
        )
        Text(
            text = row.placeCrs,
            color = VBoardAmber,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = row.platform ?: "—",
            color = VBoardAmber,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            maxLines = 1,
            modifier = Modifier.width(36.dp),
        )
        Text(
            text = row.expectedLabel,
            color = VBoardAmber,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(64.dp),
        )
    }
}

@Composable
private fun VBoardEmptyRow(message: String) {
    Text(
        text = message,
        color = VBoardMuted,
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp,
        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    )
}
