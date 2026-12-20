package com.ukrailtracker.localtimetable.domain.session

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardFailure
import com.ukrailtracker.localtimetable.domain.model.BoardRequest
import com.ukrailtracker.localtimetable.domain.model.BoardResult
import com.ukrailtracker.localtimetable.domain.model.BoardStopTimes
import com.ukrailtracker.localtimetable.domain.model.BoardTrain
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardSessionTest {

    private val now = ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, LondonServiceDayClock.LONDON)

    @Test
    fun staleRequestIdIsIgnored() {
        val opened = open()
        val stale = BoardSession.reduce(
            opened.state,
            BoardEvent.BoardLoaded(99, now, BoardResult.Success(upcomingAnswer())),
        )
        assertEquals(opened.state, stale.state)
        assertTrue(stale.effects.isEmpty())
    }

    @Test
    fun upcomingRowsChooseRowsPane() {
        val opened = open()
        val loaded = BoardSession.reduce(
            opened.state,
            BoardEvent.BoardLoaded(1, now, BoardResult.Success(upcomingAnswer())),
        )
        assertEquals(BoardPane.Rows, loaded.state.pane)
        assertEquals(1, loaded.state.projection?.upcomingRows?.size)
        assertTrue(loaded.effects.single() is BoardEffect.WriteCache)
        assertTrue(loaded.state.hasGoodBoard)
    }

    @Test
    fun emptyFirstAnswerStaysLoadingUntilOtherMode() {
        val opened = open()
        val loaded = BoardSession.reduce(
            opened.state,
            BoardEvent.BoardLoaded(1, now, BoardResult.Success(emptyAnswer())),
        )
        assertEquals(BoardPane.Loading, loaded.state.pane)
        assertEquals(SessionLoad.Loading, loaded.state.load)
        val effect = loaded.effects.filterIsInstance<BoardEffect.LoadBoard>().single()
        assertEquals(BoardMode.Arrivals, effect.request.mode)
        assertEquals("BHM", effect.request.crs)
        assertEquals(null, effect.request.toCrs)
        assertEquals(null, effect.request.limit)
        assertTrue(loaded.effects.any { it is BoardEffect.WriteCache })
    }

    @Test
    fun noDataOnlyAfterBothModesEmptyAndNoPagingFlags() {
        val waiting = emptyFirst()
        val other = BoardSession.reduce(
            waiting.state,
            BoardEvent.OtherModeLoaded(
                waiting.state.otherModeRequestId!!,
                now,
                BoardResult.Success(emptyAnswer()),
            ),
        )
        assertEquals(BoardPane.NoData, other.state.pane)
    }

    @Test
    fun emptyTrainsWithPagingFlagsBecomeNoMoreToday() {
        val opened = open()
        val loaded = BoardSession.reduce(
            opened.state,
            BoardEvent.BoardLoaded(
                1,
                now,
                BoardResult.Success(emptyAnswer(hasMoreAfter = true)),
            ),
        )
        val other = BoardSession.reduce(
            loaded.state,
            BoardEvent.OtherModeLoaded(
                loaded.state.otherModeRequestId!!,
                now,
                BoardResult.Success(emptyAnswer()),
            ),
        )
        assertEquals(BoardPane.NoMoreToday, other.state.pane)
    }

    @Test
    fun otherModeFailureNeverBecomesNoData() {
        val waiting = emptyFirst()
        val other = BoardSession.reduce(
            waiting.state,
            BoardEvent.OtherModeLoaded(
                waiting.state.otherModeRequestId!!,
                now,
                BoardResult.Failure(BoardFailure.Network),
            ),
        )
        assertEquals(BoardPane.NoMoreToday, other.state.pane)
        assertFalse(other.state.otherModeHasUpcoming)
        assertTrue(other.state.hasGoodBoard)
    }

    @Test
    fun unavailableReasonsAreNotReady() {
        val opened = open()
        val loaded = BoardSession.reduce(
            opened.state,
            BoardEvent.BoardLoaded(1, now, BoardResult.Failure(BoardFailure.Missing)),
        )
        assertEquals(BoardPane.NotReady, loaded.state.pane)
        assertEquals(SessionError.NotReady, loaded.state.error)
    }

    @Test
    fun otherFirstLoadFailureIsFirstLoadError() {
        val opened = open()
        val loaded = BoardSession.reduce(
            opened.state,
            BoardEvent.BoardLoaded(1, now, BoardResult.Failure(BoardFailure.Network)),
        )
        assertEquals(BoardPane.FirstLoadError, loaded.state.pane)
        assertEquals(SessionError.FirstLoad, loaded.state.error)
    }

    @Test
    fun refreshFailureKeepsTheLastGoodBoard() {
        val rows = BoardSession.reduce(
            open().state,
            BoardEvent.BoardLoaded(1, now, BoardResult.Success(upcomingAnswer())),
        )
        val refreshing = BoardSession.reduce(rows.state, BoardEvent.RefreshRequested(now))
        val failed = BoardSession.reduce(
            refreshing.state,
            BoardEvent.BoardLoaded(
                refreshing.state.requestId,
                now,
                BoardResult.Failure(BoardFailure.Timeout),
            ),
        )
        assertEquals(BoardPane.Rows, failed.state.pane)
        assertEquals(rows.state.projection, failed.state.projection)
        assertTrue(failed.state.hasGoodBoard)
    }

    @Test
    fun inFlightRefreshIsIgnored() {
        val opened = open()
        val ignored = BoardSession.reduce(opened.state, BoardEvent.RefreshRequested(now))
        assertEquals(opened.state.requestId, ignored.state.requestId)
        assertTrue(ignored.effects.isEmpty())
    }

    @Test
    fun tickUnderFiveSecondsStaysLoadingCopy() {
        val opened = open()
        val tick = BoardSession.reduce(opened.state, BoardEvent.Tick(now.plusSeconds(4)))
        assertEquals(BoardSessionState.FRESHNESS_LOADING, tick.state.freshnessSlot)
        assertFalse(tick.state.stillLoading)
        val later = BoardSession.reduce(opened.state, BoardEvent.Tick(now.plusSeconds(5)))
        assertEquals(BoardSessionState.FRESHNESS_STILL_LOADING, later.state.freshnessSlot)
        assertTrue(later.state.stillLoading)
    }

    @Test
    fun openedEmitsDefaultDeparturesRequestAndNeverCallingPoints() {
        val opened = openedOnly()
        val read = opened.effects.single() as BoardEffect.ReadCache
        assertEquals("BHM", read.crs)
        val missed = BoardSession.reduce(opened.state, BoardEvent.CacheMiss(now))
        val effect = missed.effects.single() as BoardEffect.LoadBoard
        assertEquals(BoardRequest("BHM", BoardMode.Departures), effect.request)
        assertTrue(missed.effects.none { it is BoardEffect.LoadCallingPoints })
    }

    @Test
    fun cacheHitPaintsCachedBeforeLiveCompletes() {
        val hit = BoardSession.reduce(
            openedOnly().state,
            BoardEvent.CacheHit(cacheEntry(upcomingAnswer()), now),
        )
        assertEquals(BoardPane.Rows, hit.state.pane)
        assertEquals(Freshness.Cached, hit.state.freshness?.state)
        assertTrue(hit.state.fromCache)
        assertTrue(hit.effects.any { it is BoardEffect.LoadBoard })
        assertTrue(hit.effects.any { it is BoardEffect.TouchCache })
        assertEquals(1, hit.state.projection?.upcomingRows?.size)
    }

    @Test
    fun cacheMissIsLoading() {
        val missed = BoardSession.reduce(openedOnly().state, BoardEvent.CacheMiss(now))
        assertEquals(BoardPane.Loading, missed.state.pane)
        assertEquals(SessionLoad.Loading, missed.state.load)
        assertNull(missed.state.freshness)
        assertTrue(missed.effects.single() is BoardEffect.LoadBoard)
    }

    @Test
    fun firstLiveFailAfterCopyIsStaleWithRows() {
        val hit = BoardSession.reduce(
            openedOnly().state,
            BoardEvent.CacheHit(cacheEntry(upcomingAnswer()), now),
        )
        val failed = BoardSession.reduce(
            hit.state,
            BoardEvent.BoardLoaded(hit.state.requestId, now.plusSeconds(2), BoardResult.Failure(BoardFailure.Network)),
        )
        assertEquals(BoardPane.Rows, failed.state.pane)
        assertEquals(1, failed.state.projection?.upcomingRows?.size)
        assertEquals(Freshness.Stale, failed.state.freshness?.state)
        assertTrue(failed.state.hasGoodBoard)
        assertTrue(failed.state.lastRefreshFailed)
    }

    @Test
    fun emptyCopyFollowsU5PanesWithCachedPill() {
        val hit = BoardSession.reduce(
            openedOnly().state,
            BoardEvent.CacheHit(cacheEntry(emptyAnswer(hasMoreAfter = true)), now),
        )
        assertEquals(Freshness.Cached, hit.state.freshness?.state)
        val other = BoardSession.reduce(
            hit.state,
            BoardEvent.OtherModeLoaded(
                hit.state.otherModeRequestId!!,
                now,
                BoardResult.Success(emptyAnswer()),
            ),
        )
        assertEquals(BoardPane.NoMoreToday, other.state.pane)
        assertEquals(Freshness.Cached, other.state.freshness?.state)
        assertTrue(other.state.hasGoodBoard)
    }

    @Test
    fun chipIsDerivedOnCachePaint() {
        val hit = BoardSession.reduce(
            openedOnly().state,
            BoardEvent.CacheHit(cacheEntry(cancelledAnswer()), now),
        )
        assertNotNull(hit.state.disruption)
        assertEquals(DisruptionSeverity.Red, hit.state.disruption?.severity)
        assertTrue(hit.state.chipVisible)
    }

    @Test
    fun tickReprojectsAPastTrainAfterSixtySeconds() {
        val loaded = BoardSession.reduce(
            open().state,
            BoardEvent.BoardLoaded(1, now, BoardResult.Success(upcomingAnswer(publicDep = "0900"))),
        )
        assertEquals(1, loaded.state.projection?.upcomingRows?.size)
        val later = BoardSession.reduce(loaded.state, BoardEvent.Tick(now.plusSeconds(60)))
        assertEquals(0, later.state.projection?.upcomingRows?.size)
        assertEquals(BoardPane.NoMoreToday, later.state.pane)
    }

    @Test
    fun dismissHidesTheChip() {
        val hit = BoardSession.reduce(
            openedOnly().state,
            BoardEvent.CacheHit(cacheEntry(cancelledAnswer()), now),
        )
        val dismissed = BoardSession.reduce(hit.state, BoardEvent.ChipDismissed)
        assertFalse(dismissed.state.chipVisible)
        val refreshed = BoardSession.reduce(
            dismissed.state.copy(load = SessionLoad.Ready, awaitingOtherMode = false),
            BoardEvent.BoardLoaded(
                dismissed.state.requestId,
                now.plusSeconds(15),
                BoardResult.Success(cancelledAnswer()),
            ),
        )
        assertFalse(refreshed.state.chipVisible)
    }

    @Test
    fun keepAcrossRefreshDropsAGoneKey() {
        val loaded = BoardSession.reduce(
            open().state,
            BoardEvent.BoardLoaded(1, now, BoardResult.Success(twoTrainAnswer())),
        )
        assertEquals(2, loaded.state.projection?.upcomingRows?.size)
        val refreshing = BoardSession.reduce(loaded.state, BoardEvent.RefreshRequested(now.plusSeconds(15)))
        val kept = BoardSession.reduce(
            refreshing.state,
            BoardEvent.BoardLoaded(
                refreshing.state.requestId,
                now.plusSeconds(16),
                BoardResult.Success(upcomingAnswer()),
            ),
        )
        assertEquals(listOf("g1:0"), kept.state.projection?.upcomingRows?.map { it.key })
    }

    @Test
    fun liveSuccessWritesTheDefaultViewCopy() {
        val loaded = BoardSession.reduce(
            open().state,
            BoardEvent.BoardLoaded(1, now, BoardResult.Success(upcomingAnswer())),
        )
        val write = loaded.effects.single() as BoardEffect.WriteCache
        assertEquals("BHM", write.crs)
        assertEquals(Freshness.Live, loaded.state.freshness?.state)
        assertFalse(loaded.state.fromCache)
    }

    private fun openedOnly() = BoardSession.reduce(
        BoardSessionState.openDefaults(""),
        BoardEvent.Opened("BHM", now),
    )

    private fun open() = BoardSession.reduce(
        openedOnly().state,
        BoardEvent.CacheMiss(now),
    )

    private fun emptyFirst() = BoardSession.reduce(
        open().state,
        BoardEvent.BoardLoaded(1, now, BoardResult.Success(emptyAnswer())),
    )

    private fun cacheEntry(answer: BoardAnswer) = BoardCacheEntry(
        formatVersion = BoardCacheEntry.FORMAT_VERSION,
        crs = "BHM",
        serviceDate = "261214",
        cutover = "0400",
        fetchedAt = now.minusHours(2),
        lastOpenedAt = now.minusHours(2),
        answer = answer,
    )

    private fun upcomingAnswer(publicDep: String = "1000") = BoardAnswer(
        calendarDate = "261214",
        crs = "BHM",
        trains = listOf(
            BoardTrain(
                serviceGuid = "g1",
                originCrs = "BHM",
                destCrs = "WVH",
                statusLabel = StatusLabel.OnTime,
                problem = false,
                board = BoardStopTimes(publicDep = publicDep, forecastDep = publicDep, platform = "4"),
            ),
        ),
    )

    private fun cancelledAnswer() = BoardAnswer(
        calendarDate = "261214",
        crs = "BHM",
        trains = listOf(
            BoardTrain(
                serviceGuid = "g1",
                originCrs = "BHM",
                destCrs = "WVH",
                statusLabel = StatusLabel.Cancelled,
                problem = true,
                board = BoardStopTimes(publicDep = "1000", platform = "4"),
            ),
        ),
    )

    private fun twoTrainAnswer() = BoardAnswer(
        calendarDate = "261214",
        crs = "BHM",
        trains = listOf(
            BoardTrain(
                serviceGuid = "g1",
                originCrs = "BHM",
                destCrs = "WVH",
                statusLabel = StatusLabel.OnTime,
                problem = false,
                board = BoardStopTimes(publicDep = "1000", forecastDep = "1000", platform = "4"),
            ),
            BoardTrain(
                serviceGuid = "g2",
                originCrs = "BHM",
                destCrs = "COV",
                statusLabel = StatusLabel.OnTime,
                problem = false,
                board = BoardStopTimes(publicDep = "1010", forecastDep = "1010", platform = "5"),
            ),
        ),
    )

    private fun emptyAnswer(hasMoreAfter: Boolean = false) = BoardAnswer(
        calendarDate = "261214",
        crs = "BHM",
        trains = emptyList(),
        hasMoreAfter = hasMoreAfter,
    )
}
