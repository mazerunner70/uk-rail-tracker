package com.ukrailtracker.localtimetable.domain.board

import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardStopTimes
import com.ukrailtracker.localtimetable.domain.model.BoardTrain
import com.ukrailtracker.localtimetable.domain.model.EmptyState
import com.ukrailtracker.localtimetable.domain.model.NextCall
import com.ukrailtracker.localtimetable.domain.model.RowSection
import com.ukrailtracker.localtimetable.domain.model.RowStatus
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardProjectorTest {

    private val clock = LondonServiceDayClock {
        java.time.ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, LondonServiceDayClock.LONDON)
    }

    @Test
    fun delayWrapsMidnightAndKeepsScheduledAndExpectedApart() {
        val projection = BoardProjector.project(
            answer(
                listOf(
                    train(
                        serviceGuid = "g1",
                        board = stop(publicDep = "2358", forecastDep = "0003"),
                    ),
                ),
            ),
            BoardMode.Departures,
            clock.serviceDayKey("2300", "0400"),
        )
        val row = projection.rows.single()
        assertEquals("2358", row.scheduledHhmm)
        assertEquals("0003", row.expectedHhmm)
        assertEquals(RowStatus.Delayed, row.status)
        assertEquals(5, row.delayMinutes)
        assertEquals(clock.serviceDayKey("2358", "0400") + 5, row.effectiveKey)
    }

    @Test
    fun scheduledWhenNoForecastAndOnTimeWhenForecastEqualsScheduled() {
        val scheduledOnly = BoardProjector.project(
            answer(listOf(train(serviceGuid = "g1", board = stop(publicDep = "1000")))),
            BoardMode.Departures,
            clock.serviceDayKey("0900", "0400"),
        ).rows.single()
        assertEquals(RowStatus.Scheduled, scheduledOnly.status)
        assertNull(scheduledOnly.expectedHhmm)

        val onTime = BoardProjector.project(
            answer(listOf(train(serviceGuid = "g2", board = stop(publicDep = "1000", forecastDep = "1000")))),
            BoardMode.Departures,
            clock.serviceDayKey("0900", "0400"),
        ).rows.single()
        assertEquals(RowStatus.OnTime, onTime.status)
        assertEquals("1000", onTime.expectedHhmm)
    }

    @Test
    fun missingOrSuppressedPlatformBecomesDash() {
        val missing = row(stop(publicDep = "1000", platform = null))
        assertNull(missing.platform)
        assertEquals(BoardRowModelDash, missing.platformDisplay)

        val blank = row(stop(publicDep = "1000", platform = "  "))
        assertNull(blank.platform)
        assertEquals(BoardRowModelDash, blank.platformDisplay)

        val suppressed = row(stop(publicDep = "1000", platform = "4", platformSuppressed = true))
        assertNull(suppressed.platform)
        assertEquals(BoardRowModelDash, suppressed.platformDisplay)

        val kept = row(stop(publicDep = "1000", platform = "1A"))
        assertEquals("1A", kept.platform)
        assertEquals("1A", kept.platformDisplay)
    }

    @Test
    fun cancelledPastRowIsKeptInEarlierSection() {
        val projection = BoardProjector.project(
            answer(
                listOf(
                    train(
                        serviceGuid = null,
                        trainUid = "U-P1",
                        statusLabel = StatusLabel.Cancelled,
                        cancellationLabel = "cancelled",
                        board = stop(publicDep = "0830"),
                    ),
                ),
            ),
            BoardMode.Departures,
            clock.serviceDayKey("0900", "0400"),
        )
        val row = projection.rows.single()
        assertEquals("U-P1:0", row.key)
        assertTrue(row.isCancelled)
        assertFalse(row.upcoming)
        assertEquals(RowSection.Earlier, row.section)
        assertEquals(RowStatus.Cancelled, row.status)
    }

    @Test
    fun blankDestinationCrsIsKept() {
        val projection = BoardProjector.project(
            answer(
                listOf(
                    train(serviceGuid = "g1", destCrs = "  ", board = stop(publicDep = "1000")),
                ),
            ),
            BoardMode.Departures,
            clock.serviceDayKey("0900", "0400"),
        )
        assertEquals(1, projection.rows.size)
        assertEquals("", projection.rows.single().destCrs)
    }

    @Test
    fun emptyStateClassesFollowBr51() {
        val nowKey = clock.serviceDayKey("0900", "0400")
        val noData = BoardProjector.project(answer(emptyList()), BoardMode.Departures, nowKey)
        assertEquals(EmptyState.NoData, noData.emptyState)

        val noMatch = BoardProjector.project(
            answer(emptyList(), toCrs = "WVH"),
            BoardMode.Departures,
            nowKey,
        )
        assertEquals(EmptyState.NoMatch, noMatch.emptyState)

        val noMore = BoardProjector.project(
            answer(listOf(train(serviceGuid = "g1", board = stop(publicDep = "0800")))),
            BoardMode.Departures,
            nowKey,
        )
        assertEquals(EmptyState.NoMoreToday, noMore.emptyState)
        assertEquals(1, noMore.earlierRows.size)
        assertTrue(noMore.upcomingRows.isEmpty())
    }

    @Test
    fun otherModeHasUpcomingWhenTheOtherModeWouldStillHaveARow() {
        val answer = answer(
            listOf(
                train(
                    serviceGuid = "g-s3",
                    originCrs = "BHM",
                    destCrs = "SOL",
                    board = stop(publicArr = "1020", publicDep = null),
                ),
            ),
        )
        val nowKey = clock.serviceDayKey("0930", "0400")
        val departures = BoardProjector.project(answer, BoardMode.Departures, nowKey)
        assertTrue(departures.rows.isEmpty())
        assertTrue(departures.otherModeHasUpcoming)

        val arrivals = BoardProjector.project(answer, BoardMode.Arrivals, nowKey)
        assertEquals(1, arrivals.rows.size)
        assertFalse(arrivals.otherModeHasUpcoming)
    }

    @Test
    fun callingHintTakesAtMostThreeCrsAndPagingFieldsAreCopied() {
        val projection = BoardProjector.project(
            answer(
                trains = listOf(
                    train(
                        serviceGuid = "g1",
                        board = stop(publicDep = "1000"),
                        nextCalls = listOf(
                            NextCall("AAA"),
                            NextCall("BBB"),
                            NextCall("CCC"),
                            NextCall("DDD"),
                        ),
                    ),
                ),
                hasMoreBefore = true,
                hasMoreAfter = true,
                earlierCount = 3,
                appliedLimit = 10,
                ceilingCut = true,
            ),
            BoardMode.Departures,
            clock.serviceDayKey("0900", "0400"),
        )
        assertEquals(listOf("AAA", "BBB", "CCC"), projection.rows.single().callingHint)
        assertTrue(projection.hasMoreBefore)
        assertTrue(projection.hasMoreAfter)
        assertEquals(3, projection.earlierCount)
        assertEquals(10, projection.appliedLimit)
        assertTrue(projection.ceilingCut)
    }

    @Test
    fun publicTimeMissingUsesForecastAsScheduled() {
        val row = BoardProjector.project(
            answer(
                listOf(
                    train(
                        serviceGuid = "g1",
                        board = stop(publicDep = null, forecastDep = "1012"),
                    ),
                ),
            ),
            BoardMode.Departures,
            clock.serviceDayKey("0900", "0400"),
        ).rows.single()
        assertEquals("1012", row.scheduledHhmm)
        assertEquals("1012", row.expectedHhmm)
    }

    private fun row(board: BoardStopTimes) = BoardProjector.project(
        answer(listOf(train(serviceGuid = "g1", board = board))),
        BoardMode.Departures,
        clock.serviceDayKey("0900", "0400"),
    ).rows.single()

    private fun stop(
        publicArr: String? = null,
        publicDep: String? = "1000",
        forecastArr: String? = null,
        forecastDep: String? = null,
        platform: String? = "1",
        platformSuppressed: Boolean = false,
    ) = BoardStopTimes(
        publicArr = publicArr,
        publicDep = publicDep,
        forecastArr = forecastArr,
        forecastDep = forecastDep,
        platform = platform,
        platformSuppressed = platformSuppressed,
    )

    private fun train(
        serviceGuid: String?,
        trainUid: String = "U-1",
        originCrs: String = "BHM",
        destCrs: String = "WVH",
        statusLabel: StatusLabel = StatusLabel.OnTime,
        cancellationLabel: String? = null,
        board: BoardStopTimes,
        nextCalls: List<NextCall> = emptyList(),
    ) = BoardTrain(
        serviceGuid = serviceGuid,
        trainUid = trainUid,
        originCrs = originCrs,
        destCrs = destCrs,
        statusLabel = statusLabel,
        problem = statusLabel == StatusLabel.Cancelled,
        board = board,
        cancellationLabel = cancellationLabel,
        runDate = "261214",
        nextCalls = nextCalls,
    )

    private fun answer(
        trains: List<BoardTrain>,
        toCrs: String? = null,
        hasMoreBefore: Boolean = false,
        hasMoreAfter: Boolean = false,
        earlierCount: Int = 0,
        appliedLimit: Int = 200,
        ceilingCut: Boolean = false,
    ) = BoardAnswer(
        calendarDate = "261214",
        crs = "SOL",
        toCrs = toCrs,
        trains = trains,
        serviceDate = "261214",
        cutover = "0400",
        hasMoreBefore = hasMoreBefore,
        hasMoreAfter = hasMoreAfter,
        earlierCount = earlierCount,
        appliedLimit = appliedLimit,
        ceilingCut = ceilingCut,
    )

    companion object {
        private const val BoardRowModelDash = "\u2014"
    }
}
