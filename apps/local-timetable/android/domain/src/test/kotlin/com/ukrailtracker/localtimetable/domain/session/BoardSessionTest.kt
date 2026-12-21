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
        assertEquals("0900", effect.request.after)
        assertEquals(10, effect.request.limit)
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
        assertEquals("BHM", effect.request.crs)
        assertEquals(BoardMode.Departures, effect.request.mode)
        assertEquals("0900", effect.request.after)
        assertEquals(10, effect.request.limit)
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
    fun liveLoadBoardStillSendsCrsAndModeOnly() {
        val missed = BoardSession.reduce(openedOnly().state, BoardEvent.CacheMiss(now))
        val effect = missed.effects.single() as BoardEffect.LoadBoard
        assertEquals("BHM", effect.request.crs)
        assertEquals(BoardMode.Departures, effect.request.mode)
        assertEquals("0900", effect.request.after)
        assertEquals(10, effect.request.limit)
        assertEquals(null, effect.request.toCrs)
        assertEquals(null, effect.request.before)
    }

    @Test
    fun callingPointsLoadedIsANoOp() {
        val loaded = BoardSession.reduce(
            open().state,
            BoardEvent.BoardLoaded(1, now, BoardResult.Success(upcomingAnswer())),
        )
        val after = BoardSession.reduce(
            loaded.state,
            BoardEvent.CallingPointsLoaded(
                "g1",
                "261214",
                com.ukrailtracker.localtimetable.domain.model.CallingPointsResult.NotFound,
            ),
        )
        assertEquals(loaded.state, after.state)
        assertTrue(after.effects.isEmpty())
    }

    @Test
    fun filledOtherModePageSkipsTheRequest() {
        val arrivals = upcomingAnswer().copy(
            trains = upcomingAnswer().trains.map { train ->
                train.copy(
                    board = train.board.copy(publicArr = "1000", forecastArr = "1000"),
                )
            },
        )
        val rows = BoardSession.reduce(
            open().state,
            BoardEvent.BoardLoaded(1, now, BoardResult.Success(upcomingAnswer())),
        )
        val remembered = rows.state.copy(
            lastGoodByMode = rows.state.lastGoodByMode + (BoardMode.Arrivals to arrivals),
            load = SessionLoad.Ready,
        )
        val switched = BoardSession.reduce(
            remembered,
            BoardEvent.ModeChanged(BoardMode.Arrivals, now),
        )
        assertEquals(BoardMode.Arrivals, switched.state.mode)
        assertTrue(switched.effects.none { it is BoardEffect.LoadBoard })
        assertEquals(BoardPane.Rows, switched.state.pane)
    }

    @Test
    fun unfilledModeSwitchRequestsOnePage() {
        val rows = BoardSession.reduce(
            open().state,
            BoardEvent.BoardLoaded(1, now, BoardResult.Success(upcomingAnswer())),
        )
        val switched = BoardSession.reduce(
            rows.state.copy(load = SessionLoad.Ready),
            BoardEvent.ModeChanged(BoardMode.Arrivals, now),
        )
        val effect = switched.effects.filterIsInstance<BoardEffect.LoadBoard>().single()
        assertEquals(BoardMode.Arrivals, effect.request.mode)
        assertEquals(10, effect.request.limit)
        assertEquals("0900", effect.request.after)
    }

    @Test
    fun arrivalsResetsDeparturesOnlyFilters() {
        val rows = loadedRows()
        val toward = rows.copy(
            filterKind = BoardFilter.TowardStar,
            orderedFavourites = listOf("WVH"),
            load = SessionLoad.Ready,
        )
        val switched = BoardSession.reduce(toward, BoardEvent.ModeChanged(BoardMode.Arrivals, now))
        assertEquals(BoardFilter.All, switched.state.filterKind)
        assertEquals(BoardSessionState.FILTER_ALL, switched.state.filter)
    }

    @Test
    fun nextSixtyStaysAcrossModeSwitchAndCollapsesTheStrip() {
        val rows = loadedRows().copy(
            filterKind = BoardFilter.Next60,
            stripExpanded = true,
            stripPageCount = 1,
            load = SessionLoad.Ready,
        )
        val switched = BoardSession.reduce(rows, BoardEvent.ModeChanged(BoardMode.Arrivals, now))
        assertEquals(BoardFilter.Next60, switched.state.filterKind)
        assertFalse(switched.state.stripExpanded)
        assertEquals(0, switched.state.stripPageCount)
    }

    @Test
    fun showMoreRaisesPageCount() {
        val rows = loadedRows().copy(load = SessionLoad.Ready)
        val more = BoardSession.reduce(rows, BoardEvent.ShowMore(now))
        assertEquals(2, more.state.pageCount)
        val effect = more.effects.filterIsInstance<BoardEffect.LoadBoard>().single()
        assertEquals(20, effect.request.limit)
    }

    @Test
    fun showMoreWithOpenStripReasksBothAndKeepsEarlierRows() {
        val rows = loadedRows().copy(
            load = SessionLoad.Ready,
            stripExpanded = true,
            stripPageCount = 1,
        )
        val more = BoardSession.reduce(rows, BoardEvent.ShowMore(now))
        assertEquals(2, more.state.pageCount)
        assertEquals(PlanPurpose.Both, more.state.planPurpose)
        val loads = more.effects.filterIsInstance<BoardEffect.LoadBoard>()
        assertEquals(2, loads.size)
        assertTrue(loads.any { it.request.limit == 20 && it.request.before == null })
        assertTrue(loads.any { it.request.limit == null && it.request.before == "0900" })
        assertTrue(more.state.inFlightStripIds.isNotEmpty())
        val upcomingLoad = loads.first { it.requestId !in more.state.inFlightStripIds }
        val stripLoad = loads.first { it.requestId in more.state.inFlightStripIds }
        val afterUpcoming = BoardSession.reduce(
            more.state,
            BoardEvent.BoardLoaded(
                upcomingLoad.requestId,
                now,
                BoardResult.Success(upcomingAnswer(publicDep = "1000")),
            ),
        )
        val done = BoardSession.reduce(
            afterUpcoming.state,
            BoardEvent.BoardLoaded(
                stripLoad.requestId,
                now,
                BoardResult.Success(stripAnswer()),
            ),
        )
        assertEquals(1, done.state.projection?.earlierRows?.size)
        assertEquals(1, done.state.projection?.upcomingRows?.size)
        assertTrue(done.state.stripExpanded)
    }

    @Test
    fun bothMergeKeepsStripClassificationAfterTheMinuteTicks() {
        val rows = loadedRows().copy(
            load = SessionLoad.Ready,
            stripExpanded = true,
            stripPageCount = 1,
        )
        val planned = BoardSession.reduce(rows, BoardEvent.RefreshRequested(now))
        val loads = planned.effects.filterIsInstance<BoardEffect.LoadBoard>()
        val upcomingLoad = loads.first { it.requestId !in planned.state.inFlightStripIds }
        val stripLoad = loads.first { it.requestId in planned.state.inFlightStripIds }
        val nextMinute = now.plusMinutes(1)
        val afterUpcoming = BoardSession.reduce(
            planned.state,
            BoardEvent.BoardLoaded(
                upcomingLoad.requestId,
                nextMinute,
                BoardResult.Success(upcomingAnswer(publicDep = "1005")),
            ),
        )
        val done = BoardSession.reduce(
            afterUpcoming.state,
            BoardEvent.BoardLoaded(
                stripLoad.requestId,
                nextMinute,
                BoardResult.Success(stripAnswer()),
            ),
        )
        assertEquals(1, done.state.projection?.earlierRows?.size)
        assertEquals("g-strip", done.state.projection?.earlierRows?.single()?.serviceGuid)
        assertEquals(1, done.state.projection?.upcomingRows?.size)
    }

    @Test
    fun fullLastPageHidesShowMoreWhenHasMoreAfterIsFalse() {
        val opened = open()
        val ten = tenTrainAnswer(hasMoreAfter = false)
        val loaded = BoardSession.reduce(
            opened.state,
            BoardEvent.BoardLoaded(1, now, BoardResult.Success(ten)),
        )
        assertEquals(10, loaded.state.projection?.upcomingRows?.size)
        assertFalse(loaded.state.showMore)
    }

    @Test
    fun unpinningLastTowardFavouriteResetsToAllAndReasks() {
        val ready = loadedRows().copy(
            filterKind = BoardFilter.TowardStar,
            orderedFavourites = listOf("BHM", "WVH"),
            load = SessionLoad.Ready,
        )
        val changed = BoardSession.reduce(
            ready,
            BoardEvent.FavouritesChanged(listOf("BHM"), now),
        )
        assertEquals(BoardFilter.All, changed.state.filterKind)
        assertEquals(BoardSession.PIN_HINT, changed.state.favouriteNote)
        val load = changed.effects.filterIsInstance<BoardEffect.LoadBoard>().single()
        assertEquals(null, load.request.toCrs)
        assertEquals(10, load.request.limit)
    }

    @Test
    fun nextSixtyHasNoShowMoreRequest() {
        val rows = loadedRows().copy(filterKind = BoardFilter.Next60, load = SessionLoad.Ready)
        val more = BoardSession.reduce(rows, BoardEvent.ShowMore(now))
        assertEquals(1, more.state.pageCount)
        assertTrue(more.effects.isEmpty())
    }

    @Test
    fun callingAtTapDoesNotChangeTheFilter() {
        val rows = loadedRows().copy(load = SessionLoad.Ready)
        val tapped = BoardSession.reduce(rows, BoardEvent.CallingAtTapped(now))
        assertEquals(BoardFilter.All, tapped.state.filterKind)
        assertTrue(tapped.effects.single() is BoardEffect.OpenCallingAtPicker)
    }

    @Test
    fun sameStationCallingAtPickIsRefused() {
        val rows = loadedRows().copy(load = SessionLoad.Ready)
        val picked = BoardSession.reduce(rows, BoardEvent.CallingAtPicked("BHM", now))
        assertEquals(BoardFilter.All, picked.state.filterKind)
        assertTrue(picked.effects.isEmpty())
    }

    @Test
    fun hideResetsStripPageCount() {
        val openStrip = loadedRows().copy(
            stripExpanded = true,
            stripPageCount = 2,
            load = SessionLoad.Ready,
        )
        val hidden = BoardSession.reduce(openStrip, BoardEvent.StripToggled(now))
        assertFalse(hidden.state.stripExpanded)
        assertEquals(0, hidden.state.stripPageCount)
        assertTrue(hidden.effects.isEmpty())
    }

    @Test
    fun towardStarWaitsForEveryInFlightIdThenMerges() {
        val ready = loadedRows().copy(
            orderedFavourites = listOf("WVH", "COV"),
            load = SessionLoad.Ready,
        )
        val planned = BoardSession.reduce(
            ready,
            BoardEvent.FilterChanged(BoardFilter.TowardStar, now),
        )
        val loads = planned.effects.filterIsInstance<BoardEffect.LoadBoard>()
        assertEquals(2, loads.size)
        assertEquals(setOf("WVH", "COV"), loads.map { it.request.toCrs }.toSet())
        val first = BoardSession.reduce(
            planned.state,
            BoardEvent.BoardLoaded(loads[0].requestId, now, BoardResult.Success(upcomingAnswer())),
        )
        assertEquals(1, first.state.inFlightIds.size)
        val second = BoardSession.reduce(
            first.state,
            BoardEvent.BoardLoaded(loads[1].requestId, now, BoardResult.Success(upcomingAnswer())),
        )
        assertTrue(second.state.inFlightIds.isEmpty())
        assertEquals(BoardPane.Rows, second.state.pane)
        assertEquals(BoardFilter.TowardStar, second.state.filterKind)
    }

    @Test
    fun towardStarPartialFailureKeepsTheOtherFavouritesAndMarksStale() {
        val ready = loadedRows().copy(
            orderedFavourites = listOf("WVH", "COV"),
            load = SessionLoad.Ready,
        )
        val planned = BoardSession.reduce(
            ready,
            BoardEvent.FilterChanged(BoardFilter.TowardStar, now),
        )
        val loads = planned.effects.filterIsInstance<BoardEffect.LoadBoard>()
        val first = BoardSession.reduce(
            planned.state,
            BoardEvent.BoardLoaded(loads[0].requestId, now, BoardResult.Success(upcomingAnswer())),
        )
        val second = BoardSession.reduce(
            first.state,
            BoardEvent.BoardLoaded(loads[1].requestId, now, BoardResult.Failure(BoardFailure.Network)),
        )
        assertEquals(BoardPane.Rows, second.state.pane)
        assertEquals(Freshness.Stale, second.state.freshness?.state)
        assertEquals("1 pinned station couldn't be checked", second.state.favouriteNote)
    }

    @Test
    fun filterEmptyCopyNeverShowsNoMoreToday() {
        val ready = loadedRows().copy(load = SessionLoad.Ready)
        val planned = BoardSession.reduce(
            ready,
            BoardEvent.FilterChanged(BoardFilter.Next60, now),
        )
        val loaded = BoardSession.reduce(
            planned.state,
            BoardEvent.BoardLoaded(
                planned.state.requestId,
                now,
                BoardResult.Success(emptyAnswer()),
            ),
        )
        assertEquals(BoardPane.FilterEmpty, loaded.state.pane)
        assertFalse(loaded.state.pane == BoardPane.NoMoreToday)
    }

    @Test
    fun defaultViewCacheWriteSurvivesShowMoreDepth() {
        val rows = loadedRows().copy(load = SessionLoad.Ready)
        val more = BoardSession.reduce(rows, BoardEvent.ShowMore(now))
        val loaded = BoardSession.reduce(
            more.state,
            BoardEvent.BoardLoaded(
                more.state.requestId,
                now,
                BoardResult.Success(upcomingAnswer()),
            ),
        )
        assertTrue(loaded.effects.any { it is BoardEffect.WriteCache })
        assertEquals(2, loaded.state.pageCount)
    }

    @Test
    fun expandShowsLoadingThenFailAndRetryAndIgnoresASecondTapWhileLoading() {
        val rows = loadedRows().copy(load = SessionLoad.Ready)
        val expanded = BoardSession.reduce(rows, BoardEvent.RowToggled("g1", "261214"))
        val key = ExpandState.key("g1", "261214")
        assertEquals(ExpandStatus.Loading, expanded.state.expansions[key]?.status)
        assertTrue(expanded.effects.single() is BoardEffect.LoadCallingPoints)
        val again = BoardSession.reduce(expanded.state, BoardEvent.RowToggled("g1", "261214"))
        assertTrue(again.effects.isEmpty())
        val failed = BoardSession.reduce(
            expanded.state,
            BoardEvent.CallingPointsLoaded(
                "g1",
                "261214",
                com.ukrailtracker.localtimetable.domain.model.CallingPointsResult.NotFound,
            ),
        )
        assertEquals(ExpandStatus.Failed, failed.state.expansions[key]?.status)
        val retry = BoardSession.reduce(
            failed.state,
            BoardEvent.CallingPointsRetry("g1", "261214"),
        )
        assertEquals(ExpandStatus.Loading, retry.state.expansions[key]?.status)
        assertTrue(retry.effects.single() is BoardEffect.LoadCallingPoints)
    }

    @Test
    fun refreshKeepsDepthStripAndExpansions() {
        val ready = loadedRows().copy(
            pageCount = 2,
            stripExpanded = true,
            stripPageCount = 1,
            load = SessionLoad.Ready,
            expansions = mapOf(
                ExpandState.key("g1", "261214") to ExpandState(
                    "g1",
                    "261214",
                    ExpandStatus.Loaded,
                ),
            ),
        )
        val refreshed = BoardSession.reduce(ready, BoardEvent.RefreshRequested(now))
        assertEquals(2, refreshed.state.pageCount)
        assertEquals(1, refreshed.state.stripPageCount)
        assertTrue(refreshed.state.stripExpanded)
        assertEquals(ExpandStatus.Loaded, refreshed.state.expansions[ExpandState.key("g1", "261214")]?.status)
        val loads = refreshed.effects.filterIsInstance<BoardEffect.LoadBoard>()
        assertEquals(2, loads.size)
        assertTrue(loads.none { it.request.limit == 10 && it.request.before != null })
        assertTrue(refreshed.effects.none { it is BoardEffect.LoadCallingPoints })
    }

    @Test
    fun returnResetRestoresDeparturesAllAndCollapsedStrip() {
        val reset = BoardSessionState.openDefaults("BHM")
        assertEquals(BoardMode.Departures, reset.mode)
        assertEquals(BoardFilter.All, reset.filterKind)
        assertEquals(1, reset.pageCount)
        assertEquals(0, reset.stripPageCount)
        assertFalse(reset.stripExpanded)
        assertTrue(reset.expansions.isEmpty())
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

    private fun loadedRows() = BoardSession.reduce(
        open().state,
        BoardEvent.BoardLoaded(1, now, BoardResult.Success(upcomingAnswer())),
    ).state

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

    private fun stripAnswer() = BoardAnswer(
        calendarDate = "261214",
        crs = "BHM",
        trains = listOf(
            BoardTrain(
                serviceGuid = "g-strip",
                originCrs = "BHM",
                destCrs = "WVH",
                statusLabel = StatusLabel.OnTime,
                problem = false,
                board = BoardStopTimes(publicDep = "0830", forecastDep = "0830", platform = "1"),
            ),
        ),
        earlierCount = 1,
    )

    private fun tenTrainAnswer(hasMoreAfter: Boolean) = BoardAnswer(
        calendarDate = "261214",
        crs = "BHM",
        trains = (1..10).map { index ->
            BoardTrain(
                serviceGuid = "g$index",
                originCrs = "BHM",
                destCrs = "WVH",
                statusLabel = StatusLabel.OnTime,
                problem = false,
                board = BoardStopTimes(
                    publicDep = "%02d%02d".format(10 + index / 6, (index * 5) % 60),
                    forecastDep = "%02d%02d".format(10 + index / 6, (index * 5) % 60),
                    platform = "4",
                ),
            )
        },
        hasMoreAfter = hasMoreAfter,
    )
}
