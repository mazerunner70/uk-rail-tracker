package com.ukrailtracker.localtimetable.domain.time

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceDayClockTest {

    @Test
    fun cutover0400AndAnotherCutoverChooseTheServiceDate() = withBothZones {
        val before = clockAt("261214", "0330")
        assertEquals("261213", before.serviceDate("0400"))
        val atCutover = clockAt("261214", "0400")
        assertEquals("261214", atCutover.serviceDate("0400"))
        val other = clockAt("261214", "0329")
        assertEquals("261213", other.serviceDate("0330"))
        val otherAt = clockAt("261214", "0330")
        assertEquals("261214", otherAt.serviceDate("0330"))
        val missing = clockAt("261214", "0330")
        assertEquals("261213", missing.serviceDate("nope"))
    }

    @Test
    fun keyWrapsTimesBeforeTheCutover() = withBothZones {
        val clock = clockAt("261214", "1000")
        assertEquals(0, clock.serviceDayKey("0400", "0400"))
        assertEquals(1439, clock.serviceDayKey("0359", "0400"))
        assertEquals(1150, clock.serviceDayKey("2310", "0400"))
        assertEquals(1410, clock.nowKey("0400").let { clockAt("261214", "0330").nowKey("0400") })
    }

    @Test
    fun windowEndEqualToCutoverIs1440() = withBothZones {
        val clock = clockAt("261214", "1000")
        assertEquals(1440, clock.windowKey("0400", "0400", end = true))
        assertEquals(0, clock.windowKey("0400", "0400", end = false))
        assertEquals(clock.serviceDayKey("1855", "0400"), clock.windowKey("1855", "0400", end = true))
    }

    @Test
    fun delayWrapsTheShortWayRoundMidnight() = withBothZones {
        val clock = clockAt("261214", "1000")
        assertEquals(5, LondonServiceDayClock.delayAtCall("2358", "0003"))
        assertEquals(0, LondonServiceDayClock.delayAtCall("0002", "2359"))
        assertEquals(0, LondonServiceDayClock.delayAtCall("1000", "1000"))
        assertEquals(0, LondonServiceDayClock.delayAtCall("0005", "2358"))
        val scheduledKey = clock.serviceDayKey("2358", "0400")
        assertEquals(scheduledKey + 5, clock.effectiveKey("2358", "0003", "0400"))
    }

    @Test
    fun aRowAtExactlyNowIsUpcoming() = withBothZones {
        val clock = clockAt("261214", "0900")
        val nowKey = clock.nowKey("0400")
        val effective = clock.effectiveKey("0900", null, "0400")
        assertEquals(nowKey, effective)
        assertTrue(LondonServiceDayClock.isUpcoming(effective, nowKey))
        assertFalse(LondonServiceDayClock.isUpcoming(effective - 1, nowKey))
    }

    @Test
    fun delayed0355Expected0405StaysUpcomingAt0358() = withBothZones {
        val clock = clockAt("261215", "0358")
        val nowKey = clock.nowKey("0400")
        assertEquals(1438, nowKey)
        val effective = clock.effectiveKey("0355", "0405", "0400")
        assertEquals(1445, effective)
        assertTrue(LondonServiceDayClock.isUpcoming(effective, nowKey))
        assertEquals("261214", clock.serviceDate("0400"))
    }

    @Test
    fun injectedNowIsEuropeLondonEvenWhenJvmDefaultIsNewYork() {
        val previous = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            val clock = clockAt("261214", "0400")
            assertEquals(ZoneId.of("Europe/London"), clock.now().zone)
            assertEquals("0400", "%02d%02d".format(clock.now().hour, clock.now().minute))
            assertEquals("261214", clock.serviceDate("0400"))
        } finally {
            TimeZone.setDefault(previous)
        }
    }

    private fun withBothZones(block: () -> Unit) {
        val previous = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/London"))
            block()
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            block()
        } finally {
            TimeZone.setDefault(previous)
        }
    }

    private fun clockAt(yymmdd: String, hhmm: String): LondonServiceDayClock {
        val year = 2000 + yymmdd.take(2).toInt()
        val month = yymmdd.substring(2, 4).toInt()
        val day = yymmdd.substring(4, 6).toInt()
        val hour = hhmm.take(2).toInt()
        val minute = hhmm.drop(2).toInt()
        val now = ZonedDateTime.of(
            LocalDate.of(year, month, day),
            LocalTime.of(hour, minute),
            LondonServiceDayClock.LONDON,
        )
        return LondonServiceDayClock { now }
    }
}
