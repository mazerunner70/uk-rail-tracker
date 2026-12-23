package com.ukrailtracker.localtimetable.ui.station

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BoardUiSemanticsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val harness = BoardUiTestHarness(composeRule)

    @Test
    fun eachVisibleRowIsOneMergedNodeWithSpokenPhrase() {
        harness.mount()
        listOf("row-0", "row-1", "row-2").forEach { key ->
            val row = BoardUiFixtures.upcomingRows().first { it.key == key }
            composeRule.onAllNodesWithContentDescription(row.spokenPhrase, useUnmergedTree = false)
                .assertCountEquals(1)
            composeRule.onAllNodesWithText(row.placeName, substring = false, useUnmergedTree = false)
                .fetchSemanticsNodes()
                .filter { node ->
                    val description = node.config.getOrNull(SemanticsProperties.ContentDescription)
                        ?.joinToString()
                        .orEmpty()
                    description.contains(row.spokenPhrase)
                }
                .forEach { node ->
                    val description = node.config.getOrNull(SemanticsProperties.ContentDescription)
                        ?.joinToString()
                        .orEmpty()
                    assertTrue(
                        "Merged row must expose the spoken phrase once: $description",
                        description.contains(row.spokenPhrase),
                    )
                }
            composeRule.onAllNodesWithText(row.placeName, substring = false, useUnmergedTree = true)
                .fetchSemanticsNodes()
                .filter { node ->
                    node.boundsInRoot.top >= composeRule.onNodeWithTag(BoardUiTestTags.boardRow(key))
                        .fetchSemanticsNode().boundsInRoot.top - 1f
                }
                .forEach { child ->
                    val childDescription = child.config.getOrNull(SemanticsProperties.ContentDescription)
                    assertTrue(
                        "Child destination must not be its own merged focus stop",
                        childDescription == null || childDescription.isEmpty(),
                    )
                }
        }
        composeRule.onNodeWithTag(BoardUiTestTags.boardRow("row-0")).assertIsDisplayed()
    }

    @Test
    fun pinStarReadsPinAndUnpinNames() {
        val holder = harness.mount(BoardUiFixtures.content(pin = BoardUiFixtures.pin(pinned = false)))
        composeRule.onNodeWithContentDescription("Pin ${BoardUiFixtures.STATION_NAME}").assertIsDisplayed()
        holder.update(BoardUiFixtures.content(pin = BoardUiFixtures.pin(pinned = true)))
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Unpin ${BoardUiFixtures.STATION_NAME}").assertIsDisplayed()
    }

    @Test
    fun nextSixtyChipName() {
        harness.mount()
        composeRule.onNodeWithContentDescription("Next 60 minutes").assertIsDisplayed()
    }

    @Test
    fun towardFavouritesUnavailableChipName() {
        harness.mount()
        composeRule.onNodeWithContentDescription("Toward favourites, unavailable: pin a station first")
            .assertIsDisplayed()
    }

    @Test
    fun earlierStripCollapsedName() {
        harness.mount()
        composeRule.onNodeWithContentDescription("Earlier, collapsed").assertIsDisplayed()
        composeRule.onNodeWithTag(BoardUiTestTags.EARLIER_STRIP).assertIsDisplayed()
        assertEquals(
            "Earlier, collapsed",
            composeRule.onNodeWithTag(BoardUiTestTags.EARLIER_STRIP)
                .fetchSemanticsNode()
                .config
                .getOrNull(SemanticsProperties.ContentDescription)
                ?.joinToString(),
        )
    }

    @Test
    fun departuresModeSelectedName() {
        harness.mount()
        composeRule.onNodeWithContentDescription("Departures, selected").assertIsDisplayed()
    }

    @Test
    fun expandableRowCollapsedAndExpandedPhrases() {
        val rows = BoardUiFixtures.upcomingRows().map { row ->
            if (row.key == "row-4") row.copy(showChevron = true, expanded = false) else row
        }
        val holder = harness.mount(BoardUiFixtures.content(rows = rows))
        composeRule.onNodeWithContentDescription(rows[4].spokenPhrase + ", collapsed").assertIsDisplayed()

        holder.update(
            BoardUiFixtures.content(
                rows = rows.map { row ->
                    if (row.key == "row-4") row.copy(expanded = true) else row
                },
            ),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(rows[4].spokenPhrase + ", expanded").assertIsDisplayed()
    }

    @Test
    fun allChipSelectedName() {
        harness.mount()
        composeRule.onNodeWithContentDescription("All, selected").assertIsDisplayed()
        composeRule.onNodeWithTag(BoardUiTestTags.chip(ChipKind.All)).assertIsDisplayed()
    }
}
