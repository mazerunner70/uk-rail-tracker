package com.ukrailtracker.localtimetable.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
data class LoadProgressDto(
    val state: String,
    val howFar: String? = null,
    val sentence: String = "",
    val timetableDate: String? = null,
)

@Serializable
data class FailureBodyDto(
    val reason: String,
)

@Serializable
data class NetworkStopDto(
    val crs: String? = null,
    val arr: String? = null,
    val dep: String? = null,
    val platform: String? = null,
    val platformSuppressed: Boolean = false,
    val trainLength: Int? = null,
)

@Serializable
data class NetworkTrainDto(
    val serviceGuid: String,
    val originCrs: String? = null,
    val destCrs: String? = null,
    val reachedCrs: String? = null,
    val nextCrs: String? = null,
    val scheduledTime: String? = null,
    val problem: Boolean = false,
    val statusLabel: String? = null,
    val delayMinutes: Int? = null,
    val stops: List<NetworkStopDto> = emptyList(),
    val eventTags: List<String> = emptyList(),
)

@Serializable
data class RemovedTrainDto(
    val serviceGuid: String,
    val trainUid: String,
    val eventTags: List<String> = emptyList(),
)

@Serializable
data class NetworkAnswerDto(
    val calendarDate: String,
    val trains: List<NetworkTrainDto> = emptyList(),
    val generation: String,
    val revision: Long,
    val full: Boolean,
    val removed: List<RemovedTrainDto> = emptyList(),
)

@Serializable
data class StationLayoutDto(
    val crs: String,
    val x: Double,
    val y: Double,
    val rank: Int,
    val lane: Int,
)

@Serializable
data class CorridorPointDto(
    val x: Double,
    val y: Double,
)

@Serializable
data class CorridorLayoutDto(
    val from: String,
    val to: String,
    val via: List<String> = emptyList(),
    val points: List<CorridorPointDto> = emptyList(),
    val color: String,
)

@Serializable
data class SchematicLineDto(
    val id: String,
    val stations: List<String> = emptyList(),
)

@Serializable
data class NetworkDiagramDto(
    val loadDay: String,
    val hdSequence: String,
    val stations: List<StationLayoutDto> = emptyList(),
    val corridors: List<CorridorLayoutDto> = emptyList(),
    val lines: List<SchematicLineDto> = emptyList(),
    val width: Double,
    val height: Double,
)

@Serializable
data class PairTrainDto(
    val serviceGuid: String? = null,
    val trainUid: String? = null,
    val cancellationLabel: String? = null,
    val status: String,
    val reachedCrs: String? = null,
    val nextCrs: String? = null,
    val issue: Boolean = false,
)

@Serializable
data class StationPairAnswerDto(
    val calendarDate: String,
    val earlierCrs: String,
    val laterCrs: String,
    val trains: List<PairTrainDto> = emptyList(),
)

@Serializable
data class BoardStopTimesDto(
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

@Serializable
data class NextCallDto(
    val crs: String,
    val time: String? = null,
)

@Serializable
data class BoardTrainDto(
    val serviceGuid: String? = null,
    val trainUid: String? = null,
    val originCrs: String,
    val destCrs: String,
    val statusLabel: String,
    val problem: Boolean = false,
    val delayMinutes: Int? = null,
    val reachedCrs: String? = null,
    val nextCrs: String? = null,
    val boardTime: String? = null,
    val board: BoardStopTimesDto,
    val eventTags: List<String> = emptyList(),
    val cancellationLabel: String? = null,
    val runDate: String? = null,
    val callIndex: Int = 0,
    val nextCalls: List<NextCallDto> = emptyList(),
)

@Serializable
data class BoardAnswerDto(
    val calendarDate: String,
    val crs: String,
    val toCrs: String? = null,
    val trains: List<BoardTrainDto> = emptyList(),
    val serviceDate: String? = null,
    val cutover: String? = null,
    val hasMoreBefore: Boolean = false,
    val hasMoreAfter: Boolean = false,
    val earlierCount: Int = 0,
    val appliedLimit: Int = 200,
    val ceilingCut: Boolean = false,
)

@Serializable
data class ServiceDetailStopDto(
    val crs: String? = null,
    val publicArr: String? = null,
    val publicDep: String? = null,
    val forecastArr: String? = null,
    val forecastDep: String? = null,
    val platform: String? = null,
    val platformSuppressed: Boolean = false,
    val trainLength: Int? = null,
)

@Serializable
data class ServiceUpdateRowDto(
    val id: Long,
    val updateType: String,
    val eventTags: List<String> = emptyList(),
    val appliedAt: String,
)

@Serializable
data class ServiceDetailDto(
    val serviceGuid: String,
    val originCrs: String,
    val destCrs: String,
    val reachedCrs: String? = null,
    val nextCrs: String? = null,
    val scheduledTime: String? = null,
    val problem: Boolean = false,
    val statusLabel: String,
    val delayMinutes: Int? = null,
    val trainLength: Int? = null,
    val stops: List<ServiceDetailStopDto> = emptyList(),
    val updates: List<ServiceUpdateRowDto> = emptyList(),
    val eventTags: List<String> = emptyList(),
)

@Serializable
data class PairRequestDto(
    val earlierCrs: String,
    val laterCrs: String,
)
