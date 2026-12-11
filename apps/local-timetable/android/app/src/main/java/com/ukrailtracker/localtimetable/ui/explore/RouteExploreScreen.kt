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
import com.ukrailtracker.localtimetable.domain.route.RouteLiveTrain
import com.ukrailtracker.localtimetable.domain.route.RouteTrack
import com.ukrailtracker.localtimetable.domain.route.TrainPlace
import com.ukrailtracker.localtimetable.domain.spine.SideBranch
import com.ukrailtracker.localtimetable.ui.components.AppBarIconButton
import com.ukrailtracker.localtimetable.ui.components.AppScreen
import com.ukrailtracker.localtimetable.ui.theme.NeonAmber
import com.ukrailtracker.localtimetable.ui.theme.NeonCyan
import com.ukrailtracker.localtimetable.ui.theme.NeonMagenta
import com.ukrailtracker.localtimetable.ui.theme.NeonMuted
import com.ukrailtracker.localtimetable.ui.theme.NeonSurface

@Composable
fun RouteExploreRoute(
    track: RouteTrack,
    onBack: () -> Unit,
    onTrainClick: (serviceGuid: String, originCrs: String?, destCrs: String?) -> Unit,
    onOpenNetwork: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val container = context.appContainer()
    val viewModel: RouteExploreViewModel = viewModel(
        key = when (track) {
            is RouteTrack.Station -> "route-station-${track.crs}"
            is RouteTrack.Train -> "route-train-${track.serviceGuid}"
        },
        factory = RouteExploreViewModel.factory(
            track = track,
            feed = container.networkExploreRepository,
            api = container.apiClient,
        ),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val title = when (val s = state) {
        is RouteExploreUiState.Content -> s.title
        else -> stringResource(R.string.explore_route_title)
    }

    AppScreen(
        title = title,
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
        when (val s = state) {
            RouteExploreUiState.Loading -> CenterLoading()
            is RouteExploreUiState.Error -> CenterError(s.message, viewModel::refresh)
            is RouteExploreUiState.Content -> RouteExploreContent(
                state = s,
                onTrainClick = onTrainClick,
                onOpenNetwork = onOpenNetwork,
                onToggleBoardMode = viewModel::toggleBoardMode,
            )
        }
    }
}

@Composable
private fun RouteExploreContent(
    state: RouteExploreUiState.Content,
    onTrainClick: (String, String?, String?) -> Unit,
    onOpenNetwork: () -> Unit,
    onToggleBoardMode: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            TextButton(onClick = onOpenNetwork) {
                Text(stringResource(R.string.explore_back_network), color = NeonCyan)
            }
        }
        if (state.bannerError != null) {
            item {
                Text(
                    text = state.bannerError,
                    color = NeonAmber,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        item {
            StationVBoard(
                board = state.vboard,
                onToggleMode = onToggleBoardMode,
            )
        }
        item {
            Text(
                text = stringResource(R.string.explore_spine_heading),
                color = NeonCyan,
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(6.dp))
            RouteStripCanvas(
                layout = state.strip,
                focusCrs = state.focusCrs,
                selectedGuid = state.selectedGuid,
                onTrainClick = { guid ->
                    val train = state.snapshot.trainsOnStrip.find { it.serviceGuid == guid }
                    onTrainClick(guid, train?.originCrs, train?.destCrs)
                },
            )
        }
        if (state.snapshot.sideBranches.isNotEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.explore_branches_heading),
                    color = NeonCyan,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            items(state.snapshot.sideBranches) { branch ->
                SideBranchRow(branch)
            }
        }
        state.focusCrs?.let { crs ->
            val agg = state.snapshot.aggregates.find { it.crs == crs }
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(NeonSurface, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.explore_selected_station, crs),
                        color = NeonCyan,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(
                            R.string.explore_station_counts,
                            agg?.atCount ?: 0,
                            agg?.approachingCount ?: 0,
                        ),
                        color = NeonMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        item {
            Text(
                text = stringResource(
                    R.string.explore_trains_on_strip,
                    state.snapshot.trainsOnStrip.size,
                ),
                color = NeonCyan,
                style = MaterialTheme.typography.titleMedium,
            )
        }
        items(state.snapshot.trainsOnStrip, key = { it.serviceGuid }) { train ->
            RouteTrainRow(
                train = train,
                onClick = { onTrainClick(train.serviceGuid, train.originCrs, train.destCrs) },
            )
        }
    }
}

@Composable
private fun SideBranchRow(branch: SideBranch) {
    Text(
        text = "${branch.junctionCrs} → ${branch.stations.joinToString(" · ")}",
        color = NeonMuted,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier
            .fillMaxWidth()
            .background(NeonSurface, RoundedCornerShape(8.dp))
            .padding(10.dp),
    )
}

@Composable
private fun RouteTrainRow(
    train: RouteLiveTrain,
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
                text = placeLabel(train.place),
                color = NeonMuted,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
        Text(
            text = train.statusLabel.wire,
            color = if (train.problem) NeonAmber else NeonMuted,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private fun placeLabel(place: TrainPlace?): String = when (place) {
    null -> "—"
    is TrainPlace.AtStation -> "@${place.crs}"
    is TrainPlace.Between -> "${place.fromCrs}→${place.toCrs}"
}

@Composable
private fun CenterLoading() {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(color = NeonCyan)
    }
}

@Composable
private fun CenterError(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, color = NeonMagenta)
        TextButton(onClick = onRetry) {
            Text(stringResource(R.string.explore_retry), color = NeonCyan)
        }
    }
}
