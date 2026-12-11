package com.ukrailtracker.localtimetable.domain.model

data class BoardStopTimes(
    val publicArr: String? = null,
    val publicDep: String? = null,
    val forecastArr: String? = null,
    val forecastDep: String? = null,
    val arr: String? = null,
    val dep: String? = null,
    val platform: String? = null,
    val platformSuppressed: Boolean = false,
    val trainLength: Int? = null,
)

data class BoardTrain(
    val serviceGuid: String?,
    val trainUid: String? = null,
    val originCrs: String,
    val destCrs: String,
    val statusLabel: StatusLabel,
    val problem: Boolean,
    val delayMinutes: Int? = null,
    val reachedCrs: String? = null,
    val nextCrs: String? = null,
    val boardTime: String? = null,
    val board: BoardStopTimes,
    val eventTags: List<EventTag> = emptyList(),
    val cancellationLabel: String? = null,
)

data class BoardAnswer(
    val calendarDate: String,
    val crs: String,
    val toCrs: String? = null,
    val trains: List<BoardTrain>,
)
