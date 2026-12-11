package com.ukrailtracker.localtimetable.ui.placeholders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ukrailtracker.localtimetable.R
import com.ukrailtracker.localtimetable.config.AppConfig
import com.ukrailtracker.localtimetable.ui.theme.NeonMuted

@Composable
fun TabPlaceholder(
    title: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = stringResource(R.string.phase1_placeholder),
            style = MaterialTheme.typography.bodyLarge,
            color = NeonMuted,
        )
    }
}

@Composable
fun SettingsPlaceholder(
    config: AppConfig,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.nav_settings),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = stringResource(R.string.phase1_placeholder),
            style = MaterialTheme.typography.bodyLarge,
            color = NeonMuted,
        )
        Text(
            text = stringResource(R.string.settings_api_base),
            style = MaterialTheme.typography.bodyMedium,
            color = NeonMuted,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            text = config.apiBaseUrl,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = stringResource(R.string.settings_cognito),
            style = MaterialTheme.typography.bodyMedium,
            color = NeonMuted,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            text = if (config.authEnabled) {
                stringResource(R.string.settings_cognito_on)
            } else {
                stringResource(R.string.settings_cognito_off)
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}
