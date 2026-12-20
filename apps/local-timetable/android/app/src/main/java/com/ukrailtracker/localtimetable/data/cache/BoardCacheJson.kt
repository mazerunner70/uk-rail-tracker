package com.ukrailtracker.localtimetable.data.cache

import com.ukrailtracker.localtimetable.data.remote.dto.BoardAnswerDto
import com.ukrailtracker.localtimetable.data.remote.dto.BoardStopTimesDto
import com.ukrailtracker.localtimetable.data.remote.dto.BoardTrainDto
import com.ukrailtracker.localtimetable.data.remote.dto.NextCallDto
import com.ukrailtracker.localtimetable.data.remote.mapper.toDomain
import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardStopTimes
import com.ukrailtracker.localtimetable.domain.model.BoardTrain
import com.ukrailtracker.localtimetable.domain.model.NextCall
import com.ukrailtracker.localtimetable.domain.session.BoardCacheEntry
import java.time.ZonedDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class BoardCacheFileDto(
    val formatVersion: Int,
    val crs: String,
    val serviceDate: String,
    val cutover: String,
    val fetchedAt: String,
    val lastOpenedAt: String,
    val answer: BoardAnswerDto,
)

internal object BoardCacheJson {
    val json: Json = Json {
        ignoreUnknownKeys = false
        encodeDefaults = true
        explicitNulls = false
    }

    val topLevelKeys: Set<String> = setOf(
        "formatVersion",
        "crs",
        "serviceDate",
        "cutover",
        "fetchedAt",
        "lastOpenedAt",
        "answer",
    )

    fun encode(entry: BoardCacheEntry): String = json.encodeToString(
        BoardCacheFileDto.serializer(),
        BoardCacheFileDto(
            formatVersion = entry.formatVersion,
            crs = entry.crs,
            serviceDate = entry.serviceDate,
            cutover = entry.cutover,
            fetchedAt = entry.fetchedAt.toString(),
            lastOpenedAt = entry.lastOpenedAt.toString(),
            answer = entry.answer.toDto(),
        ),
    )

    fun decode(text: String): BoardCacheEntry {
        val dto = json.decodeFromString(BoardCacheFileDto.serializer(), text)
        return BoardCacheEntry(
            formatVersion = dto.formatVersion,
            crs = dto.crs,
            serviceDate = dto.serviceDate,
            cutover = dto.cutover,
            fetchedAt = ZonedDateTime.parse(dto.fetchedAt),
            lastOpenedAt = ZonedDateTime.parse(dto.lastOpenedAt),
            answer = dto.answer.toDomain(),
        )
    }
}

internal fun BoardAnswer.toDto(): BoardAnswerDto = BoardAnswerDto(
    calendarDate = calendarDate,
    crs = crs,
    toCrs = toCrs,
    trains = trains.map { it.toDto() },
    serviceDate = serviceDate,
    cutover = cutover,
    hasMoreBefore = hasMoreBefore,
    hasMoreAfter = hasMoreAfter,
    earlierCount = earlierCount,
    appliedLimit = appliedLimit,
    ceilingCut = ceilingCut,
)

private fun BoardTrain.toDto(): BoardTrainDto = BoardTrainDto(
    serviceGuid = serviceGuid,
    trainUid = trainUid.ifBlank { null },
    originCrs = originCrs,
    destCrs = destCrs,
    statusLabel = statusLabel.wire,
    problem = problem,
    delayMinutes = delayMinutes,
    reachedCrs = reachedCrs,
    nextCrs = nextCrs,
    boardTime = boardTime,
    board = board.toDto(),
    eventTags = eventTags.map { it.wire },
    cancellationLabel = cancellationLabel,
    runDate = runDate.ifBlank { null },
    callIndex = callIndex,
    nextCalls = nextCalls.map { it.toDto() },
)

private fun BoardStopTimes.toDto(): BoardStopTimesDto = BoardStopTimesDto(
    publicArr = publicArr,
    publicDep = publicDep,
    forecastArr = forecastArr,
    forecastDep = forecastDep,
    arr = arr,
    dep = dep,
    platform = platform,
    platformSuppressed = platformSuppressed,
    trainLength = trainLength,
)

private fun NextCall.toDto(): NextCallDto = NextCallDto(
    crs = crs,
    time = time,
)
