package com.ukrailtracker.localtimetable.domain.board

import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardRequest
import com.ukrailtracker.localtimetable.domain.model.BoardTrain
import com.ukrailtracker.localtimetable.domain.session.BoardFilter
import com.ukrailtracker.localtimetable.domain.session.PlanPurpose
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import com.ukrailtracker.localtimetable.domain.time.ServiceDayClock
import java.time.ZonedDateTime

data class PlannerInput(
    val crs: String,
    val mode: BoardMode,
    val filter: BoardFilter,
    val callingAtCrs: String? = null,
    val pageCount: Int = 1,
    val stripPageCount: Int = 0,
    val orderedFavourites: List<String> = emptyList(),
    val now: ZonedDateTime,
    val cutover: String = LondonServiceDayClock.DEFAULT_CUTOVER,
    val purpose: PlanPurpose = PlanPurpose.Upcoming,
)

data class MergeOutcome(
    val answer: BoardAnswer,
    val showMore: Boolean,
    val ceilingCut: Boolean,
    val ceilingNote: String?,
)

object BoardPagePlanner {
    const val PAGE_SIZE = 10
    const val MAX_FAVOURITES = 5
    const val MAX_REQUESTS_PER_WINDOW = 5
    const val MAX_REQUESTS_WITH_STRIP = 10
    const val CEILING_NOTE = "Showing the first rows"

    fun plan(input: PlannerInput): List<BoardRequest> {
        val cutover = LondonServiceDayClock.validCutover(input.cutover)
        val clock = clockAt(input.now)
        val upcoming = if (input.purpose == PlanPurpose.Strip) {
            emptyList()
        } else {
            upcomingRequests(input, clock, cutover)
        }
        val strip = if (input.purpose == PlanPurpose.Upcoming || input.stripPageCount < 1) {
            emptyList()
        } else {
            stripRequests(input, clock, cutover)
        }
        val combined = upcoming + strip
        val cap = if (strip.isNotEmpty()) MAX_REQUESTS_WITH_STRIP else MAX_REQUESTS_PER_WINDOW
        return combined.take(cap)
    }

    fun firstOtherModePage(
        crs: String,
        otherMode: BoardMode,
        now: ZonedDateTime,
    ): BoardRequest = BoardRequest(
        crs = crs.trim().uppercase(),
        mode = otherMode,
        after = hhmm(now),
        limit = PAGE_SIZE,
    )

    fun chosenFavourites(crs: String, ordered: List<String>): List<String> {
        val station = crs.trim().uppercase()
        return ordered
            .map { it.trim().uppercase() }
            .filter { it.isNotBlank() && it != station }
            .distinct()
            .take(MAX_FAVOURITES)
    }

    fun merge(
        answers: List<BoardAnswer>,
        requestedLimit: Int?,
        pageCount: Int,
        strip: Boolean,
    ): MergeOutcome {
        require(answers.isNotEmpty()) { "merge needs at least one answer" }
        val first = answers.first()
        val seen = linkedMapOf<String, BoardTrain>()
        answers.forEach { answer ->
            answer.trains.forEach { train ->
                val key = rowKey(train)
                if (key !in seen) seen[key] = train
            }
        }
        val cutover = LondonServiceDayClock.validCutover(first.cutover)
        val ordered = seen.values.sortedWith(trainOrder(cutover))
        val ceiling = answers.any { ceilingCut(it, requestedLimit) }
        val hasMoreAfter = answers.any { it.hasMoreAfter }
        val hasMoreBefore = answers.any { it.hasMoreBefore }
        val earlierCount = answers.maxOf { it.earlierCount }
        val drawn = if (strip) {
            ordered
        } else {
            val cap = PAGE_SIZE * pageCount.coerceAtLeast(1)
            ordered.take(cap)
        }
        val uniqueCount = ordered.size
        val showMore = !strip &&
            !ceiling &&
            (uniqueCount > PAGE_SIZE * pageCount.coerceAtLeast(1) || hasMoreAfter)
        val merged = first.copy(
            trains = drawn,
            hasMoreBefore = hasMoreBefore,
            hasMoreAfter = hasMoreAfter || (!strip && uniqueCount > drawn.size),
            earlierCount = earlierCount,
            appliedLimit = answers.minOf { it.appliedLimit },
            ceilingCut = ceiling,
            toCrs = if (answers.size == 1) first.toCrs else null,
        )
        return MergeOutcome(
            answer = merged,
            showMore = showMore,
            ceilingCut = ceiling,
            ceilingNote = if (ceiling) CEILING_NOTE else null,
        )
    }

    fun hhmm(now: ZonedDateTime): String = formatHhmm(now.hour, now.minute)

    fun plusMinutes(hhmm: String, minutes: Int): String {
        val base = LondonServiceDayClock.minutesOf(hhmm) ?: 0
        val next = ((base + minutes) % LondonServiceDayClock.MINUTES_PER_DAY +
            LondonServiceDayClock.MINUTES_PER_DAY) % LondonServiceDayClock.MINUTES_PER_DAY
        return formatHhmm(next / 60, next % 60)
    }

