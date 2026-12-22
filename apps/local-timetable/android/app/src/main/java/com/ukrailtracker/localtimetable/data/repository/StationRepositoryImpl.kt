package com.ukrailtracker.localtimetable.data.repository

import android.util.Log
import com.ukrailtracker.localtimetable.data.local.datastore.StationMetaStore
import com.ukrailtracker.localtimetable.data.local.parse.STATIONS_ASSET_VERSION
import com.ukrailtracker.localtimetable.data.local.parse.StationsJsonParser
import com.ukrailtracker.localtimetable.data.local.source.AssetStationsDataSource
import com.ukrailtracker.localtimetable.data.local.store.StationStore
import com.ukrailtracker.localtimetable.data.mapper.toDomain
import com.ukrailtracker.localtimetable.domain.geo.GeoUtils
import com.ukrailtracker.localtimetable.domain.model.Station
import com.ukrailtracker.localtimetable.domain.model.StationWithDistance
import com.ukrailtracker.localtimetable.domain.repository.StationRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class StationRepositoryImpl(
    private val stationsSource: AssetStationsDataSource,
    private val parser: StationsJsonParser,
    private val store: StationStore,
    private val metaStore: StationMetaStore,
) : StationRepository {
    private val importMutex = Mutex()

    override suspend fun ensureImported() {
        importMutex.withLock {
            val importedVersion = metaStore.getImportedVersion()
            val count = store.count()
            if (importedVersion == STATIONS_ASSET_VERSION && count > 0) return@withLock

            Log.i(TAG, "Importing bundled stations (version=$STATIONS_ASSET_VERSION)…")
            val batch = parser.parse(stationsSource.fetchBytes())
            store.replaceAll(batch)
            metaStore.setImportedVersion(batch.sourceVersion)
            Log.i(TAG, "Imported ${batch.stations.size} stations")
        }
    }

    override suspend fun count(): Int = store.count()

    override suspend fun getByCrs(crs: String): Station? =
        store.getByCrs(crs.uppercase())?.toDomain()

    override suspend fun search(query: String): List<Station> {
        if (query.isBlank()) return emptyList()
        return store.search(query.trim()).map { it.toDomain() }
    }

    override suspend fun getAll(): List<Station> {
        ensureImported()
        return store.getAll().map { it.toDomain() }
    }

    override suspend fun getNearby(lat: Double, lng: Double, limit: Int): List<StationWithDistance> {
        ensureImported()
        var delta = GeoUtils.boundingBoxDegrees(50_000.0)
        var candidates = store.inBoundingBox(
            minLat = lat - delta,
            maxLat = lat + delta,
            minLng = lng - delta,
            maxLng = lng + delta,
        )
        if (candidates.size < limit) {
            delta = GeoUtils.boundingBoxDegrees(200_000.0)
            candidates = store.inBoundingBox(
                minLat = lat - delta,
                maxLat = lat + delta,
                minLng = lng - delta,
                maxLng = lng + delta,
            )
        }
        if (candidates.isEmpty()) {
            candidates = store.getAll()
        }
        return candidates
            .map { entity ->
                StationWithDistance(
                    station = entity.toDomain(),
                    distanceMetres = GeoUtils.haversineMetres(
                        lat, lng, entity.latitude, entity.longitude,
                    ),
                )
            }
            .sortedWith(
                compareBy<StationWithDistance> { it.distanceMetres }
                    .thenBy { it.station.crsCode.trim().uppercase() },
            )
            .take(limit)
    }

    companion object {
        private const val TAG = "LocalTimetable"
    }
}
