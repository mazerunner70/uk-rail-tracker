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
        assertTrue(loaded.effects.isEmpty())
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
        val effect = loaded.effects.single() as BoardEffect.LoadBoard
        assertEquals(BoardMode.Arrivals, effect.request.mode)
        assertEquals("BHM", effect.request.crs)
        assertEquals(null, effect.request.toCrs)
        assertEquals(null, effect.request.limit)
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
        val opened = open()
        val effect = opened.effects.single() as BoardEffect.LoadBoard
        assertEquals(BoardRequest("BHM", BoardMode.Departures), effect.request)
        assertTrue(opened.effects.none { it is BoardEffect.LoadCallingPoints })
    }

    private fun open() = BoardSession.reduce(
        BoardSessionState.openDefaults(""),
        BoardEvent.Opened("BHM", now),
    )

    private fun emptyFirst() = BoardSession.reduce(
        open().state,
        BoardEvent.BoardLoaded(1, now, BoardResult.Success(emptyAnswer())),
    )

    private fun upcomingAnswer() = BoardAnswer(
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
        ),
    )

    private fun emptyAnswer(hasMoreAfter: Boolean = false) = BoardAnswer(
        calendarDate = "261214",
        crs = "BHM",
        trains = emptyList(),
        hasMoreAfter = hasMoreAfter,
    )
}
