package com.ukrailtracker.localtimetable.domain.time

import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

interface ServiceDayClock {
    fun now(): ZonedDateTime
    fun serviceDate(cutover: String): String
    fun serviceDayKey(hhmm: String, cutover: String): Int
    fun windowKey(hhmm: String, cutover: String, end: Boolean): Int
    fun effectiveKey(scheduledHhmm: String, expectedHhmm: String?, cutover: String): Int
    fun nowKey(cutover: String): Int
}

class LondonServiceDayClock(
    private val clock: () -> ZonedDateTime = { ZonedDateTime.now(LONDON) },
) : ServiceDayClock {

    override fun now(): ZonedDateTime = clock().withZoneSameInstant(LONDON)

    override fun serviceDate(cutover: String): String {
        val londonNow = now()
        val cutoverHhmm = validCutover(cutover)
        val nowHhmm = "%02d%02d".format(londonNow.hour, londonNow.minute)
        val date = if (minutesOf(nowHhmm)!! < minutesOf(cutoverHhmm)!!) {
            londonNow.toLocalDate().minusDays(1)
        } else {
            londonNow.toLocalDate()
        }
        return date.format(SERVICE_DATE)
    }

    override fun serviceDayKey(hhmm: String, cutover: String): Int {
        val minutes = minutesOf(hhmm) ?: error("invalid HHMM: $hhmm")
        val cutoverMinutes = minutesOf(validCutover(cutover))!!
        val key = minutes - cutoverMinutes
        return if (key < 0) key + MINUTES_PER_DAY else key
    }

    override fun windowKey(hhmm: String, cutover: String, end: Boolean): Int {
        val cutoverHhmm = validCutover(cutover)
        if (end && hhmm == cutoverHhmm) return MINUTES_PER_DAY
        return serviceDayKey(hhmm, cutoverHhmm)
    }

    override fun effectiveKey(scheduledHhmm: String, expectedHhmm: String?, cutover: String): Int {
        val delay = delayAtCall(scheduledHhmm, expectedHhmm)
        return serviceDayKey(scheduledHhmm, cutover) + delay
    }

    override fun nowKey(cutover: String): Int {
        val londonNow = now()
        val hhmm = "%02d%02d".format(londonNow.hour, londonNow.minute)
        return serviceDayKey(hhmm, cutover)
    }

    companion object {
        val LONDON: ZoneId = ZoneId.of("Europe/London")
        const val DEFAULT_CUTOVER = "0400"
        const val MINUTES_PER_DAY = 1440
        private val SERVICE_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyMMdd")
        private val HHMM = Regex("^([01][0-9]|2[0-3])[0-5][0-9]$")

        fun validCutover(cutover: String?): String {
            val value = cutover?.trim().orEmpty()
            return if (HHMM.matches(value)) value else DEFAULT_CUTOVER
        }

        fun minutesOf(hhmm: String?): Int? {
            if (hhmm == null || !HHMM.matches(hhmm)) return null
            return hhmm.take(2).toInt() * 60 + hhmm.drop(2).toInt()
        }

        fun delayAtCall(scheduledHhmm: String, expectedHhmm: String?): Int {
            if (expectedHhmm.isNullOrBlank()) return 0
            val scheduled = minutesOf(scheduledHhmm) ?: return 0
            val expected = minutesOf(expectedHhmm) ?: return 0
            var delta = expected - scheduled
            if (delta > MINUTES_PER_DAY / 2) delta -= MINUTES_PER_DAY
            if (delta < -(MINUTES_PER_DAY / 2)) delta += MINUTES_PER_DAY
            return if (delta < 1) 0 else delta
        }

        fun isUpcoming(effectiveKey: Int, nowKey: Int): Boolean = effectiveKey >= nowKey
    }
}
