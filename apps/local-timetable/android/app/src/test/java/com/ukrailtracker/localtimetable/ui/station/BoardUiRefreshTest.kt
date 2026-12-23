package com.ukrailtracker.localtimetable.ui.station

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import com.ukrailtracker.localtimetable.domain.session.Freshness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h720dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BoardUiRefreshTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val harness = BoardUiTestHarness(composeRule)

    @Test
    fun scrollPositionKeptWhenRowTextUpdatesWithSameKeys() {
        val rows = BoardUiFixtures.upcomingRows(24)
        val holder = harness.mount(BoardUiFixtures.content(rows = rows))
        val targetKey = "row-10"
        scrollUntilFirstVisible(targetKey)
        val firstBefore = firstVisibleBoardRowTag()
        assertEquals(BoardUiTestTags.boardRow(targetKey), firstBefore)

        val updated = rows.map { row ->
            if (row.key == targetKey) row.copy(placeName = "Updated Wolverhampton") else row
        }
        holder.update(BoardUiFixtures.content(rows = updated))
        composeRule.waitForIdle()

        assertEquals(firstBefore, firstVisibleBoardRowTag())
        composeRule.onNodeWithTag(BoardUiTestTags.boardRow(targetKey)).assertIsDisplayed()
        composeRule.onNodeWithText("Updated Wolverhampton", substring = true, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun focusedSemanticsNodeUnchangedAcrossRefresh() {
        val rows = BoardUiFixtures.upcomingRows()
        val holder = harness.mount(BoardUiFixtures.content(rows = rows))
        composeRule.onNodeWithTag(BoardUiTestTags.PIN_STAR)
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        val tagBefore = focusedTestTag()
        require(!tagBefore.isNullOrBlank()) { "A board control should hold focus after the pin requests it" }

        val refreshed = rows.map { row ->
            if (row.key == "row-4") row.copy(statusWord = "Delayed") else row
        }
        holder.update(BoardUiFixtures.content(rows = refreshed))
        composeRule.waitForIdle()

        assertEquals(tagBefore, focusedTestTag())
    }

    @Test
    fun staleAnnouncementArmsPoliteLiveRegionOnce() {
        harness.mount(BoardUiFixtures.content(freshness = BoardUiFixtures.stalePill(announce = Freshness.Stale)))
        composeRule.onNodeWithTag(BoardUiTestTags.FRESHNESS_PILL)
            .assert(hasLiveRegion(LiveRegionMode.Polite))
    }

    @Test
    fun liveAnnouncementArmsPoliteLiveRegionOnce() {
        harness.mount(BoardUiFixtures.content(freshness = BoardUiFixtures.livePill(announce = Freshness.Live)))
        composeRule.onNodeWithTag(BoardUiTestTags.FRESHNESS_PILL)
            .assert(hasLiveRegion(LiveRegionMode.Polite))
    }

    @Test
    fun silentPollDoesNotArmLiveRegion() {
        harness.mount(BoardUiFixtures.content(freshness = BoardUiFixtures.livePill(announce = null)))
        val liveRegion = composeRule.onNodeWithTag(BoardUiTestTags.FRESHNESS_PILL)
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.LiveRegion)
        assertNull(liveRegion)
    }

    @Test
    fun staleThenSilentRemovesLiveRegionOnFollowingPoll() {
        val holder = harness.mount(
            BoardUiFixtures.content(freshness = BoardUiFixtures.stalePill(announce = Freshness.Stale)),
        )
        composeRule.onNodeWithTag(BoardUiTestTags.FRESHNESS_PILL)
            .assert(hasLiveRegion(LiveRegionMode.Polite))

        holder.update(BoardUiFixtures.content(freshness = BoardUiFixtures.stalePill(announce = null)))
        composeRule.waitForIdle()
        val liveRegion = composeRule.onNodeWithTag(BoardUiTestTags.FRESHNESS_PILL)
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.LiveRegion)
        assertNull(liveRegion)
    }

    @Test
    fun liveThenSilentRemovesLiveRegionOnFollowingPoll() {
        val holder = harness.mount(
            BoardUiFixtures.content(freshness = BoardUiFixtures.livePill(announce = Freshness.Live)),
        )
        composeRule.onNodeWithTag(BoardUiTestTags.FRESHNESS_PILL)
            .assert(hasLiveRegion(LiveRegionMode.Polite))

        holder.update(BoardUiFixtures.content(freshness = BoardUiFixtures.livePill(announce = null)))
        composeRule.waitForIdle()
        assertNull(
            composeRule.onNodeWithTag(BoardUiTestTags.FRESHNESS_PILL)
                .fetchSemanticsNode()
                .config
                .getOrNull(SemanticsProperties.LiveRegion),
        )
    }

    @Test
    fun refreshKeepsFirstVisibleRowAfterDeepScroll() {
        val rows = BoardUiFixtures.upcomingRows(24)
        val holder = harness.mount(BoardUiFixtures.content(rows = rows))
        scrollUntilFirstVisible("row-12")
        val firstBefore = firstVisibleBoardRowTag()
        holder.update(
            BoardUiFixtures.content(
                rows = rows.map { it.copy(operatorName = "Refreshed operator") },
                freshness = BoardUiFixtures.livePill(announce = null),
            ),
        )
        composeRule.waitForIdle()
        assertEquals(firstBefore, firstVisibleBoardRowTag())
    }

    private fun scrollUntilFirstVisible(key: String) {
        val index = key.removePrefix("row-").toInt()
        val tag = BoardUiTestTags.boardRow(key)
        composeRule.onNodeWithTag(BoardUiTestTags.BOARD_LIST).performScrollToIndex(index)
        composeRule.waitForIdle()
        if (composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()) {
            error("Row $key was not composed after scrolling to index $index")
        }
        val visible = firstVisibleBoardRowTag()
        assertEquals(
            "first visible after scroll; composed=${composedBoardRowTags()}",
            tag,
            visible,
        )
    }

    private fun composedBoardRowTags(): String =
        composeRule.onAllNodes(
            SemanticsMatcher("board row tag") { node ->
                val tag = node.config.getOrNull(SemanticsProperties.TestTag)
                tag != null && tag.startsWith(BoardUiTestTags.BOARD_ROW_PREFIX)
            },
            useUnmergedTree = true,
        ).fetchSemanticsNodes().joinToString { node ->
            val tag = node.config[SemanticsProperties.TestTag]
            "$tag@${node.boundsInRoot.top}"
        }

    private fun firstVisibleBoardRowTag(): String {
        val listBounds = composeRule.onNodeWithTag(BoardUiTestTags.BOARD_LIST)
            .fetchSemanticsNode()
            .boundsInRoot
        val nodes = composeRule.onAllNodes(
            SemanticsMatcher("board row tag") { node ->
                val tag = node.config.getOrNull(SemanticsProperties.TestTag)
                tag != null && tag.startsWith(BoardUiTestTags.BOARD_ROW_PREFIX)
            },
            useUnmergedTree = true,
        ).fetchSemanticsNodes()
        return nodes
            .filter { node ->
                node.layoutInfo.isPlaced &&
                    node.boundsInRoot.height > 40f &&
                    node.boundsInRoot.top >= listBounds.top - 2f &&
                    node.boundsInRoot.top < listBounds.bottom - 1f
            }
            .minBy { it.boundsInRoot.top }
            .config[SemanticsProperties.TestTag]
    }

    private fun focusedTestTag(): String? =
        composeRule.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.Focused, true),
            useUnmergedTree = true,
        ).fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.TestTag)
}

private fun hasLiveRegion(mode: LiveRegionMode): SemanticsMatcher =
    SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, mode)
