package com.ukrailtracker.localtimetable.data.local.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ukrailtracker.localtimetable.domain.commute.CardKey
import com.ukrailtracker.localtimetable.domain.commute.DestinationOverride
import com.ukrailtracker.localtimetable.domain.commute.TodayOverrideSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.todayOverrideDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "today_override",
)

/**
 * Persists same-day Home overrides keyed by the `04:00`–`04:00` London service day (SCRUM-95, KDD-010).
 * Stale overrides from any previous `serviceDate` are treated as absent and cleared on next write.
 */
class TodayOverrideStore(private val context: Context) {
    private val key = stringPreferencesKey("today_override_json")

    fun activeOverrideFlow(currentServiceDate: String): Flow<TodayOverrideSnapshot?> =
        context.todayOverrideDataStore.data.map { prefs ->
            decode(prefs[key].orEmpty())?.takeIf { it.serviceDate == currentServiceDate }
        }

    suspend fun getActiveOverride(currentServiceDate: String): TodayOverrideSnapshot? =
        activeOverrideFlow(currentServiceDate).first()

    suspend fun promoteTopCard(currentServiceDate: String, card: CardKey) {
        val current = getActiveOverride(currentServiceDate)
            ?: TodayOverrideSnapshot(serviceDate = currentServiceDate)
        val next = current.copy(promotedTopCard = card.normalized())
        persist(next)
    }

    suspend fun setDestinationOverride(
        currentServiceDate: String,
        originCrs: String,
        override: DestinationOverride,
    ) {
        val normOrigin = originCrs.trim().uppercase()
        if (normOrigin.isBlank()) return
        val current = getActiveOverride(currentServiceDate)
            ?: TodayOverrideSnapshot(serviceDate = currentServiceDate)
        val nextMap = current.destinationOverridesByOrigin.toMutableMap().apply {
            put(normOrigin, override)
        }
        persist(current.copy(destinationOverridesByOrigin = nextMap))
    }

    suspend fun resetToday() {
        context.todayOverrideDataStore.edit { prefs -> prefs.remove(key) }
    }

    private suspend fun persist(snapshot: TodayOverrideSnapshot) {
        context.todayOverrideDataStore.edit { prefs -> prefs[key] = encode(snapshot) }
    }

    companion object {
        const val ALL_SENTINEL = "__ALL__"

        fun encode(snapshot: TodayOverrideSnapshot): String = JSONObject().apply {
            put("serviceDate", snapshot.serviceDate)
            snapshot.promotedTopCard?.let { card ->
                put(
                    "promotedTopCard",
                    JSONObject().apply {
                        put("origin", card.originCrs)
                        card.destinationCrs?.let { put("destination", it) }
                    },
                )
            }
            val destObj = JSONObject()
            snapshot.destinationOverridesByOrigin.forEach { (origin, dest) ->
                destObj.put(
                    origin,
                    when (dest) {
                        is DestinationOverride.SpecificCrs -> dest.crs.trim().uppercase()
                        DestinationOverride.AllDepartures -> ALL_SENTINEL
                    },
                )
            }
            put("destinationOverridesByOrigin", destObj)
        }.toString()

        fun decode(raw: String): TodayOverrideSnapshot? {
            if (raw.isBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val serviceDate = obj.optString("serviceDate").trim()
                if (serviceDate.isBlank()) return null
                val promoted = obj.optJSONObject("promotedTopCard")?.let { p ->
                    val origin = p.optString("origin").trim().uppercase()
                    if (origin.isBlank()) {
                        null
                    } else {
                        val dest = p.optString("destination").trim().uppercase().takeIf { it.isNotBlank() }
                        CardKey(origin, dest).normalized()
                    }
                }
                val destMap = mutableMapOf<String, DestinationOverride>()
                obj.optJSONObject("destinationOverridesByOrigin")?.let { d ->
                    d.keys().forEach { origin ->
                        val value = d.optString(origin).trim().uppercase()
                        val normOrigin = origin.trim().uppercase()
                        if (normOrigin.isBlank() || value.isBlank()) return@forEach
                        destMap[normOrigin] = if (value == ALL_SENTINEL) {
                            DestinationOverride.AllDepartures
                        } else {
                            DestinationOverride.SpecificCrs(value)
                        }
                    }
                }
                TodayOverrideSnapshot(
                    serviceDate = serviceDate,
                    promotedTopCard = promoted,
                    destinationOverridesByOrigin = destMap,
                )
            }.getOrNull()
        }
    }
}
