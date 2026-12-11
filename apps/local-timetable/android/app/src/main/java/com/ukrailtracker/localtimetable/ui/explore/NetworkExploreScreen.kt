package com.ukrailtracker.localtimetable.ui.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ukrailtracker.localtimetable.R
import com.ukrailtracker.localtimetable.appContainer
import com.ukrailtracker.localtimetable.domain.AskResult
import com.ukrailtracker.localtimetable.domain.model.NetworkTrain
import com.ukrailtracker.localtimetable.ui.components.AppBarIconButton
import com.ukrailtracker.localtimetable.ui.components.AppScreen
import com.ukrailtracker.localtimetable.ui.theme.NeonAmber
import com.ukrailtracker.localtimetable.ui.theme.NeonCyan
import com.ukrailtracker.localtimetable.ui.theme.NeonMagenta
import com.ukrailtracker.localtimetable.ui.theme.NeonMuted
import com.ukrailtracker.localtimetable.ui.theme.NeonSurface

@Composable
fun NetworkExploreRoute(
    onBack: () -> Unit,
    onStationClick: (String) -> Unit,
    onTrainClick: (serviceGuid: String) -> Unit,
    onOpenPair: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val container = context.appContainer()
    val viewModel: NetworkExploreViewModel = viewModel(
        factory = NetworkExploreViewModel.factory(container.networkExploreRepository),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    AppScreen(
        title = stringResource(R.string.explore_network_title),
        modifier = modifier,
        onBack = onBack,
        actions = {
            AppBarIconButton(
                imageVector = Icons.Default.Refresh,
                contentDescription = stringResource(R.string.explore_refresh),
                onClick = viewModel::refresh,
            )
        },
    ) {
        NetworkExploreScreen(
            state = state,
            onStationClick = onStationClick,
            onTrainClick = onTrainClick,
            onOpenPair = onOpenPair,
            onRetry = viewModel::refresh,
        )
    }
}

@Composable
fun NetworkExploreScreen(
    state: NetworkExploreUiState,
    onStationClick: (String) -> Unit,
    onTrainClick: (String) -> Unit,
    onOpenPair: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        state.loading -> {
            Column(
                modifier = modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(color = NeonCyan)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.explore_loading), color = NeonMuted)
            }
        }
        state.error != null && state.trains.isEmpty() && state.diagram == null -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = state.errorMessage ?: "No data can be retrieved",
                    color = NeonMagenta,
                )
                TextButton(onClick = onRetry) {
                    Text(stringResource(R.string.explore_retry), color = NeonCyan)
                }
            }
        }
        else -> {
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = stringResource(
                                    R.string.explore_network_summary,
                                    state.trainCount,
                                    state.problemCount,
                                ),
                                color = NeonMuted,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            state.calendarDate?.let {
                                Text(
                                    text = stringResource(R.string.explore_calendar_date, it),
                                    color = NeonMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        TextButton(onClick = onOpenPair) {
                            Text(stringResource(R.string.explore_open_pair), color = NeonCyan)
                        }
                    }
                }
                if (state.errorMessage != null) {
                    item {
                        Text(
                            text = state.errorMessage,
                            color = if (state.error?.kind == AskResult.Kind.Comms) {
                                NeonAmber
                            } else {
                                NeonMagenta
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                val diagram = state.diagram
                if (diagram != null) {
                    item {
                        Text(
                            text = stringResource(R.string.explore_map_heading),
                            color = NeonCyan,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                        )
                    }
                    item {
                        NetworkSchematicCanvas(
                            diagram = diagram,
                            corridors = state.paintedCorridors.ifEmpty { diagram.corridors },
                            stations = state.stations,
                            markers = state.markers,
                            onStationClick = onStationClick,
                            onTrainClick = onTrainClick,
                        )
                    }
                }
                item {
                    Text(
                        text = stringResource(R.string.explore_trains_heading),
                        color = NeonCyan,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    )
                    if (state.listTruncated) {
                        Text(
                            text = stringResource(
                                R.string.explore_trains_truncated,
                                state.trains.size,
                                state.trainCount,
                            ),
                            color = NeonMuted,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                }
                items(state.trains, key = { it.serviceGuid }) { train ->
                    NetworkTrainRow(train = train, onClick = { onTrainClick(train.serviceGuid) })
                }
            }
        }
    }
}

@Composable
private fun NetworkTrainRow(
    train: NetworkTrain,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(NeonSurface, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${train.originCrs ?: "—"} → ${train.destCrs ?: "—"}",
                color = NeonCyan,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = train.scheduledTime ?: "—",
                color = NeonMuted,
                fontFamily = FontFamily.Monospace,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = train.statusLabel.wire + if (train.problem) " · problem" else "",
            color = if (train.problem) NeonAmber else NeonMuted,
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            text = train.serviceGuid.take(12),
            color = NeonMuted,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
        )
    }
}
