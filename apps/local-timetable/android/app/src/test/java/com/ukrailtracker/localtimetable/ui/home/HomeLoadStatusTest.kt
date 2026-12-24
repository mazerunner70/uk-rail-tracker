package com.ukrailtracker.localtimetable.ui.home

import com.ukrailtracker.localtimetable.domain.model.LoadProgress
import com.ukrailtracker.localtimetable.domain.model.LoadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HomeLoadStatusTest {

    @Test
    fun showsTheTimetableDateAndProgressSentence() {
        val line = HomeViewModel.formatLoadStatus(
            LoadProgress(
                state = LoadState.Running,
                howFar = "40",
                sentence = "Reading the MCA.",
                timetableDate = "20261222",
            ),
        )
        assertTrue(line.contains("Reading the MCA."))
        assertTrue(line.contains("40%"))
        assertTrue(line.contains("22/12/2026"))
    }

    @Test
    fun homeScreenShowsLoadStatus() {
        val screen = File("src/main/java/com/ukrailtracker/localtimetable/ui/home/HomeScreen.kt")
            .takeIf { it.isFile }
            ?: File("app/src/main/java/com/ukrailtracker/localtimetable/ui/home/HomeScreen.kt")
        val text = screen.readText()
        assertTrue(text.contains("loadStatus"))
        assertEquals(false, text.contains("startLoad"))
    }
}
