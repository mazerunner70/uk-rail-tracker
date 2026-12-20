package com.ukrailtracker.localtimetable.domain.session

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.board.BoardProjector
import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardRowModel
import com.ukrailtracker.localtimetable.domain.model.BoardStopTimes
import com.ukrailtracker.localtimetable.domain.model.BoardTrain
import com.ukrailtracker.localtimetable.domain.model.RowStatus
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import org.junit.Assert.assertEquals
import org.junit.Test

class BoardDisruptionRuleTest {

    private val clock = LondonServiceDayClock {
        java.time.ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, LondonServiceDayClock.LONDON)
    }

    @Test
    fun emptyUpcomingIsGreen() {
        val disruption = BoardDisruptionRule.from("BHM", emptyList())
        assertEquals(DisruptionSeverity.Green, disruption.severity)
        assertEquals(0, disruption.cancelledCount)
        assertEquals(0, disruption.delayedCount)
    }

    @Test
    fun anyCancellationIsRed() {
        val rows = project(
            train("g1", StatusLabel.Cancelled),
            train("g2", StatusLabel.OnTime),
        )
        val disruption = BoardDisruptionRule.from("BHM", rows)
        assertEquals(DisruptionSeverity.Red, disruption.severity)
        assertEquals(1, disruption.cancelledCount)
    }

    @Test
    fun deactivatedCountsAsCancelled() {
        val rows = project(train("g1", StatusLabel.Deactivated))
        assertEquals(RowStatus.Deactivated, rows.single().status)
        val disruption = BoardDisruptionRule.from("BHM", rows)
        assertEquals(DisruptionSeverity.Red, disruption.severity)
        assertEquals(1, disruption.cancelledCount)
    }

    @Test
    fun maxDelayAtLeastFifteenIsRed() {
        val rows = project(
            delayed("g1", scheduled = "1000", forecast = "1015"),
            train("g2", StatusLabel.OnTime),
            train("g3", StatusLabel.OnTime),
        )
        val disruption = BoardDisruptionRule.from("BHM", rows)
        assertEquals(DisruptionSeverity.Red, disruption.severity)
        assertEquals(15, disruption.maxDelayMinutes)
    }

    @Test
    fun atLeastHalfDelayedIsRed() {
        val rows = project(
            delayed("g1", "1000", "1004"),
            delayed("g2", "1005", "1008"),
            train("g3", StatusLabel.OnTime),
            train("g4", StatusLabel.OnTime),
        )
        val disruption = BoardDisruptionRule.from("BHM", rows)
        assertEquals(DisruptionSeverity.Red, disruption.severity)
        assertEquals(2, disruption.delayedCount)
    }

    @Test
    fun anyDelayBelowHalfAndUnderFifteenIsAmber() {
        val rows = project(
            delayed("g1", "1000", "1005"),
            train("g2", StatusLabel.OnTime),
            train("g3", StatusLabel.OnTime),
        )
        val disruption = BoardDisruptionRule.from("BHM", rows)
        assertEquals(DisruptionSeverity.Amber, disruption.severity)
        assertEquals(1, disruption.delayedCount)
        assertEquals(5, disruption.maxDelayMinutes)
    }

    @Test
    fun thresholdsAgreeWithTheHomeBoardRuleShape() {
        val green = BoardDisruptionRule.from("BHM", project(train("g1", StatusLabel.OnTime)))
        val amber = BoardDisruptionRule.from(
            "BHM",
            project(delayed("g1", "1000", "1005"), train("g2", StatusLabel.OnTime), train("g3", StatusLabel.OnTime)),
        )
        val red = BoardDisruptionRule.from("BHM", project(train("g1", StatusLabel.Cancelled)))
        assertEquals(DisruptionSeverity.Green, green.severity)
        assertEquals(DisruptionSeverity.Amber, amber.severity)
        assertEquals(DisruptionSeverity.Red, red.severity)
    }

    private fun project(vararg trains: BoardTrain): List<BoardRowModel> =
        BoardProjector.project(
            BoardAnswer(
                calendarDate = "261214",
                crs = "BHM",
                trains = trains.toList(),
                serviceDate = "261214",
            ),
            BoardMode.Departures,
            clock.nowKey("0400"),
        ).upcomingRows

    private fun train(guid: String, status: StatusLabel) = BoardTrain(
        serviceGuid = guid,
        originCrs = "BHM",
        destCrs = "WVH",
        statusLabel = status,
        problem = status != StatusLabel.OnTime,
        board = BoardStopTimes(publicDep = "1000", forecastDep = "1000", platform = "4"),
    )

    private fun delayed(guid: String, scheduled: String, forecast: String) = BoardTrain(
        serviceGuid = guid,
        originCrs = "BHM",
        destCrs = "WVH",
        statusLabel = StatusLabel.Delayed,
        problem = true,
        board = BoardStopTimes(publicDep = scheduled, forecastDep = forecast, platform = "4"),
    )
}
