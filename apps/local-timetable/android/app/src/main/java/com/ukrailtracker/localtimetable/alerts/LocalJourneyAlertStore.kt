package com.ukrailtracker.localtimetable.alerts

import android.content.Context
import android.content.SharedPreferences
import com.ukrailtracker.localtimetable.domain.alerts.AlertSettings

/**
 * Local persistence for Epic 4 (`SCRUM-112` / Story 4.1) notification toggles:
 * master switch + 3 per-alert toggles (approaching stop, platform change, delay increase).
 */
class LocalJourneyAlertStore(
    context: Context,
) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSettings(): AlertSettings = AlertSettings(
        masterEnabled = prefs.getBoolean(KEY_MASTER_ENABLED, true),
        approachingStopEnabled = prefs.getBoolean(KEY_APPROACHING_ENABLED, true),
        platformChangeEnabled = prefs.getBoolean(KEY_PLATFORM_CHANGE_ENABLED, true),
        delayIncreaseEnabled = prefs.getBoolean(KEY_DELAY_INCREASE_ENABLED, true),
    )

    fun saveSettings(settings: AlertSettings) {
        prefs.edit()
            .putBoolean(KEY_MASTER_ENABLED, settings.masterEnabled)
            .putBoolean(KEY_APPROACHING_ENABLED, settings.approachingStopEnabled)
            .putBoolean(KEY_PLATFORM_CHANGE_ENABLED, settings.platformChangeEnabled)
            .putBoolean(KEY_DELAY_INCREASE_ENABLED, settings.delayIncreaseEnabled)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "local_journey_alert_settings"
        private const val KEY_MASTER_ENABLED = "master_enabled"
        private const val KEY_APPROACHING_ENABLED = "approaching_stop_enabled"
        private const val KEY_PLATFORM_CHANGE_ENABLED = "platform_change_enabled"
        private const val KEY_DELAY_INCREASE_ENABLED = "delay_increase_enabled"
    }
}
