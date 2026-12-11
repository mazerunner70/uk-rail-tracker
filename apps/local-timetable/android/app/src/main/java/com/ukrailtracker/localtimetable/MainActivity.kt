package com.ukrailtracker.localtimetable

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.lifecycleScope
import com.ukrailtracker.localtimetable.ui.auth.AuthGate
import com.ukrailtracker.localtimetable.ui.navigation.AppNavHost
import com.ukrailtracker.localtimetable.ui.theme.LocalTimetableTheme
import com.ukrailtracker.localtimetable.ui.theme.NeonBackground
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleAuthIntent(intent)
        val barColor = NeonBackground.toArgb()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(barColor),
            navigationBarStyle = SystemBarStyle.dark(barColor),
        )
        setContent {
            LocalTimetableTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = NeonBackground,
                ) {
                    val container = appContainer()
                    AuthGate(auth = container.cognitoAuth) {
                        AppNavHost()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthIntent(intent)
    }

    private fun handleAuthIntent(intent: Intent?) {
        val auth = appContainer().cognitoAuth
        if (!auth.authEnabled) return
        lifecycleScope.launch {
            try {
                val completed = auth.completeRedirectIfPresent(intent)
                if (completed) {
                    // Drop the auth URI so rotation / recreate does not re-exchange.
                    setIntent(Intent(intent).also { it.data = null })
                }
            } catch (e: Exception) {
                Toast.makeText(
                    this@MainActivity,
                    getString(R.string.auth_sign_in_failed, e.message ?: ""),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
}
