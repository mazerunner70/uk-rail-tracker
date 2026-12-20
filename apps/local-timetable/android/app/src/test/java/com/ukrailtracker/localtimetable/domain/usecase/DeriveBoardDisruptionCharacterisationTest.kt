package com.ukrailtracker.localtimetable.domain.usecase

import com.ukrailtracker.localtimetable.domain.model.Departure
import com.ukrailtracker.localtimetable.domain.model.DisruptionSeverity
import com.ukrailtracker.localtimetable.domain.model.TrainStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class DeriveBoardDisruptionCharacterisationTest {

    @Test
    fun emptyBoardIsGreen() {
        val summary = DeriveBoardDisruption.fromDepartures(emptyList())
        assertEquals(DisruptionSeverity.Green, summary.severity)
        assertEquals(0, summary.cancelledCount)
        assertEquals(0, summary.delayedCount)
    }

    @Test
    fun anyCancellationIsRed() {
        val summary = DeriveBoardDisruption.fromDepartures(
            listOf(
                departure(TrainStatus.Cancelled),
                departure(TrainStatus.OnTime),
            ),
        )
        assertEquals(DisruptionSeverity.Red, summary.severity)
        assertEquals(1, summary.cancelledCount)
    }

    @Test
    fun maxDelayAtLeastFifteenIsRed() {
        val summary = DeriveBoardDisruption.fromDepartures(
            listOf(
                departure(TrainStatus.Delayed, delayMinutes = 15),
                departure(TrainStatus.OnTime),
                departure(TrainStatus.OnTime),
            ),
        )
        assertEquals(DisruptionSeverity.Red, summary.severity)
        assertEquals(15, summary.maxDelayMinutes)
    }

    @Test
    fun atLeastHalfDelayedIsRed() {
        val summary = DeriveBoardDisruption.fromDepartures(
            listOf(
                departure(TrainStatus.Delayed, delayMinutes = 4),
                departure(TrainStatus.Delayed, delayMinutes = 3),
                departure(TrainStatus.OnTime),
                departure(TrainStatus.OnTime),
            ),
        )
        assertEquals(DisruptionSeverity.Red, summary.severity)
        assertEquals(2, summary.delayedCount)
    }

    @Test
    fun anyDelayBelowHalfAndUnderFifteenIsAmber() {
        val summary = DeriveBoardDisruption.fromDepartures(
            listOf(
                departure(TrainStatus.Delayed, delayMinutes = 5),
                departure(TrainStatus.OnTime),
                departure(TrainStatus.OnTime),
            ),
        )
        assertEquals(DisruptionSeverity.Amber, summary.severity)
        assertEquals(1, summary.delayedCount)
        assertEquals(5, summary.maxDelayMinutes)
    }

    @Test
    fun allOnTimeIsGreen() {
        val summary = DeriveBoardDisruption.fromDepartures(
            listOf(
                departure(TrainStatus.OnTime),
                departure(TrainStatus.OnTime),
            ),
        )
        assertEquals(DisruptionSeverity.Green, summary.severity)
    }

    private fun departure(
        status: TrainStatus,
        delayMinutes: Int? = null,
    ) = Departure(
        destination = "Wolverhampton",
        destinationCrs = "WVH",
        scheduledTimeLabel = "10:00",
        expectedLabel = if (status == TrainStatus.Delayed) "10:${(delayMinutes ?: 0).toString().padStart(2, '0')}" else "On time",
        platform = "4",
        operatorName = "West Midlands Trains",
        status = status,
        delayMinutes = delayMinutes,
        serviceId = null,
    )
}
