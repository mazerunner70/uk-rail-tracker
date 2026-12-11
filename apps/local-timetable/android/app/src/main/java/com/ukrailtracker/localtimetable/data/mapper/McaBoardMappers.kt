package com.ukrailtracker.localtimetable.data.mapper

import com.ukrailtracker.localtimetable.domain.board.StationBoardProjector
import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.CallingPoint
import com.ukrailtracker.localtimetable.domain.model.Departure
import com.ukrailtracker.localtimetable.domain.model.DepartureBoard
import com.ukrailtracker.localtimetable.domain.model.JourneyOption
import com.ukrailtracker.localtimetable.domain.model.ServiceDetail
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import com.ukrailtracker.localtimetable.domain.model.TrainStatus
import com.ukrailtracker.localtimetable.domain.service.ServiceDetailProjector

object McaBoardMappers {

    fun toDepartureBoard(
        answer: BoardAnswer,
        stationName: String,
        fetchedAtEpochMs: Long,
        numRows: Int = 10,
        stationNameResolver: (String) -> String = { it },
    ): DepartureBoard {
        val projected = StationBoardProjector.project(answer, limit = numRows.coerceIn(1, 50))
        return DepartureBoard(
            crsCode = projected.crs,
            stationName = stationName.ifBlank { projected.crs },
            generatedAtEpochMs = fetchedAtEpochMs,
            fetchedAtEpochMs = fetchedAtEpochMs,
            departures = projected.rows.map { row ->
                Departure(
                    destination = stationNameResolver(row.destinationCrs),
                    destinationCrs = row.destinationCrs,
                    scheduledTimeLabel = row.scheduledTimeLabel,
                    expectedLabel = row.expectedLabel,
                    platform = row.platform,
                    operatorName = row.operatorName,
                    status = row.status.toTrainStatus(row.cancellationLabel),
                    delayMinutes = row.delayMinutes,
                    serviceId = row.serviceGuid,
                    isArrival = false,
                    callingPoints = emptyList(),
                )
            },
            fromCache = false,
        )
    }

    fun toJourneyOption(
        detail: ServiceDetail,
        originCrs: String,
        destinationCrs: String,
        destinationNameFallback: String,
        stationNameResolver: (String) -> String = { it },
    ): JourneyOption {
        val from = originCrs.trim().uppercase()
        val to = destinationCrs.trim().uppercase()
        val projected = ServiceDetailProjector.project(
            detail = detail,
            destinationNameFallback = destinationNameFallback,
            stationNameResolver = stationNameResolver,
            fromCrs = from.takeIf { it.isNotEmpty() },
            toCrs = to.takeIf { it.isNotEmpty() },
        )
        val destName = destinationNameFallback.ifBlank {
            stationNameResolver(projected.destinationCrs)
        }
        return JourneyOption(
            serviceId = projected.serviceGuid,
            originCrs = from.ifBlank { projected.originCrs },
            destinationCrs = to.ifBlank { projected.destinationCrs },
            destinationName = destName,
            scheduledDepartureLabel = projected.scheduledDepartureLabel,
            expectedDepartureLabel = projected.expectedDepartureLabel,
            scheduledArrivalLabel = projected.scheduledArrivalLabel,
            expectedArrivalLabel = projected.expectedArrivalLabel,
            platform = projected.platform,
            operatorName = projected.operatorName,
            status = projected.status.toTrainStatus(null),
            delayMinutes = projected.delayMinutes,
            callingPoints = projected.callingPoints.map {
                CallingPoint(
                    locationName = it.locationName,
                    crs = it.crs,
                    scheduledTimeLabel = it.scheduledTimeLabel,
                    expectedLabel = it.expectedLabel,
                    isCancelled = it.isCancelled,
                    actualTimeLabel = it.actualTimeLabel,
                )
            },
            isCancelled = projected.isCancelled,
        )
    }

    private fun StatusLabel.toTrainStatus(cancellationLabel: String?): TrainStatus = when (this) {
        StatusLabel.Cancelled, StatusLabel.Deactivated -> TrainStatus.Cancelled
        StatusLabel.Delayed -> TrainStatus.Delayed
        StatusLabel.OnTime -> {
            if (!cancellationLabel.isNullOrBlank()) TrainStatus.Cancelled else TrainStatus.OnTime
        }
    }
}
