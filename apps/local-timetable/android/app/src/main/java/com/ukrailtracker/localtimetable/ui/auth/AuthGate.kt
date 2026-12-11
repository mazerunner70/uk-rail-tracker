package com.ukrailtracker.localtimetable.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ukrailtracker.localtimetable.R
import com.ukrailtracker.localtimetable.auth.CognitoAuthManager
import com.ukrailtracker.localtimetable.ui.theme.NeonCyan
import com.ukrailtracker.localtimetable.ui.theme.NeonMuted

/**
 * FE parity: when Cognito is configured, require Hosted UI before the main app.
 */
@Composable
fun AuthGate(
    auth: CognitoAuthManager,
    content: @Composable () -> Unit,
) {
    if (!auth.authEnabled) {
        content()
        return
    }
    val signedIn by auth.authenticated.collectAsStateWithLifecycle()
    if (signedIn) {
        content()
    } else {
        SignInScreen(onSignIn = { auth.beginSignIn() })
    }
}

@Composable
private fun SignInScreen(onSignIn: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.auth_sign_in_title),
            style = MaterialTheme.typography.headlineSmall,
            color = NeonCyan,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.auth_sign_in_body),
            style = MaterialTheme.typography.bodyMedium,
            color = NeonMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp, bottom = 24.dp),
        )
        Button(onClick = onSignIn) {
            Text(text = stringResource(R.string.auth_sign_in_action))
        }
        TextButton(onClick = onSignIn) {
            Text(
                text = stringResource(R.string.auth_sign_in_retry),
                color = NeonCyan,
            )
        }
    }
}
