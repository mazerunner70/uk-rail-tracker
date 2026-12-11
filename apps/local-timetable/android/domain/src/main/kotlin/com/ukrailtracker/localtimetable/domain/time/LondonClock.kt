package com.ukrailtracker.localtimetable.domain.time

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val London = ZoneId.of("Europe/London")
private val ClockFmt: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss").withZone(London)

/** Current Europe/London wall clock as `HHmm` (FE `londonHhmm`). */
fun londonHhmm(now: Instant = Instant.now()): String {
    val zdt = now.atZone(London)
    return "%02d%02d".format(zdt.hour, zdt.minute)
}

/** Europe/London wall clock as `HH:mm:ss` (FE `formatLondonClock`). */
fun londonClockLabel(now: Instant = Instant.now()): String =
    ClockFmt.format(now)
