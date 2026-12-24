package com.ukrailtracker.localtimetable.data.remote.mapper

import com.ukrailtracker.localtimetable.data.remote.dto.BoardAnswerDto
import com.ukrailtracker.localtimetable.data.remote.dto.BoardStopTimesDto
import com.ukrailtracker.localtimetable.data.remote.dto.BoardTrainDto
import com.ukrailtracker.localtimetable.data.remote.dto.NextCallDto
import com.ukrailtracker.localtimetable.data.remote.dto.CorridorLayoutDto
import com.ukrailtracker.localtimetable.data.remote.dto.CorridorPointDto
import com.ukrailtracker.localtimetable.data.remote.dto.LoadProgressDto
import com.ukrailtracker.localtimetable.data.remote.dto.NetworkAnswerDto
import com.ukrailtracker.localtimetable.data.remote.dto.NetworkDiagramDto
import com.ukrailtracker.localtimetable.data.remote.dto.NetworkStopDto
import com.ukrailtracker.localtimetable.data.remote.dto.NetworkTrainDto
import com.ukrailtracker.localtimetable.data.remote.dto.PairTrainDto
import com.ukrailtracker.localtimetable.data.remote.dto.RemovedTrainDto
import com.ukrailtracker.localtimetable.data.remote.dto.SchematicLineDto
import com.ukrailtracker.localtimetable.data.remote.dto.ServiceDetailDto
import com.ukrailtracker.localtimetable.data.remote.dto.ServiceDetailStopDto
import com.ukrailtracker.localtimetable.data.remote.dto.ServiceUpdateRowDto
import com.ukrailtracker.localtimetable.data.remote.dto.StationLayoutDto
import com.ukrailtracker.localtimetable.data.remote.dto.StationPairAnswerDto
import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardStopTimes
import com.ukrailtracker.localtimetable.domain.model.BoardTrain
import com.ukrailtracker.localtimetable.domain.model.CallingPointStop
import com.ukrailtracker.localtimetable.domain.model.CallingPointsView
import com.ukrailtracker.localtimetable.domain.model.NextCall
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import com.ukrailtracker.localtimetable.domain.model.CorridorLayout
import com.ukrailtracker.localtimetable.domain.model.CorridorPoint
import com.ukrailtracker.localtimetable.domain.model.EventTag
import com.ukrailtracker.localtimetable.domain.model.LoadProgress
import com.ukrailtracker.localtimetable.domain.model.LoadState
import com.ukrailtracker.localtimetable.domain.model.NetworkAnswer
import com.ukrailtracker.localtimetable.domain.model.NetworkDiagram
import com.ukrailtracker.localtimetable.domain.model.NetworkStop
import com.ukrailtracker.localtimetable.domain.model.NetworkTrain
import com.ukrailtracker.localtimetable.domain.model.PairTrain
import com.ukrailtracker.localtimetable.domain.model.RemovedTrain
import com.ukrailtracker.localtimetable.domain.model.SchematicLine
import com.ukrailtracker.localtimetable.domain.model.ServiceDetail
import com.ukrailtracker.localtimetable.domain.model.ServiceDetailStop
import com.ukrailtracker.localtimetable.domain.model.ServiceUpdateRow
import com.ukrailtracker.localtimetable.domain.model.StationLayout
import com.ukrailtracker.localtimetable.domain.model.StationPairAnswer
import com.ukrailtracker.localtimetable.domain.model.StatusLabel

fun LoadProgressDto.toDomain(): LoadProgress = LoadProgress(
    state = LoadState.fromWire(state),
    howFar = howFar,
    sentence = sentence,
    timetableDate = timetableDate,
)

fun NetworkAnswerDto.toDomain(): NetworkAnswer = NetworkAnswer(
    calendarDate = calendarDate,
    trains = trains.map { it.toDomain() },
    generation = generation,
    revision = revision,
    full = full,
    removed = removed.map { it.toDomain() },
)

fun NetworkTrainDto.toDomain(): NetworkTrain = NetworkTrain(
    serviceGuid = serviceGuid,
    originCrs = originCrs,
    destCrs = destCrs,
    reachedCrs = reachedCrs,
    nextCrs = nextCrs,
    scheduledTime = scheduledTime,
    problem = problem,
    statusLabel = StatusLabel.fromWire(statusLabel),
    delayMinutes = delayMinutes,
    stops = stops.map { it.toDomain() },
    eventTags = EventTag.fromWireList(eventTags),
)

fun NetworkStopDto.toDomain(): NetworkStop = NetworkStop(
    crs = crs,
    arr = arr,
    dep = dep,
    platform = platform,
    platformSuppressed = platformSuppressed,
    trainLength = trainLength,
)

fun RemovedTrainDto.toDomain(): RemovedTrain = RemovedTrain(
    serviceGuid = serviceGuid,
    trainUid = trainUid,
    eventTags = EventTag.fromWireList(eventTags),
)

