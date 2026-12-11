package com.ukrailtracker.localtimetable.domain.model

data class NetworkStop(
    val crs: String? = null,
    val arr: String? = null,
    val dep: String? = null,
    val platform: String? = null,
    val platformSuppressed: Boolean = false,
    val trainLength: Int? = null,
)

data class NetworkTrain(
    val serviceGuid: String,
    val originCrs: String? = null,
    val destCrs: String? = null,
    val reachedCrs: String? = null,
    val nextCrs: String? = null,
    val scheduledTime: String? = null,
    val problem: Boolean,
    val statusLabel: StatusLabel = StatusLabel.OnTime,
    val delayMinutes: Int? = null,
    val stops: List<NetworkStop> = emptyList(),
    val eventTags: List<EventTag> = emptyList(),
)

data class RemovedTrain(
    val serviceGuid: String,
    val trainUid: String,
    val eventTags: List<EventTag> = emptyList(),
)

/** Cancelled/removed row retained for pair panel (FE cancellationsHeld). */
data class CancelledTrain(
    val serviceGuid: String,
    val trainUid: String,
    val eventTags: List<EventTag> = emptyList(),
    val stops: List<NetworkStop> = emptyList(),
)

data class NetworkAnswer(
    val calendarDate: String,
    val trains: List<NetworkTrain>,
    val generation: String,
    val revision: Long,
    val full: Boolean,
    val removed: List<RemovedTrain> = emptyList(),
)
