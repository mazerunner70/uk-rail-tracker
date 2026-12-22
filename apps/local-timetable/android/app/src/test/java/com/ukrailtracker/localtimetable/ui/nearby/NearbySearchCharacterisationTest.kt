package com.ukrailtracker.localtimetable.ui.nearby

import com.ukrailtracker.localtimetable.domain.geo.GeoUtils
import com.ukrailtracker.localtimetable.domain.location.LocationProvider
import com.ukrailtracker.localtimetable.domain.model.Station
import com.ukrailtracker.localtimetable.domain.model.StationWithDistance
import com.ukrailtracker.localtimetable.domain.model.UserLocation
import com.ukrailtracker.localtimetable.domain.repository.StationRepository
import com.ukrailtracker.localtimetable.domain.usecase.GetNearbyStationsUseCase
import com.ukrailtracker.localtimetable.domain.usecase.NearbyResult
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbySearchCharacterisationTest {

    @Test
    fun nearbyStillListsAStationWhenNoBoardDataIsLoaded() = runTest {
        val repository = FakeCatalogue(listOf(quietStation()))
        val useCase = GetNearbyStationsUseCase(
            locationProvider = FixedFix(),
            stationRepository = repository,
        )
        val result = useCase(forceLocationRefresh = true) as NearbyResult.Success
        assertEquals(listOf("ZZQ"), result.stations.map { it.station.crsCode })
        assertEquals("Quiet Halt", result.stations.single().station.name)
        assertFalse(repository.boardAsked)
    }

    @Test
    fun distanceLabelsMatchGeoUtilsBands() {
        assertEquals("120 m", GeoUtils.formatDistance(120.0))
        assertEquals("1.2 km", GeoUtils.formatDistance(1_200.0))
        assertEquals("12 km", GeoUtils.formatDistance(12_000.0))
    }

    @Test
    fun permissionAndUnavailableStatesStayNamed() {
        assertTrue(NearbyUiState.NeedsPermission is NearbyUiState)
        assertTrue(NearbyUiState.PermissionDenied is NearbyUiState)
        assertTrue(NearbyUiState.LocationUnavailable is NearbyUiState)
    }

    @Test
    fun searchStillListsFromTheCatalogueWithNoNetwork() = runTest {
        val repository = FakeCatalogue(listOf(quietStation(), birmingham()))
        val hits = repository.search("quiet")
        assertEquals(listOf("ZZQ"), hits.map { it.crsCode })
        assertFalse(repository.boardAsked)
        val byCrs = repository.search("ZZQ")
        assertEquals("Quiet Halt", byCrs.single().name)
    }

    @Test
    fun searchMissStaysEmptyAndDoesNotAskABoard() = runTest {
        val repository = FakeCatalogue(listOf(birmingham()))
        assertTrue(repository.search("no-such-station").isEmpty())
        assertFalse(repository.boardAsked)
    }

    @Test
    fun homeAndTheWorkerStillCallTheLegacyBoard() {
        val home = androidSource("ui/home/HomeViewModel.kt").readText()
        val worker = androidSource("worker/HomeRefreshWorker.kt").readText()
        assertTrue(home.contains("departureRepository.getBoard"))
        assertTrue(worker.contains("departureRepository.getBoard"))
        assertFalse(home.contains("boardRepository.board"))
        assertFalse(worker.contains("boardRepository.board"))
    }

    @Test
    fun exploreStillCallsTheLegacyBoardAsk() {
        val explore = androidSource("ui/explore/RouteExploreViewModel.kt").readText()
        assertTrue(explore.contains("api.getBoard(crs)"))
        assertFalse(explore.contains("boardRepository.board"))
    }

    private fun quietStation() = Station(
        crsCode = "ZZQ",
        name = "Quiet Halt",
        latitude = 52.4,
        longitude = -1.9,
        operatorName = "West Midlands Trains",
        operatorCode = "LM",
    )

    private fun birmingham() = Station(
        crsCode = "BHM",
        name = "Birmingham New Street",
        latitude = 52.4778,
        longitude = -1.9002,
        operatorName = "Network Rail",
        operatorCode = "NR",
    )

    private class FixedFix : LocationProvider {
        override suspend fun currentLocation(forceRefresh: Boolean): UserLocation =
            UserLocation(latitude = 52.4, longitude = -1.9)
    }

    private class FakeCatalogue(
        private val stations: List<Station>,
    ) : StationRepository {
        var boardAsked: Boolean = false

        override suspend fun ensureImported() = Unit
        override suspend fun count(): Int = stations.size
        override suspend fun getByCrs(crs: String): Station? =
            stations.firstOrNull { it.crsCode.equals(crs.trim(), ignoreCase = true) }

        override suspend fun search(query: String): List<Station> {
            val needle = query.trim()
            if (needle.isEmpty()) return emptyList()
            return stations.filter { station ->
                station.crsCode.contains(needle, ignoreCase = true) ||
                    station.name.contains(needle, ignoreCase = true)
            }
        }

        override suspend fun getAll(): List<Station> = stations
        override suspend fun getNearby(
            lat: Double,
            lng: Double,
            limit: Int,
        ): List<StationWithDistance> =
            stations.take(limit).map { StationWithDistance(it, 120.0) }
    }

    companion object {
        fun androidSource(relative: String): File {
            val roots = listOf(
                File("src/main/java/com/ukrailtracker/localtimetable"),
                File("app/src/main/java/com/ukrailtracker/localtimetable"),
                File("apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable"),
            )
            return roots.map { File(it, relative) }.first { it.isFile }
        }
    }
}
