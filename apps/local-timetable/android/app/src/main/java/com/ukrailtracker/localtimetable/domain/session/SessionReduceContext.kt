package com.ukrailtracker.localtimetable.domain.session

import com.ukrailtracker.localtimetable.domain.model.CallingPoint
import com.ukrailtracker.localtimetable.domain.usecase.BoardingConfig
import com.ukrailtracker.localtimetable.domain.usecase.BoardingServiceSnapshot
import com.ukrailtracker.localtimetable.domain.usecase.RouteStation
import com.ukrailtracker.localtimetable.domain.usecase.StationStopConfig
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Contextual data and configuration supplied during session reduction.
 */
data class SessionReduceContext(
    val boardingConfig: BoardingConfig = BoardingConfig(),
    val stationStopConfig: StationStopConfig = StationStopConfig(),
    val cachedBoardingServices: List<BoardingServiceSnapshot> = emptyList(),
    val routeStations: List<RouteStation> = emptyList(),
    val onTrainCallingPoints: List<CallingPoint> = emptyList(),
    val zoneId: ZoneId = ZoneId.systemDefault(),
    val progressNow: LocalDateTime = LocalDateTime.now(),
)
