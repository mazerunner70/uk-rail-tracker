package com.ukrailtracker.localtimetable.data.local.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ukrailtracker.localtimetable.domain.commute.CommuteFavouritesAccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.favouritesDataStore: DataStore<Preferences> by preferencesDataStore(name = "favourites")

class FavouritesStore(private val context: Context) : CommuteFavouritesAccess {
    private val key = stringSetPreferencesKey("favourite_stations")

    val favouritesFlow: Flow<List<String>> = context.favouritesDataStore.data.map { prefs ->
        prefs[key].orEmpty()
            .map { it.trim().uppercase() }
            .filter { it.isNotBlank() }
            .sorted()
    }

    override suspend fun getFavourites(): List<String> = favouritesFlow.first()

    suspend fun add(crs: String) {
        val normalised = crs.trim().uppercase()
        if (normalised.isBlank()) return
        context.favouritesDataStore.edit { prefs ->
            val next = prefs[key].orEmpty().toMutableSet()
            next.add(normalised)
            prefs[key] = next
        }
    }

    /** Replace the favourite set (used by debug simulator seeding). */
    suspend fun replaceAll(crsList: Collection<String>) {
        val next = crsList
            .map { it.trim().uppercase() }
            .filter { it.isNotBlank() }
            .toSet()
        context.favouritesDataStore.edit { prefs ->
            prefs[key] = next
        }
    }

    suspend fun remove(crs: String) {
        val normalised = crs.trim().uppercase()
        context.favouritesDataStore.edit { prefs ->
            val next = prefs[key].orEmpty().toMutableSet()
            next.remove(normalised)
            prefs[key] = next
        }
    }

    suspend fun toggle(crs: String): Boolean {
        val normalised = crs.trim().uppercase()
        if (normalised.isBlank()) return false
        var added = false
        context.favouritesDataStore.edit { prefs ->
            val next = prefs[key].orEmpty().toMutableSet()
            if (next.contains(normalised)) {
                next.remove(normalised)
                added = false
            } else {
                next.add(normalised)
                added = true
            }
            prefs[key] = next
        }
        return added
    }
}