fun NetworkDiagramDto.toDomain(): NetworkDiagram = NetworkDiagram(
    loadDay = loadDay,
    hdSequence = hdSequence,
    stations = stations.map { it.toDomain() },
    corridors = corridors.map { it.toDomain() },
    lines = lines.map { it.toDomain() },
    width = width,
    height = height,
)

fun StationLayoutDto.toDomain(): StationLayout = StationLayout(
    crs = crs,
    x = x,
    y = y,
    rank = rank,
    lane = lane,
)

fun CorridorLayoutDto.toDomain(): CorridorLayout = CorridorLayout(
    from = from,
    to = to,
    via = via,
    points = points.map { it.toDomain() },
    color = color,
)

fun CorridorPointDto.toDomain(): CorridorPoint = CorridorPoint(x = x, y = y)

fun SchematicLineDto.toDomain(): SchematicLine = SchematicLine(
    id = id,
    stations = stations,
)

fun BoardAnswerDto.toDomain(): BoardAnswer {
    val resolvedServiceDate = serviceDate?.takeIf { it.isNotBlank() } ?: calendarDate
    return BoardAnswer(
        calendarDate = calendarDate,
        crs = crs,
        toCrs = toCrs,
        trains = trains.map { it.toDomain(resolvedServiceDate) },
        serviceDate = resolvedServiceDate,
        cutover = LondonServiceDayClock.validCutover(cutover),
        hasMoreBefore = hasMoreBefore,
        hasMoreAfter = hasMoreAfter,
        earlierCount = earlierCount,
        appliedLimit = appliedLimit,
        ceilingCut = ceilingCut,
    )
}

fun BoardTrainDto.toDomain(answerServiceDate: String = ""): BoardTrain = BoardTrain(
    serviceGuid = serviceGuid,
    trainUid = trainUid.orEmpty(),
    originCrs = originCrs,
    destCrs = destCrs,
    statusLabel = StatusLabel.fromWire(statusLabel),
    problem = problem,
    delayMinutes = delayMinutes,
    reachedCrs = reachedCrs,
    nextCrs = nextCrs,
    boardTime = boardTime,
    board = board.toDomain(),
    eventTags = EventTag.fromWireList(eventTags),
    cancellationLabel = cancellationLabel,
    runDate = runDate?.takeIf { it.isNotBlank() } ?: answerServiceDate,
    callIndex = callIndex,
    nextCalls = nextCalls.map { it.toDomain() },
)

fun NextCallDto.toDomain(): NextCall = NextCall(
    crs = crs,
    time = time,
)

fun BoardStopTimesDto.toDomain(): BoardStopTimes = BoardStopTimes(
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

fun StationPairAnswerDto.toDomain(): StationPairAnswer = StationPairAnswer(
    calendarDate = calendarDate,
    earlierCrs = earlierCrs,
    laterCrs = laterCrs,
    trains = trains.map { it.toDomain() },
)

fun PairTrainDto.toDomain(): PairTrain = PairTrain(
    serviceGuid = serviceGuid,
    trainUid = trainUid,
    cancellationLabel = cancellationLabel,
    status = status,
    reachedCrs = reachedCrs,
    nextCrs = nextCrs,
    issue = issue,
)

fun ServiceDetailDto.toDomain(): ServiceDetail = ServiceDetail(
    serviceGuid = serviceGuid,
    originCrs = originCrs,
    destCrs = destCrs,
    reachedCrs = reachedCrs,
    nextCrs = nextCrs,
    scheduledTime = scheduledTime,
    problem = problem,
    statusLabel = StatusLabel.fromWire(statusLabel),
    delayMinutes = delayMinutes,
    trainLength = trainLength,
    stops = stops.map { it.toDomain() },
    updates = updates.map { it.toDomain() },
    eventTags = EventTag.fromWireList(eventTags),
)

fun ServiceDetail.toCallingPointsView(runDate: String): CallingPointsView = CallingPointsView(
    serviceGuid = serviceGuid,
    runDate = runDate,
    stops = stops.map { stop ->
        CallingPointStop(
            crs = stop.crs,
            publicArr = stop.publicArr,
            publicDep = stop.publicDep,
            forecastArr = stop.forecastArr,
            forecastDep = stop.forecastDep,
            platform = stop.platform,
            platformSuppressed = stop.platformSuppressed,
        )
    },
)

fun ServiceDetailStopDto.toDomain(): ServiceDetailStop = ServiceDetailStop(
    crs = crs,
    publicArr = publicArr,
    publicDep = publicDep,
    forecastArr = forecastArr,
    forecastDep = forecastDep,
    platform = platform,
    platformSuppressed = platformSuppressed,
    trainLength = trainLength,
)

fun ServiceUpdateRowDto.toDomain(): ServiceUpdateRow = ServiceUpdateRow(
    id = id,
    updateType = updateType,
    eventTags = EventTag.fromWireList(eventTags),
    appliedAt = appliedAt,
)
