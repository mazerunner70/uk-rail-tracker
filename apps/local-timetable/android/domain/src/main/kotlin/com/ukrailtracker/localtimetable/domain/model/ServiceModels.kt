package com.ukrailtracker.localtimetable.domain.model

data class ServiceDetailStop(
    val crs: String? = null,
    val publicArr: String? = null,
    val publicDep: String? = null,
    val forecastArr: String? = null,
    val forecastDep: String? = null,
    val platform: String? = null,
    val platformSuppressed: Boolean = false,
    val trainLength: Int? = null,
)

data class ServiceUpdateRow(
    val id: Long,
    val updateType: String,
    val eventTags: List<EventTag> = emptyList(),
    val appliedAt: String,
)

data class ServiceDetail(
    val serviceGuid: String,
    val originCrs: String,
    val destCrs: String,
    val reachedCrs: String? = null,
    val nextCrs: String? = null,
    val scheduledTime: String? = null,
    val problem: Boolean,
    val statusLabel: StatusLabel,
    val delayMinutes: Int? = null,
    val trainLength: Int? = null,
    val stops: List<ServiceDetailStop> = emptyList(),
    val updates: List<ServiceUpdateRow> = emptyList(),
    val eventTags: List<EventTag> = emptyList(),
)