    fun nextSixtyBefore(nowHhmm: String, cutover: String): String {
        val plus61 = plusMinutes(nowHhmm, 61)
        val clock = LondonServiceDayClock {
            ZonedDateTime.of(2026, 1, 1, 0, 0, 0, 0, LondonServiceDayClock.LONDON)
        }
        val endKey = clock.windowKey(plus61, cutover, end = false)
        val cutoverEnd = clock.windowKey(cutover, cutover, end = true)
        val nowKey = clock.serviceDayKey(nowHhmm, cutover)
        return if (endKey >= cutoverEnd || endKey < nowKey) cutover else plus61
    }

    fun stripAfter(nowHhmm: String, stripPageCount: Int, cutover: String): String {
        val clock = LondonServiceDayClock {
            ZonedDateTime.of(2026, 1, 1, 0, 0, 0, 0, LondonServiceDayClock.LONDON)
        }
        val nowKey = clock.serviceDayKey(nowHhmm, cutover)
        val startKey = (nowKey - 60 * stripPageCount.coerceAtLeast(1)).coerceAtLeast(0)
        return hhmmFromServiceDayKey(startKey, cutover)
    }

    private fun upcomingRequests(
        input: PlannerInput,
        clock: ServiceDayClock,
        cutover: String,
    ): List<BoardRequest> {
        val crs = input.crs.trim().uppercase()
        val after = hhmm(clock.now())
        val destinations = destinations(input)
        return when (input.filter) {
            BoardFilter.Next60 -> destinations.map { toCrs ->
                BoardRequest(
                    crs = crs,
                    mode = input.mode,
                    toCrs = toCrs,
                    after = after,
                    before = nextSixtyBefore(after, cutover),
                )
            }
            BoardFilter.All, BoardFilter.CallingAt, BoardFilter.TowardStar -> {
                val limit = PAGE_SIZE * input.pageCount.coerceAtLeast(1)
                destinations.map { toCrs ->
                    BoardRequest(
                        crs = crs,
                        mode = input.mode,
                        toCrs = toCrs,
                        after = after,
                        limit = limit,
                    )
                }
            }
        }
    }

    private fun stripRequests(
        input: PlannerInput,
        clock: ServiceDayClock,
        cutover: String,
    ): List<BoardRequest> {
        val crs = input.crs.trim().uppercase()
        val nowHhmm = hhmm(clock.now())
        val after = stripAfter(nowHhmm, input.stripPageCount, cutover)
        return destinations(input).map { toCrs ->
            BoardRequest(
                crs = crs,
                mode = input.mode,
                toCrs = toCrs,
                after = after,
                before = nowHhmm,
            )
        }
    }

    private fun destinations(input: PlannerInput): List<String?> = when (input.filter) {
        BoardFilter.CallingAt -> listOf(input.callingAtCrs?.trim()?.uppercase()?.takeIf { it.isNotBlank() })
        BoardFilter.TowardStar -> {
            val chosen = chosenFavourites(input.crs, input.orderedFavourites)
            if (chosen.isEmpty()) listOf(null) else chosen
        }
        BoardFilter.All, BoardFilter.Next60 -> listOf(null)
    }

    private fun ceilingCut(answer: BoardAnswer, requestedLimit: Int?): Boolean {
        if (answer.ceilingCut) return true
        if (requestedLimit != null && answer.appliedLimit < requestedLimit) return true
        return false
    }

    private fun rowKey(train: BoardTrain): String {
        val identity = train.serviceGuid?.takeIf { it.isNotBlank() } ?: train.trainUid
        return "$identity:${train.callIndex}"
    }

    private fun trainOrder(cutover: String): Comparator<BoardTrain> {
        val clock = LondonServiceDayClock {
            ZonedDateTime.of(2026, 1, 1, 0, 0, 0, 0, LondonServiceDayClock.LONDON)
        }
        return compareBy<BoardTrain> { train ->
            val scheduled = train.board.publicDep ?: train.board.publicArr ?: train.boardTime ?: "0000"
            val expected = train.board.forecastDep ?: train.board.forecastArr
            clock.effectiveKey(scheduled, expected, cutover)
        }.thenBy { it.serviceGuid ?: it.trainUid }
            .thenBy { it.callIndex }
    }

    private fun hhmmFromServiceDayKey(key: Int, cutover: String): String {
        val cutoverMinutes = LondonServiceDayClock.minutesOf(cutover) ?: 240
        val minutes = (key + cutoverMinutes) % LondonServiceDayClock.MINUTES_PER_DAY
        return formatHhmm(minutes / 60, minutes % 60)
    }

    private fun formatHhmm(hour: Int, minute: Int): String = "%02d%02d".format(hour, minute)

    private fun clockAt(now: ZonedDateTime): ServiceDayClock = LondonServiceDayClock { now }
}
