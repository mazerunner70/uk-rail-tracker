package com.ukrailtracker.localtimetable.ui.station

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h2400dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BoardUiLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val harness = BoardUiTestHarness(composeRule)

    @Test
    fun fakeStateShowsUpcomingRows() {
        harness.mount()
        composeRule.onNodeWithTag(BoardUiTestTags.boardRow("row-0")).assertIsDisplayed()
        composeRule.onNodeWithTag(BoardUiTestTags.boardRow("row-5")).assertIsDisplayed()
        composeRule.onNodeWithTag(BoardUiTestTags.boardRow("row-7")).assertIsDisplayed()
    }

    @Test
    fun fakeStateShowsFilterChips() {
        harness.mount()
        composeRule.onNodeWithTag(BoardUiTestTags.chip(ChipKind.All)).assertIsDisplayed()
        composeRule.onNodeWithTag(BoardUiTestTags.chip(ChipKind.Next60)).assertIsDisplayed()
        composeRule.onNodeWithTag(BoardUiTestTags.chip(ChipKind.TowardStar)).assertIsDisplayed()
    }

    @Test
    fun fakeStateShowsCollapsedEarlierStrip() {
        harness.mount()
        composeRule.onNodeWithTag(BoardUiTestTags.EARLIER_STRIP).assertIsDisplayed()
        composeRule.onNodeWithText("Show", substring = false).assertIsDisplayed()
    }

    @Test
    fun longDestinationAndStatusVisibleAtDefaultFontScale() {
        harness.mount(fontScale = 1f)
        assertLineTextsDisplayed()
    }

    @Test
    fun lineOneAndLineTwoDoNotOverlapAtFontScale1() {
        harness.mount(fontScale = 1f)
        assertLineBoundsDoNotOverlap()
    }

    @Test
    fun longDestinationAndStatusVisibleAtLargeFontScale() {
        harness.mount(fontScale = 1.5f)
        assertLineTextsDisplayed()
    }

    @Test
    fun lineOneAndLineTwoDoNotOverlapAtFontScale15() {
        harness.mount(fontScale = 1.5f)
        assertLineBoundsDoNotOverlap()
    }

    @Test
    fun namedControlsMeet48DpMinimum() {
        harness.mount(BoardUiFixtures.content(showMore = true))
        val min = 48.dp
        listOf(
            BoardUiTestTags.PIN_STAR,
            BoardUiTestTags.REFRESH,
            BoardUiTestTags.OVERFLOW,
            BoardUiTestTags.MODE_DEPARTURES,
            BoardUiTestTags.MODE_ARRIVALS,
            BoardUiTestTags.chip(ChipKind.All),
            BoardUiTestTags.chip(ChipKind.Next60),
            BoardUiTestTags.chip(ChipKind.TowardStar),
            BoardUiTestTags.EARLIER_STRIP,
            BoardUiTestTags.boardRow("row-4"),
            BoardUiTestTags.SHOW_MORE,
        ).forEach { tag ->
            composeRule.onNodeWithTag(tag).assertWidthIsAtLeast(min)
            composeRule.onNodeWithTag(tag).assertHeightIsAtLeast(min)
        }
    }

    private fun assertLineTextsDisplayed() {
        composeRule.onNodeWithTag(BoardUiTestTags.boardRow("row-1")).assertIsDisplayed()
        delayedRowText("Delayed").assertIsDisplayed()
        delayedRowText("Very Long Destination").assertIsDisplayed()
        delayedRowText("West Midlands Railway").assertIsDisplayed()
        delayedRowText(BoardUiFixtures.upcomingRows()[1].scheduledLabel).assertIsDisplayed()
        delayedRowText("1").assertIsDisplayed()
    }

    private fun assertLineBoundsDoNotOverlap() {
        val destination = delayedRowText("Very Long Destination").fetchSemanticsNode().boundsInRoot
        val time = delayedRowText(BoardUiFixtures.upcomingRows()[1].scheduledLabel)
            .fetchSemanticsNode()
            .boundsInRoot
        val platform = delayedRowText("1").fetchSemanticsNode().boundsInRoot
        val operator = delayedRowText("West Midlands Railway").fetchSemanticsNode().boundsInRoot
        val status = delayedRowText("Delayed").fetchSemanticsNode().boundsInRoot
        val lineOneBottom = maxOf(destination.bottom, time.bottom, platform.bottom)
        val lineTwoTop = minOf(operator.top, status.top)
        require(lineTwoTop >= lineOneBottom - 2f) {
            "Line two should sit below line one (lineTwoTop=$lineTwoTop, lineOneBottom=$lineOneBottom)"
        }
        require(!destination.overlapsOther(operator) && !time.overlapsOther(status)) {
            "Line one and line two overlap: dest=$destination operator=$operator time=$time status=$status"
        }
    }

    private fun delayedRowText(text: String): SemanticsNodeInteraction {
        val rowBounds = composeRule.onNodeWithTag(BoardUiTestTags.boardRow("row-1"))
            .fetchSemanticsNode()
            .boundsInRoot
        val matches = composeRule.onAllNodes(hasText(text, substring = true), useUnmergedTree = true)
        val nodes = matches.fetchSemanticsNodes()
        val index = nodes.indexOfFirst { node -> node.boundsInRoot.inside(rowBounds) }
        require(index >= 0) { "No unmerged text '$text' inside delayed row" }
        return matches[index]
    }

    private fun Rect.inside(parent: Rect): Boolean =
        top >= parent.top - 1f &&
            bottom <= parent.bottom + 1f &&
            left >= parent.left - 1f &&
            right <= parent.right + 1f

    private fun Rect.overlapsOther(other: Rect): Boolean =
        top < other.bottom && bottom > other.top && left < other.right && right > other.left
}
