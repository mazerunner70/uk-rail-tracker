package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.ui.navigation.Routes
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StationBoardRouteTest {

    @Test
    fun oneBuilderProducesStationBhm() {
        assertEquals("station/BHM", Routes.stationDetail("BHM"))
        assertEquals("station/BHM", Routes.stationDetail("bhm"))
        assertEquals("station/BHM", Routes.stationDetail(" bhm "))
    }

    @Test
    fun nearbySearchAndHomeKeepCallingTheBuilder() {
        val nav = read("ui/navigation/AppNavHost.kt")
        val builderCalls = Regex("Routes\\.stationDetail\\(").findAll(nav).count()
        assertTrue(builderCalls >= 3)
        assertTrue(nav.contains("onStationClick = { crs ->"))
        assertFalse(nav.contains("station/\${crs}"))
    }

    @Test
    fun stationRoutePatternStaysStationCrs() {
        assertEquals("station/{crs}", Routes.StationDetail)
    }

    @Test
    fun searchStationsNavigatesToSearch() {
        val nav = read("ui/navigation/AppNavHost.kt")
        assertTrue(nav.contains("onSearchStations = { navController.navigate(Routes.Search) }"))
    }

    @Test
    fun drawnControlsKeepTheU5AccessibleNames() {
        assertEquals("More options", StationBoardChrome.MORE_OPTIONS)
        assertEquals("Refresh board", StationBoardChrome.REFRESH_BOARD)
        assertEquals("Try again", StationBoardChrome.TRY_AGAIN)
        assertEquals("Search stations", StationBoardChrome.SEARCH_STATIONS)
    }

    private fun read(relative: String): String {
        val roots = listOf(
            File("src/main/java/com/ukrailtracker/localtimetable/$relative"),
            File("app/src/main/java/com/ukrailtracker/localtimetable/$relative"),
            File("apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/$relative"),
        )
        return roots.first { it.isFile }.readText()
    }
}
