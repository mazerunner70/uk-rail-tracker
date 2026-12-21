package com.ukrailtracker.localtimetable.domain.session

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class BoardSessionStateDefaultsTest {

    @Test
    fun openDefaultsAreDeparturesAllAndLoading() {
        val state = BoardSessionState.openDefaults("BHM")
        assertEquals("BHM", state.crs)
        assertEquals(BoardMode.Departures, state.mode)
        assertEquals(BoardSessionState.FILTER_ALL, state.filter)
        assertEquals(SessionLoad.Loading, state.load)
        assertEquals(BoardPane.Loading, state.pane)
        assertEquals(BoardSessionState.FRESHNESS_LOADING, state.freshnessSlot)
    }

    @Test
    fun openSlotsStayPresentAndFalse() {
        val state = BoardSessionState.openDefaults("BHM")
        assertFalse(state.disruptionSlot)
        assertFalse(state.stripSlot)
        assertFalse(state.pinSlot)
        assertFalse(state.youAreHereSlot)
        assertFalse(state.hasGoodBoard)
        assertFalse(state.stillLoading)
        assertFalse(state.awaitingOtherMode)
        assertNull(state.error)
        assertNull(state.projection)
        assertNull(state.otherModeRequestId)
    }

    @Test
    fun sessionLoadAndErrorEnumsCoverTheC7Set() {
        assertEquals(
            listOf(
                SessionLoad.Idle,
                SessionLoad.Loading,
                SessionLoad.Refreshing,
                SessionLoad.Ready,
                SessionLoad.Failed,
            ),
            SessionLoad.entries,
        )
        assertEquals(listOf(SessionError.FirstLoad, SessionError.NotReady), SessionError.entries)
    }

    @Test
    fun boardPaneCoversLoadingRowsAndTheFourMessages() {
        assertEquals(
            listOf(
                BoardPane.Loading,
                BoardPane.FirstLoadError,
                BoardPane.NotReady,
                BoardPane.Rows,
                BoardPane.FilterEmpty,
                BoardPane.NoData,
                BoardPane.NoMoreToday,
            ),
            BoardPane.entries,
        )
    }

    @Test
    fun openRequestIdStartsAtZeroWithNoProjection() {
        val state = BoardSessionState.openDefaults("sol")
        assertEquals(0, state.requestId)
        assertFalse(state.otherModeHasUpcoming)
        assertNull(state.loadStartedAt)
    }

    @Test
    fun openDefaultsLeaveFreshnessNullUntilABoardExists() {
        val state = BoardSessionState.openDefaults("BHM")
        assertNull(state.freshness)
        assertNull(state.lastGoodAnswer)
        assertNull(state.receivedAt)
        assertNull(state.disruption)
        assertNull(state.lastPollAt)
        assertFalse(state.fromCache)
        assertFalse(state.lastRefreshFailed)
        assertFalse(state.chipVisible)
        assertFalse(state.screenStarted)
        assertEquals(BoardSessionState.FRESHNESS_LOADING, state.freshnessSlot)
        assertFalse(state.disruptionSlot)
    }
}
