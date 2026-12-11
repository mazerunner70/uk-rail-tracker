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
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import com.ukrailtracker.localtimetable.domain.model.PairTrain
import com.ukrailtracker.localtimetable.ui.components.AppBarIconButton
import com.ukrailtracker.localtimetable.ui.components.AppScreen
import com.ukrailtracker.localtimetable.ui.theme.NeonAmber
import com.ukrailtracker.localtimetable.ui.theme.NeonCyan
import com.ukrailtracker.localtimetable.ui.theme.NeonMagenta
import com.ukrailtracker.localtimetable.ui.theme.NeonMuted
import com.ukrailtracker.localtimetable.ui.theme.NeonOutline
import com.ukrailtracker.localtimetable.ui.theme.NeonSurface

@Composable
fun PairExploreRoute(
    earlierCrs: String,
    laterCrs: String,
    onBack: () -> Unit,
    onOpenNetwork: () -> Unit,
    onTrainClick: (serviceGuid: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val container = context.appContainer()
    val viewModel: PairExploreViewModel = viewModel(
        key = "pair-$earlierCrs-$laterCrs",
        factory = PairExploreViewModel.factory(
            earlierCrs = earlierCrs,
            laterCrs = laterCrs,
            feed = container.networkExploreRepository,
        ),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    AppScreen(
        title = stringResource(R.string.explore_pair_title),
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
        PairExploreScreen(
            state = state,
            onEarlierChange = viewModel::setEarlier,
            onLaterChange = viewModel::setLater,
            onSwap = viewModel::swap,
            onOpenNetwork = onOpenNetwork,
            onTrainClick = onTrainClick,
            onRetry = viewModel::refresh,
        )
    }
}

@Composable
fun PairExploreScreen(
    state: PairExploreUiState,
    onEarlierChange: (String) -> Unit,
    onLaterChange: (String) -> Unit,
    onSwap: () -> Unit,
    onOpenNetwork: () -> Unit,
    onTrainClick: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.loading) {
        Column(
            modifier = modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(color = NeonCyan)
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            TextButton(onClick = onOpenNetwork) {
                Text(stringResource(R.string.explore_back_network), color = NeonCyan)
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CrsField(
                    label = stringResource(R.string.explore_pair_earlier),
                    value = state.earlierCrs,
                    onValueChange = onEarlierChange,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onSwap) {
                    Icon(Icons.Default.SwapVert, contentDescription = stringResource(R.string.journey_swap), tint = NeonCyan)
                }
                CrsField(
                    label = stringResource(R.string.explore_pair_later),
                    value = state.laterCrs,
                    onValueChange = onLaterChange,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        item {
            Text(
                text = stringResource(
                    R.string.explore_pair_counts,
                    state.running,
                    state.problems,
                    state.cancelled,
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
        if (state.error != null) {
            item {
                Text(state.error, color = NeonAmber)
                TextButton(onClick = onRetry) {
                    Text(stringResource(R.string.explore_retry), color = NeonCyan)
                }
            }
        }
        if (state.trains.isEmpty() && state.error == null) {
            item {
                Text(stringResource(R.string.explore_pair_empty), color = NeonMuted)
            }
        }
        items(
            items = state.trains,
            key = { it.serviceGuid ?: it.trainUid ?: it.hashCode().toString() },
        ) { train ->
            PairTrainRow(
                train = train,
                onClick = { train.serviceGuid?.let(onTrainClick) },
            )
        }
    }
}

@Composable
private fun CrsField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.take(3).uppercase()) },
        label = { Text(label) },
        singleLine = true,
        modifier = modifier,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = NeonCyan,
            unfocusedBorderColor = NeonOutline,
            focusedLabelColor = NeonCyan,
            unfocusedLabelColor = NeonMuted,
            focusedTextColor = NeonCyan,
            unfocusedTextColor = NeonCyan,
            cursorColor = NeonCyan,
        ),
    )
}

@Composable
private fun PairTrainRow(
    train: PairTrain,
    onClick: () -> Unit,
) {
    val clickable = train.serviceGuid != null
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(NeonSurface, RoundedCornerShape(10.dp))
            .then(if (clickable) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(12.dp),
    ) {
        Text(
            text = train.serviceGuid ?: train.trainUid ?: "—",
            color = NeonCyan,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = buildString {
                append(train.status)
                if (train.reachedCrs != null || train.nextCrs != null) {
                    append(" · ")
                    append(train.reachedCrs ?: "—")
                    append(" → ")
                    append(train.nextCrs ?: "—")
                }
            },
            color = if (train.issue) NeonAmber else NeonMuted,
            style = MaterialTheme.typography.bodySmall,
        )
        train.cancellationLabel?.let { label ->
            Text(label, color = NeonMagenta, style = MaterialTheme.typography.bodySmall)
        }
    }
}
