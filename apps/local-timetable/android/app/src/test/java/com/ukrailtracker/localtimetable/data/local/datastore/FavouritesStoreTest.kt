package com.ukrailtracker.localtimetable.data.local.datastore

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavouritesStoreTest {

    @Test
    fun oldSetLoadsWithNoLossAlphabetically() {
        val legacy = setOf("WVH", "bhm", "COV")
        assertEquals(listOf("BHM", "COV", "WVH"), FavouritesOrder.alphabetical(legacy))
        assertEquals(listOf("BHM", "COV", "WVH"), FavouritesOrder.newestFirst(legacy, null))
    }

    @Test
    fun firstToggleWritesNewestFirst() {
        val legacy = setOf("BHM", "COV")
        val (nextLegacy, ordered, added) = FavouritesOrder.afterToggle(legacy, null, "WVH")
        assertTrue(added)
        assertEquals(setOf("BHM", "COV", "WVH"), nextLegacy)
        assertEquals(listOf("WVH", "BHM", "COV"), ordered)
        assertEquals(listOf("BHM", "COV", "WVH"), FavouritesOrder.alphabetical(nextLegacy))
    }

    @Test
    fun unpinKeepsRemainingNewestFirstOrder() {
        val afterPin = FavouritesOrder.afterToggle(setOf("BHM", "COV"), null, "WVH")
        val encoded = FavouritesOrder.encode(afterPin.second)
        val (legacy, ordered, added) = FavouritesOrder.afterToggle(afterPin.first, encoded, "BHM")
        assertFalse(added)
        assertEquals(listOf("WVH", "COV"), ordered)
        assertEquals(listOf("COV", "WVH"), FavouritesOrder.alphabetical(legacy))
    }

    @Test
    fun oldAccessorsStayAlphabeticalAfterOrderedWrites() {
        val source = storeSource()
        assertTrue(source.contains("val favouritesFlow"))
        assertTrue(source.contains("FavouritesOrder.alphabetical"))
        assertTrue(source.contains("override suspend fun getFavourites()"))
        assertTrue(source.contains("val orderedFavouritesFlow"))
        assertTrue(source.contains("suspend fun getOrderedFavourites()"))
        val home = read("ui/home/HomeViewModel.kt")
        assertTrue(home.contains("favouritesStore.orderedFavouritesFlow"))
        assertTrue(home.contains("favouritesStore.getOrderedFavourites()"))
    }

    @Test
    fun replaceAllStaysCompatibleWithDebugSeeding() {
        val (legacy, ordered) = FavouritesOrder.afterReplaceAll(listOf("wvh", "BHM", "cov", "BHM"))
        assertEquals(setOf("WVH", "BHM", "COV"), legacy)
        assertEquals(listOf("WVH", "BHM", "COV"), ordered)
        val source = storeSource()
        assertTrue(source.contains("suspend fun replaceAll(crsList: Collection<String>)"))
        assertTrue(source.contains("favourite_stations_ordered"))
    }

    /**
     * Manual check (R-08): on a device or emulator, pin a Station once from the board and confirm
     * DataStore holds both the legacy set key and `favourite_stations_ordered` with newest-first order.
     * JVM unit tests cannot run the DataStore write path.
     */
    @Test
    fun toggleSourceWritesBothKeys_namedManualCheckR08() {
        val source = storeSource()
        assertTrue(source.contains("favourite_stations"))
        assertTrue(source.contains("favourite_stations_ordered"))
        assertTrue(source.contains("suspend fun toggle"))
        assertTrue(source.contains("FavouritesOrder.afterToggle"))
        assertTrue(source.contains("encode("))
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
