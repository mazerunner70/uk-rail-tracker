package com.ukrailtracker.localtimetable.data.remote

import com.ukrailtracker.localtimetable.domain.AskResult
import com.ukrailtracker.localtimetable.domain.model.ServiceDetail
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import com.ukrailtracker.localtimetable.domain.time.ServiceDayClock
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val RUN_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyMMdd")
private val NIGHT_ENDS: LocalTime = LocalTime.of(4, 0)

/**
 * Details of a service for the day it is running now. One schedule runs on many days, and without a
 * date the server mixes them: a train that finished yesterday reads as deactivated today.
 *
 * The run date is the day the train sets off, so in the small hours a train that crosses midnight
 * is yesterday's.
 */
suspend fun LocalTimetableApiClient.getCurrentService(
    serviceGuid: String,
    clock: ServiceDayClock = LondonServiceDayClock(),
): AskResult<ServiceDetail> {
    val now = clock.now()
    val today = getService(serviceGuid, now.format(RUN_DATE))
    if (!now.toLocalTime().isBefore(NIGHT_ENDS)) return today
    if (today !is AskResult.Ok || !today.data.crossesMidnight()) return today
    return getService(serviceGuid, now.minusDays(1).format(RUN_DATE))
}

private fun ServiceDetail.crossesMidnight(): Boolean {
    // 0000 means "no public time" here, not midnight.
    val times = stops.mapNotNull { stop ->
        listOf(stop.publicDep, stop.publicArr)
            .firstOrNull { it != "0000" && LondonServiceDayClock.minutesOf(it) != null }
            ?.let { LondonServiceDayClock.minutesOf(it) }
    }
    return times.size > 1 && times.first() > times.last()
}
