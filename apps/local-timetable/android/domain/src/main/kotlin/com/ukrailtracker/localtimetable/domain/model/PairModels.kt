package com.ukrailtracker.localtimetable.domain.model

data class PairTrain(
    val serviceGuid: String? = null,
    val trainUid: String? = null,
    val cancellationLabel: String? = null,
    val status: String,
    val reachedCrs: String? = null,
    val nextCrs: String? = null,
    val issue: Boolean,
)

data class StationPairAnswer(
    val calendarDate: String,
    val earlierCrs: String,
    val laterCrs: String,
    val trains: List<PairTrain>,
)
