package com.ukrailtracker.localtimetable.data.local.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.homeWorkPresetDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "home_work_preset",
)

/**
 * 2-tap Home & Work commute preset with optional target departure times (minutes from midnight).
 * Used by Release 0.6 Epic 1 (SCRUM-89) and KDD-010 direction inference.
 */
data class HomeWorkPreset(
    val homeCrs: String? = null,
    val workCrs: String? = null,
    val morningTargetMinutes: Int? = null,
    val eveningTargetMinutes: Int? = null,
) {
    /**
     * When near Home, default destination is Work; when near Work, default destination is Home.
     * Guards against returning the same station as origin.
     */
    fun inferDestinationFor(originCrs: String): String? {
        val norm = originCrs.trim().uppercase()
        val home = homeCrs?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
        val work = workCrs?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
        return when (norm) {
            home -> work?.takeIf { it != norm }
            work -> home?.takeIf { it != norm }
            else -> null
        }
    }
}

class HomeWorkPresetStore(private val context: Context) {
    private val homeKey = stringPreferencesKey("home_crs")
    private val workKey = stringPreferencesKey("work_crs")
    private val morningTargetKey = intPreferencesKey("morning_target_minutes")
    private val eveningTargetKey = intPreferencesKey("evening_target_minutes")

    val presetFlow: Flow<HomeWorkPreset> = context.homeWorkPresetDataStore.data.map { prefs ->
        HomeWorkPreset(
            homeCrs = prefs[homeKey]?.trim()?.uppercase()?.takeIf { it.isNotBlank() },
            workCrs = prefs[workKey]?.trim()?.uppercase()?.takeIf { it.isNotBlank() },
            morningTargetMinutes = prefs[morningTargetKey]?.coerceIn(0, 1439),
            eveningTargetMinutes = prefs[eveningTargetKey]?.coerceIn(0, 1439),
        )
    }

    suspend fun getPreset(): HomeWorkPreset = presetFlow.first()

    suspend fun setHome(crs: String?, targetMinutes: Int? = null) {
        context.homeWorkPresetDataStore.edit { prefs ->
            val norm = crs?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
            if (norm == null) prefs.remove(homeKey) else prefs[homeKey] = norm
            if (targetMinutes == null) prefs.remove(morningTargetKey) else prefs[morningTargetKey] = targetMinutes.coerceIn(0, 1439)
        }
    }

    suspend fun setWork(crs: String?, targetMinutes: Int? = null) {
        context.homeWorkPresetDataStore.edit { prefs ->
            val norm = crs?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
            if (norm == null) prefs.remove(workKey) else prefs[workKey] = norm
            if (targetMinutes == null) prefs.remove(eveningTargetKey) else prefs[eveningTargetKey] = targetMinutes.coerceIn(0, 1439)
        }
    }

    suspend fun clear() {
        context.homeWorkPresetDataStore.edit { prefs ->
            prefs.remove(homeKey)
            prefs.remove(workKey)
            prefs.remove(morningTargetKey)
            prefs.remove(eveningTargetKey)
        }
    }
}
