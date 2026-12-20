package com.ukrailtracker.localtimetable.data.cache

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.board.BoardProjector
import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardStopTimes
import com.ukrailtracker.localtimetable.domain.model.BoardTrain
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import java.io.File
import java.time.ZonedDateTime
import java.util.UUID
import kotlin.system.measureNanoTime
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BoardCacheTest {

    private val now = ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, LondonServiceDayClock.LONDON)
    private lateinit var directory: File
    private lateinit var cache: BoardCache

    @Before
    fun setUp() {
        directory = File("build/board-cache-test/${UUID.randomUUID()}")
        directory.mkdirs()
        cache = BoardCache(directory)
    }

    @After
    fun tearDown() {
        directory.setWritable(true)
        directory.listFiles()?.forEach { it.delete() }
        directory.delete()
    }

    @Test
    fun roundTripReadsTheSavedAnswer() {
        assertTrue(cache.write("bhm", "261214", upcomingAnswer(), now))
        val entry = cache.read("BHM", "261214")
        assertNotNull(entry)
        assertEquals(1, entry!!.formatVersion)
        assertEquals("BHM", entry.crs)
        assertEquals("261214", entry.serviceDate)
        assertEquals(1, entry.answer.trains.size)
        assertEquals("g1", entry.answer.trains.single().serviceGuid)
    }

    @Test
    fun emptySuccessOverwritesThePreviousCopy() {
        cache.write("BHM", "261214", upcomingAnswer(), now)
        cache.write("BHM", "261214", emptyAnswer(), now.plusSeconds(5))
        val entry = cache.read("BHM", "261214")
        assertNotNull(entry)
        assertTrue(entry!!.answer.trains.isEmpty())
    }

    @Test
    fun failedWriteLeavesThePreviousFile() {
        cache.write("BHM", "261214", upcomingAnswer(), now)
        directory.setWritable(false)
        val wrote = cache.write("BHM", "261214", emptyAnswer(), now.plusSeconds(1))
        directory.setWritable(true)
        assertFalse(wrote)
        val entry = cache.read("BHM", "261214")
        assertNotNull(entry)
        assertEquals(1, entry!!.answer.trains.size)
    }

    @Test
    fun corruptTruncatedOldFormatAndOtherDayAreMissesAndDeleted() {
        writeRaw("BHM.json", "{not-json")
        assertNull(cache.read("BHM", "261214"))
        assertFalse(File(directory, "BHM.json").exists())

        writeRaw("BHM.json", """{"formatVersion":1,"crs":"BHM"}""")
        assertNull(cache.read("BHM", "261214"))
        assertFalse(File(directory, "BHM.json").exists())

        cache.write("BHM", "261214", upcomingAnswer(), now)
        val current = File(directory, "BHM.json").readText()
            .replace("\"formatVersion\":1", "\"formatVersion\":2")
        writeRaw("BHM.json", current)
        assertNull(cache.read("BHM", "261214"))
        assertFalse(File(directory, "BHM.json").exists())

        cache.write("BHM", "261214", upcomingAnswer(), now)
        assertNull(cache.read("BHM", "261213"))
        assertFalse(File(directory, "BHM.json").exists())
    }

    @Test
    fun directoryIsNotTheRoomDatabaseDirectory() {
        val roomDir = File("build/board-cache-test/databases")
        assertFalse(cache.storageDirectory().absolutePath.contains("local_timetable.db"))
        assertFalse(cache.storageDirectory().absolutePath.endsWith("/databases"))
        assertTrue(cache.storageDirectory().absolutePath != roomDir.absolutePath)
    }

    @Test
    fun storedJsonKeysAreTheC12SetOnly() {
        cache.write("BHM", "261214", upcomingAnswer(), now)
        val keys = JSONObject(File(directory, "BHM.json").readText()).keys().asSequence().toSet()
        assertEquals(BoardCacheJson.topLevelKeys, keys)
        val text = File(directory, "BHM.json").readText()
        assertFalse(text.contains("\"lat\""))
        assertFalse(text.contains("\"lon\""))
        assertFalse(text.contains("latitude", ignoreCase = true))
        assertFalse(text.contains("longitude", ignoreCase = true))
    }

    @Test
    fun eleventhStationEvictsTheLeastRecentlyOpened() {
        repeat(10) { index ->
            val crs = crsAt(index)
            cache.write(crs, "261214", answerFor(crs), now.plusMinutes(index.toLong()))
        }
        cache.write("ZZZ", "261214", answerFor("ZZZ"), now.plusMinutes(20))
        assertEquals(10, cache.completedCopyCount())
        assertNull(cache.read(crsAt(0), "261214"))
        assertNotNull(cache.read("ZZZ", "261214"))
        assertNotNull(cache.read(crsAt(1), "261214"))
    }

    @Test
    fun rewriteOfTheSameStationKeepsTheCount() {
        cache.write("BHM", "261214", upcomingAnswer(), now)
        cache.write("BHM", "261214", emptyAnswer(), now.plusSeconds(2))
        assertEquals(1, cache.completedCopyCount())
    }

    @Test
    fun leftoverTempIsDeletedAndIgnoredByLru() {
        cache.write("BHM", "261214", upcomingAnswer(), now)
        File(directory, "SOL.json.tmp").writeText("partial")
        File(directory, "MAN.json.tmp").writeText("partial")
        cache.read("BHM", "261214")
        assertFalse(File(directory, "SOL.json.tmp").exists())
        assertFalse(File(directory, "MAN.json.tmp").exists())
        assertEquals(1, cache.completedCopyCount())
        cache.write("COV", "261214", answerFor("COV"), now)
        assertEquals(2, cache.completedCopyCount())
    }

    @Test
    fun touchUpdatesLastOpenedWithoutChangingTheAnswer() {
        cache.write("BHM", "261214", upcomingAnswer(), now)
        cache.touch("BHM", now.plusHours(1))
        val entry = cache.read("BHM", "261214")
        assertEquals(now.plusHours(1), entry!!.lastOpenedAt)
        assertEquals(now, entry.fetchedAt)
        assertEquals(1, entry.answer.trains.size)
    }

    @Test
    fun crsMismatchIsAMissAndDeleted() {
        cache.write("BHM", "261214", upcomingAnswer(), now)
        val mismatched = File(directory, "BHM.json").readText().replace("\"crs\":\"BHM\"", "\"crs\":\"SOL\"")
        writeRaw("BHM.json", mismatched)
        assertNull(cache.read("BHM", "261214"))
        assertFalse(File(directory, "BHM.json").exists())
    }

    @Test
    fun timedReadPlusProjectMedianStaysUnderFiftyMs() {
        val answer = manyTrains(200)
        cache.write("BHM", "261214", answer, now)
        val clock = LondonServiceDayClock { now }
        val samples = LongArray(30)
        repeat(30) { index ->
            samples[index] = measureNanoTime {
                val entry = cache.read("BHM", "261214")
                assertNotNull(entry)
                BoardProjector.project(
                    entry!!.answer,
                    BoardMode.Departures,
                    clock.nowKey(entry.cutover),
                )
            } / 1_000_000L
        }
        val median = samples.sortedArray()[(samples.size - 1) / 2]
        println("NFR1.6 cache read-plus-project median ms=$median")
        assertTrue("median $median ms", median < 50)
    }

    private fun writeRaw(name: String, text: String) {
        File(directory, name).writeText(text)
    }

    private fun crsAt(index: Int): String {
        val letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        return "A${letters[index / 26]}${letters[index % 26]}"
    }

    private fun upcomingAnswer() = answerFor("BHM")

    private fun emptyAnswer() = BoardAnswer(
        calendarDate = "261214",
        crs = "BHM",
        trains = emptyList(),
        serviceDate = "261214",
    )

    private fun answerFor(crs: String) = BoardAnswer(
        calendarDate = "261214",
        crs = crs,
        trains = listOf(
            BoardTrain(
                serviceGuid = "g1",
                originCrs = crs,
                destCrs = "WVH",
                statusLabel = StatusLabel.OnTime,
                problem = false,
                board = BoardStopTimes(publicDep = "1000", forecastDep = "1000", platform = "4"),
            ),
        ),
        serviceDate = "261214",
        cutover = "0400",
    )

    private fun manyTrains(count: Int) = BoardAnswer(
        calendarDate = "261214",
        crs = "BHM",
        trains = (0 until count).map { index ->
            val minute = (index % 50).toString().padStart(2, '0')
            BoardTrain(
                serviceGuid = "g$index",
                originCrs = "BHM",
                destCrs = "WVH",
                statusLabel = StatusLabel.OnTime,
                problem = false,
                board = BoardStopTimes(
                    publicDep = "10$minute",
                    forecastDep = "10$minute",
                    platform = "4",
                ),
                callIndex = index,
            )
        },
        serviceDate = "261214",
        cutover = "0400",
    )
}
