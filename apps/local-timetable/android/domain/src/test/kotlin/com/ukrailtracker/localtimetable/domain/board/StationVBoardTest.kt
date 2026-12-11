package com.ukrailtracker.localtimetable.domain.board

import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardStopTimes
import com.ukrailtracker.localtimetable.domain.model.BoardTrain
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import com.ukrailtracker.localtimetable.domain.route.RouteTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StationVBoardTest {

    @Test
    fun boardClockLabel_formatsHhmm() {
        assertEquals("17:45", boardClockLabel("1745"))
        assertEquals("17:45", boardClockLabel("17:45"))
        assertEquals("—", boardClockLabel(null))
    }

    @Test
    fun project_upcomingDepartures() {
        val rows = projectStationVBoard(
            answer(
                listOf(
                    train(
                        serviceGuid = "a",
                        originCrs = "EUS",
                        destCrs = "MKC",
                        board = stop(publicDep = "1800", platform = "2"),
                    ),
                    train(
                        serviceGuid = "b",
                        originCrs = "TRI",
                        destCrs = "EUS",
                        board = stop(publicDep = "1810", forecastDep = "1812", platform = "1"),
                    ),
                    train(
                        serviceGuid = "past",
                        originCrs = "EUS",
                        destCrs = "BHM",
                        board = stop(publicDep = "1700"),
                    ),
                ),
            ),
            BoardMode.Departures,
            "1755",
        )
        assertEquals(2, rows.size)
        assertEquals("MKC", rows[0].placeCrs)
        assertEquals("18:00", rows[0].scheduledTimeLabel)
        assertEquals("On time", rows[0].expectedLabel)
        assertEquals("2", rows[0].platform)
        assertEquals("18:12", rows[1].expectedLabel)
    }

    @Test
    fun project_arrivalsUseOriginAndArrTimes() {
        val rows = projectStationVBoard(
            answer(
                listOf(
                    train(
                        originCrs = "EUS",
                        destCrs = "MKC",
                        board = stop(publicArr = "1805", publicDep = "1807"),
                    ),
                ),
            ),
            BoardMode.Arrivals,
            "1800",
        )
        assertEquals(1, rows.size)
        assertEquals("EUS", rows[0].placeCrs)
        assertEquals("18:05", rows[0].scheduledTimeLabel)
        assertEquals("On time", rows[0].expectedLabel)
    }

    @Test
    fun project_capsAtRowLimit() {
        val trains = (0 until 8).map { i ->
            train(
                serviceGuid = "g$i",
                originCrs = "EUS",
                destCrs = "MKC",
                board = stop(publicDep = "18${i.toString().padStart(2, '0')}"),
            )
        }
        val rows = projectStationVBoard(answer(trains), BoardMode.Departures, "1750")
        assertEquals(VBOARD_ROW_LIMIT, rows.size)
        assertEquals("18:00", rows[0].scheduledTimeLabel)
        assertEquals("18:03", rows[3].scheduledTimeLabel)
    }

    @Test
    fun project_cancelledExpected() {
        val rows = projectStationVBoard(
            answer(
                listOf(
                    train(
                        originCrs = "EUS",
                        destCrs = "MKC",
                        statusLabel = StatusLabel.Cancelled,
                        problem = true,
                        board = stop(publicDep = "1815"),
                    ),
                ),
            ),
            BoardMode.Departures,
            "1800",
        )
        assertEquals("Cancelled", rows[0].expectedLabel)
    }

    @Test
    fun project_suppressesPlatform() {
        val rows = projectStationVBoard(
            answer(
                listOf(
                    train(
                        originCrs = "EUS",
                        destCrs = "MKC",
                        board = stop(publicDep = "1815", platform = "4", platformSuppressed = true),
                    ),
                ),
            ),
            BoardMode.Departures,
            "1800",
        )
        assertNull(rows[0].platform)
    }

    @Test
    fun isUpcomingHhmm_wrapsOvernight() {
        assertTrue(isUpcomingHhmm("0010", "2350"))
        assertFalse(isUpcomingHhmm("2340", "2350"))
    }

    @Test
    fun boardCrsForTrack_prefersStationThenNextThenReached() {
        assertEquals(
            "APS",
            boardCrsForTrack(RouteTrack.Station(crs = "aps", lastWindowKey = null)),
        )
        assertEquals(
            "WFJ",
            boardCrsForTrack(
                RouteTrack.Train(serviceGuid = "g", lastWindowKey = null),
                nextCrs = "WFJ",
                reachedCrs = "APS",
            ),
        )
        assertEquals(
            "APS",
            boardCrsForTrack(
                RouteTrack.Train(serviceGuid = "g", lastWindowKey = null),
                nextCrs = null,
                reachedCrs = "APS",
            ),
        )
        assertNull(
            boardCrsForTrack(RouteTrack.Train(serviceGuid = "g", lastWindowKey = null)),
        )
    }

    private fun stop(
        publicArr: String? = null,
        publicDep: String? = null,
        forecastArr: String? = null,
        forecastDep: String? = null,
        arr: String? = null,
        dep: String? = null,
        platform: String? = null,
        platformSuppressed: Boolean = false,
    ) = BoardStopTimes(
        publicArr = publicArr,
        publicDep = publicDep,
        forecastArr = forecastArr,
        forecastDep = forecastDep,
        arr = arr,
        dep = dep,
        platform = platform,
        platformSuppressed = platformSuppressed,
    )

    private fun train(
        serviceGuid: String? = "g1",
        originCrs: String,
        destCrs: String,
        statusLabel: StatusLabel = StatusLabel.OnTime,
        problem: Boolean = false,
        board: BoardStopTimes = stop(),
    ) = BoardTrain(
        serviceGuid = serviceGuid,
        originCrs = originCrs,
        destCrs = destCrs,
        statusLabel = statusLabel,
        problem = problem,
        board = board,
    )

    private fun answer(trains: List<BoardTrain>) = BoardAnswer(
        calendarDate = "261128",
        crs = "APS",
        trains = trains,
    )
}
