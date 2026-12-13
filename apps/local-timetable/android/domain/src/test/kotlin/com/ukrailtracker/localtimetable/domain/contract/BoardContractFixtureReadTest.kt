package com.ukrailtracker.localtimetable.domain.contract

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Proves the Android read path to the shared board fixture folder (C4, AC5.9.2): the Gradle build sets
 * the `board.contract.dir` system property and the folder is readable from `:domain` tests. The read is
 * plain text on purpose (no JSON library in `:domain`); full decoding is U4's.
 */
class BoardContractFixtureReadTest {
    private fun boardDir(): File {
        val path = System.getProperty("board.contract.dir")
        if (path.isNullOrBlank()) {
            fail("system property board.contract.dir is not set; the fixture folder cannot be read (this test never skips)")
        }
        return File(path!!)
    }

    @Test
    fun theFixtureFolderPropertyIsSetAndTheFolderExists() {
        val dir = boardDir()
        assertTrue("not a directory: $dir", dir.isDirectory)
        assertTrue("cases/ is missing in $dir", File(dir, "cases").isDirectory)
        assertTrue("golden/ is missing in $dir", File(dir, "golden").isDirectory)
    }

    @Test
    fun reasonsHoldExactlyTheFourReasons() {
        val text = File(boardDir(), "reasons.json").readText()
        val reasons = Regex("\"([^\"]+)\"").findAll(text).map { it.groupValues[1] }.toList()
        assertEquals(listOf("missing", "deleted", "locked", "older-schema"), reasons)
    }

    @Test
    fun everyCaseHasACaseIdEqualToItsFileNameAndAScopeList() {
        val files = File(boardDir(), "cases").listFiles { f -> f.isFile && f.name.endsWith(".json") }
        assertNotNull("cases/ cannot be listed", files)
        assertTrue("cases/ holds no case files", files!!.isNotEmpty())
        val caseId = Regex("\"caseId\"\\s*:\\s*\"([^\"]+)\"")
        val scope = Regex("\"scope\"\\s*:\\s*\\[([^\\]]*)]")
        for (file in files) {
            val text = file.readText()
            val id = caseId.find(text)?.groupValues?.get(1)
            assertEquals("caseId of ${file.name}", file.name.removeSuffix(".json"), id)
            val members = scope.find(text)?.groupValues?.get(1)
            assertTrue("${file.name} has no scope list", members != null && members.contains("\""))
        }
    }
}
