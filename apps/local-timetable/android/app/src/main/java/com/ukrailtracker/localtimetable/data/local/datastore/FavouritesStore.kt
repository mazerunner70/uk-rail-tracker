package com.ukrailtracker.localtimetable.data.local.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ukrailtracker.localtimetable.domain.commute.CommuteFavouritesAccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.favouritesDataStore: DataStore<Preferences> by preferencesDataStore(name = "favourites")

class FavouritesStore(private val context: Context) : CommuteFavouritesAccess, BoardFavouritesAccess {
    private val key = stringSetPreferencesKey("favourite_stations")
    private val orderedKey = stringPreferencesKey("favourite_stations_ordered")

    val favouritesFlow: Flow<List<String>> = context.favouritesDataStore.data.map { prefs ->
        FavouritesOrder.alphabetical(prefs[key].orEmpty())
    }

    override val orderedFavouritesFlow: Flow<List<String>> = context.favouritesDataStore.data.map { prefs ->
        FavouritesOrder.newestFirst(prefs[key].orEmpty(), prefs[orderedKey])
    }

    override suspend fun getFavourites(): List<String> = favouritesFlow.first()

    override suspend fun getOrderedFavourites(): List<String> = orderedFavouritesFlow.first()

    suspend fun add(crs: String) {
        val normalised = FavouritesOrder.normalise(crs)
        if (normalised.isBlank()) return
        context.favouritesDataStore.edit { prefs ->
            val (legacy, ordered) = FavouritesOrder.afterAdd(
                prefs[key].orEmpty(),
                prefs[orderedKey],
                normalised,
            )
            prefs[key] = legacy
            prefs[orderedKey] = FavouritesOrder.encode(ordered)
        }
    }

    /** Replace the favourite set (used by debug simulator seeding). */
    suspend fun replaceAll(crsList: Collection<String>) {
        val (legacy, ordered) = FavouritesOrder.afterReplaceAll(crsList)
        context.favouritesDataStore.edit { prefs ->
            prefs[key] = legacy
            prefs[orderedKey] = FavouritesOrder.encode(ordered)
        }
    }

    suspend fun move(fromIndex: Int, toIndex: Int) {
        context.favouritesDataStore.edit { prefs ->
            val reordered = FavouritesOrder.afterMove(
                prefs[key].orEmpty(),
                prefs[orderedKey],
                fromIndex,
                toIndex,
            )
            prefs[orderedKey] = FavouritesOrder.encode(reordered)
        }
    }

    suspend fun remove(crs: String) {
        val normalised = FavouritesOrder.normalise(crs)
        context.favouritesDataStore.edit { prefs ->
            val (legacy, ordered) = FavouritesOrder.afterRemove(
                prefs[key].orEmpty(),
                prefs[orderedKey],
                normalised,
            )
            prefs[key] = legacy
            prefs[orderedKey] = FavouritesOrder.encode(ordered)
        }
    }

    override suspend fun toggle(crs: String): Boolean {
        val normalised = FavouritesOrder.normalise(crs)
        if (normalised.isBlank()) return false
        var added = false
        context.favouritesDataStore.edit { prefs ->
            val (legacy, ordered, pinned) = FavouritesOrder.afterToggle(
                prefs[key].orEmpty(),
                prefs[orderedKey],
                normalised,
            )
            prefs[key] = legacy
            prefs[orderedKey] = FavouritesOrder.encode(ordered)
            added = pinned
        }
        return added
    }
}
