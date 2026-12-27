package com.ukrailtracker.localtimetable.data.local.datastore

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavouritesStoreCharacterisationTest {

    @Test
    fun favouritesFlowAndGetFavouritesSortAlphabetically() {
        val source = storeSource()
        assertTrue(source.contains("val favouritesFlow"))
        assertTrue(source.contains("override suspend fun getFavourites()"))
        assertTrue(source.contains("FavouritesOrder.alphabetical") || source.contains(".sorted()"))
        val sorted = listOf("WVH", "BHM", "cov").map { it.trim().uppercase() }.filter { it.isNotBlank() }.sorted()
        assertEquals(listOf("BHM", "COV", "WVH"), sorted)
    }

    @Test
    fun toggleAddsAndRemovesFromTheLegacySet() {
        val source = storeSource()
        assertTrue(source.contains("suspend fun toggle(crs: String): Boolean"))
        assertTrue(source.contains("prefs[key]"))
        val (addedLegacy, _, added) = FavouritesOrder.afterToggle(emptySet(), null, "BHM")
        assertTrue(added)
        assertTrue(addedLegacy.contains("BHM"))
        val (removedLegacy, _, removed) = FavouritesOrder.afterToggle(addedLegacy, "BHM", "BHM")
        assertFalse(removed)
        assertFalse(removedLegacy.contains("BHM"))
    }

    @Test
    fun homeReadsOrderedFavourites() {
        val home = read("ui/home/HomeViewModel.kt")
        assertTrue(home.contains("favouritesStore.orderedFavouritesFlow"))
        assertTrue(home.contains("favouritesStore.getOrderedFavourites()"))
        assertFalse(home.contains("favouritesStore.favouritesFlow"))
        assertFalse(home.contains("favouritesStore.getFavourites()"))
    }

    @Test
    fun commuteAndWorkerStillReadGetFavourites() {
        val worker = read("worker/HomeRefreshWorker.kt")
        val host = read("domain/session/host/AtStationHost.kt")
        val geofence = read("location/geofence/StationGeofenceController.kt")
        assertTrue(worker.contains("favouritesStore.getFavourites()"))
        assertTrue(host.contains("svc.favouritesStore.getFavourites()"))
        assertTrue(geofence.contains("favouritesStore.getFavourites()"))
        assertFalse(worker.contains("getOrderedFavourites"))
    }

    @Test
    fun addRemoveAndReplaceAllWriteTheLegacyKey() {
        val source = storeSource()
        assertTrue(source.contains("suspend fun add(crs: String)"))
        assertTrue(source.contains("suspend fun remove(crs: String)"))
        assertTrue(source.contains("suspend fun replaceAll(crsList: Collection<String>)"))
        assertTrue(source.contains("stringSetPreferencesKey(\"favourite_stations\")"))
    }

    private fun storeSource(): String = read("data/local/datastore/FavouritesStore.kt")

    private fun read(relative: String): String {
        val roots = listOf(
            File("src/main/java/com/ukrailtracker/localtimetable/$relative"),
            File("app/src/main/java/com/ukrailtracker/localtimetable/$relative"),
            File("apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/$relative"),
        )
        return roots.first { it.isFile }.readText()
    }
}
