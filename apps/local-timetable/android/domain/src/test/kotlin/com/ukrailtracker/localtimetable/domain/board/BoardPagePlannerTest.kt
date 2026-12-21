package com.ukrailtracker.localtimetable.domain.board

import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardStopTimes
import com.ukrailtracker.localtimetable.domain.model.BoardTrain
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import com.ukrailtracker.localtimetable.domain.session.BoardFilter
import com.ukrailtracker.localtimetable.domain.session.PlanPurpose
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardPagePlannerTest {

    private val now = ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, LondonServiceDayClock.LONDON)

    @Test
    fun firstPageUsesAfterNowAndLimitTen() {
        val request = BoardPagePlanner.plan(input()).single()
        assertEquals("0900", request.after)
        assertEquals(10, request.limit)
        assertNull(request.before)
        assertNull(request.toCrs)
        assertEquals(BoardMode.Departures, request.mode)
    }

    @Test
    fun showMoreRaisesLimitToTwenty() {
        val request = BoardPagePlanner.plan(input(pageCount = 2)).single()
        assertEquals(20, request.limit)
        assertEquals("0900", request.after)
    }

    @Test
    fun nextSixtyKeepsNowPlusSixtyAndDropsNowPlusSixtyOne() {
        val request = BoardPagePlanner.plan(input(filter = BoardFilter.Next60)).single()
        assertEquals("0900", request.after)
        assertEquals("1001", request.before)
        assertNull(request.limit)
        val nowPlus60 = BoardPagePlanner.plusMinutes("0900", 60)
        val nowPlus61 = BoardPagePlanner.plusMinutes("0900", 61)
        assertEquals("1000", nowPlus60)
        assertEquals("1001", nowPlus61)
        assertTrue(nowPlus60 < request.before!!)
        assertEquals(nowPlus61, request.before)
    }

    @Test
    fun cutoverCapsNextSixty() {
        val at0330 = ZonedDateTime.of(2026, 12, 14, 3, 30, 0, 0, LondonServiceDayClock.LONDON)
        val request = BoardPagePlanner.plan(input(now = at0330, filter = BoardFilter.Next60)).single()
        assertEquals("0330", request.after)
        assertEquals("0400", request.before)
    }

    @Test
    fun stripWindowIsNowMinusSixtyUntilNow() {
        val request = BoardPagePlanner.plan(
            input(stripPageCount = 1, purpose = PlanPurpose.Strip),
        ).single()
        assertEquals("0800", request.after)
        assertEquals("0900", request.before)
        assertNull(request.limit)
    }

    @Test
    fun secondStripPageWidensTheSameRequest() {
        val request = BoardPagePlanner.plan(
            input(stripPageCount = 2, purpose = PlanPurpose.Strip),
        ).single()
        assertEquals("0700", request.after)
        assertEquals("0900", request.before)
    }

    @Test
    fun towardStarUsesAtMostFiveFavouritesAndExcludesThisStation() {
        val requests = BoardPagePlanner.plan(
            input(
                filter = BoardFilter.TowardStar,
                orderedFavourites = listOf("BHM", "WVH", "COV", "SOL", "CRE", "EUS", "MAN"),
            ),
        )
        assertEquals(5, requests.size)
        assertEquals(listOf("WVH", "COV", "SOL", "CRE", "EUS"), requests.map { it.toCrs })
        assertTrue(requests.none { it.toCrs == "BHM" })
        requests.forEach { request ->
            assertEquals(10, request.limit)
            assertEquals("0900", request.after)
        }
    }

    @Test
    fun mergeDeDuplicatesAndDrawsTheFirstTenOfTheUnion() {
        val first = answer(trains = trains("g1" to "1000", "g2" to "1010", "g3" to "1020"))
        val second = answer(trains = trains("g2" to "1010", "g4" to "1030", "g5" to "1040"))
        val merged = BoardPagePlanner.merge(listOf(first, second), requestedLimit = 10, pageCount = 1, strip = false)
        val keys = merged.answer.trains.map { "${it.serviceGuid}:0" }
        assertEquals(listOf("g1:0", "g2:0", "g3:0", "g4:0", "g5:0"), keys)
        assertEquals(5, merged.answer.trains.size)
        val many = (1..12).map { index -> "g$index" to "10${index.toString().padStart(2, '0')}" }
        val drawn = BoardPagePlanner.merge(
            listOf(answer(trains = trains(*many.toTypedArray()), hasMoreAfter = true)),
            requestedLimit = 10,
            pageCount = 1,
            strip = false,
        )
        assertEquals(10, drawn.answer.trains.size)
        assertTrue(drawn.showMore)
    }

    @Test
    fun ceilingCutHidesShowMore() {
        val cut = answer(
            trains = trains("g1" to "1000"),
            ceilingCut = true,
            appliedLimit = 10,
            hasMoreAfter = true,
        )
        val merged = BoardPagePlanner.merge(listOf(cut), requestedLimit = 10, pageCount = 1, strip = false)
        assertTrue(merged.ceilingCut)
        assertFalse(merged.showMore)
        assertEquals(BoardPagePlanner.CEILING_NOTE, merged.ceilingNote)
    }

    @Test
    fun requestCapIsFivePerWindowAndTenWithTheStrip() {
        val upcoming = BoardPagePlanner.plan(
            input(
                filter = BoardFilter.TowardStar,
                orderedFavourites = listOf("WVH", "COV", "SOL", "CRE", "EUS", "MAN"),
            ),
        )
        assertEquals(5, upcoming.size)
        val withStrip = BoardPagePlanner.plan(
            input(
                filter = BoardFilter.TowardStar,
                orderedFavourites = listOf("WVH", "COV", "SOL", "CRE", "EUS", "MAN"),
                stripPageCount = 1,
                purpose = PlanPurpose.Both,
            ),
        )
        assertEquals(10, withStrip.size)
        assertTrue(withStrip.take(5).all { it.before == null })
        assertTrue(withStrip.drop(5).all { it.before == "0900" })
    }

    @Test
    fun fixtureNextSixtyAndMidnightWindowsMatchTheSharedCases() {
        val next60 = loadCase("next-60-min-2350-client")
        val now2350 = clockAt(next60.getJSONObject("now").getString("date"), next60.getJSONObject("now").getString("time"))
        val request = BoardPagePlanner.plan(
            input(crs = "SOL", now = now2350, filter = BoardFilter.Next60, cutover = next60.getString("cutover")),
        ).single()
        val expected = next60.getJSONArray("requests").getJSONObject(0)
        assertEquals(expected.getString("after"), request.after)
        assertEquals(expected.getString("before"), request.before)
        assertEquals("2350", request.after)
        assertEquals("0051", request.before)

        val serviceDay = loadCase("service-day-0330-client")
        val now0330 = clockAt(
            serviceDay.getJSONObject("now").getString("date"),
            serviceDay.getJSONObject("now").getString("time"),
        )
        val strip = BoardPagePlanner.plan(
            input(
                crs = "SOL",
                now = now0330,
                stripPageCount = 1,
                purpose = PlanPurpose.Strip,
                cutover = serviceDay.getString("cutover"),
            ),
        ).single()
        assertEquals("0230", strip.after)
        assertEquals("0330", strip.before)
    }

    @Test
    fun fixtureStrictModeAndClockChangeCasesKeepPlannerOnWallClock() {
        listOf(
            "strict-modes-client",
            "midnight-order-client",
            "clock-change-spring-client",
            "clock-change-autumn-client",
            "past-cancelled-row-client",
        ).forEach { id ->
            val case = loadCase(id)
            val nowCase = clockAt(case.getJSONObject("now").getString("date"), case.getJSONObject("now").getString("time"))
            val request = BoardPagePlanner.plan(
                input(crs = case.getJSONArray("requests").getJSONObject(0).getString("crs"), now = nowCase),
            ).single()
            assertEquals(BoardPagePlanner.hhmm(nowCase), request.after)
            assertEquals(10, request.limit)
        }
    }

    private fun input(
        crs: String = "BHM",
        mode: BoardMode = BoardMode.Departures,
        filter: BoardFilter = BoardFilter.All,
        pageCount: Int = 1,
        stripPageCount: Int = 0,
        orderedFavourites: List<String> = emptyList(),
        now: ZonedDateTime = this.now,
        cutover: String = "0400",
        purpose: PlanPurpose = PlanPurpose.Upcoming,
        callingAtCrs: String? = null,
    ) = PlannerInput(
        crs = crs,
        mode = mode,
        filter = filter,
        callingAtCrs = callingAtCrs,
        pageCount = pageCount,
        stripPageCount = stripPageCount,
        orderedFavourites = orderedFavourites,
        now = now,
        cutover = cutover,
        purpose = purpose,
    )

    private fun trains(vararg pairs: Pair<String, String>): List<BoardTrain> =
        pairs.map { (guid, dep) ->
            BoardTrain(
                serviceGuid = guid,
                originCrs = "BHM",
                destCrs = "WVH",
                statusLabel = StatusLabel.OnTime,
                problem = false,
                board = BoardStopTimes(publicDep = dep, forecastDep = dep),
            )
        }

    private fun answer(
        trains: List<BoardTrain>,
        hasMoreAfter: Boolean = false,
        ceilingCut: Boolean = false,
        appliedLimit: Int = 200,
    ) = BoardAnswer(
        calendarDate = "261214",
        crs = "BHM",
        trains = trains,
        hasMoreAfter = hasMoreAfter,
        ceilingCut = ceilingCut,
        appliedLimit = appliedLimit,
    )

    private fun loadCase(id: String): JSONObject {
        val roots = listOf(
            File("../contract/board/cases/$id.json"),
            File("apps/local-timetable/contract/board/cases/$id.json"),
            File("../../contract/board/cases/$id.json"),
        )
        val file = roots.first { it.isFile }
        return JSONObject(file.readText())
    }

    private fun clockAt(yymmdd: String, hhmm: String): ZonedDateTime {
        val year = 2000 + yymmdd.take(2).toInt()
        val month = yymmdd.drop(2).take(2).toInt()
        val day = yymmdd.drop(4).take(2).toInt()
        return ZonedDateTime.of(
            LocalDate.of(year, month, day),
            LocalTime.of(hhmm.take(2).toInt(), hhmm.drop(2).toInt()),
            LondonServiceDayClock.LONDON,
        )
    }
}
