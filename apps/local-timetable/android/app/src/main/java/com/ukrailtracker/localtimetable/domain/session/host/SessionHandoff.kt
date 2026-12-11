package com.ukrailtracker.localtimetable.domain.session.host

import com.ukrailtracker.localtimetable.domain.model.JourneyOption
import com.ukrailtracker.localtimetable.domain.usecase.BoardingServiceSnapshot
import com.ukrailtracker.localtimetable.domain.usecase.RouteStation
import com.ukrailtracker.localtimetable.ui.home.CommuteAuxState

/**
 * Immutable bag passed [SessionHost.onExit] → [SessionHost.onEntry].
 * Grows only when a host needs to hand something to the next type.
 */
data class SessionHandoff(
    val aux: CommuteAuxState = CommuteAuxState(),
    val cachedBoardingServices: List<BoardingServiceSnapshot> = emptyList(),
    val latestOnTrainOption: JourneyOption? = null,
    val routeStations: List<RouteStation> = emptyList(),
    val permissionGranted: Boolean = false,
    val lastLoadedOriginCrs: String? = null,
    val platformNotified: Boolean = false,
    val onTrainServiceStarted: Boolean = false,
)
