package com.ukrailtracker.localtimetable.domain.board

import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardStopTimes
import com.ukrailtracker.localtimetable.domain.model.BoardTrain
import com.ukrailtracker.localtimetable.domain.model.EmptyState
import com.ukrailtracker.localtimetable.domain.model.EventTag
import com.ukrailtracker.localtimetable.domain.model.NextCall
import com.ukrailtracker.localtimetable.domain.model.StatusLabel
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AndroidBoardFixtureTest {

    @Test
    fun everyAndroidScopedCaseMatchesExpectedProjection() {
        val cases = loadAndroidCases()
        assertEquals(ANDROID_CASE_IDS.toSet(), cases.map { it.caseId }.toSet())
        for (case in cases) {
            assertAndroidCase(case)
        }
    }

    @Test
    fun midnightOrderClientExploreRowsMatchUnchangedStationVBoard() {
        val case = loadCase("midnight-order-client")
        assertTrue(case.scope.contains("explore"))
        val request = case.requests.first()
        val mode = modeOf(request.optString("mode", "departures"))
        val rows = projectStationVBoard(
            answer = case.answer,
            mode = mode,
            nowHhmm = case.nowTime,
            limit = Int.MAX_VALUE,
        )
        val expected = requireNotNull(case.expectedExplore) { "midnight-order-client has no expected.explore" }
        val expectedRows = expected.getJSONArray("rows")
        assertEquals(expectedRows.length(), rows.size)
        for (i in 0 until expectedRows.length()) {
            val want = expectedRows.getJSONObject(i)
            val got = rows[i]
            val train = case.answer.trains.first { it.serviceGuid == got.serviceGuid }
            val key = "${train.serviceGuid ?: train.trainUid}:${train.callIndex}"
            assertEquals(want.getString("key"), key)
            assertEquals(want.getString("hhmm"), got.sortHhmm)
        }
        assertTrue(
            "D15 does not apply to midnight-order-client; kept as a clock-change companion note only",
            case.description.isNotBlank(),
        )
    }

    @Test
    fun clockChangeCasesKeepTheD15Note() {
        for (id in listOf("clock-change-spring-client", "clock-change-autumn-client")) {
            val case = loadCase(id)
            assertTrue("$id should record D15", case.description.contains("D15"))
            assertAndroidCase(case)
        }
    }

    private fun assertAndroidCase(case: FixtureCase) {
        val request = case.requests.first { it.getString("kind") == "board" }
        val mode = modeOf(request.getString("mode"))
        val clock = clockAt(case.nowDate, case.nowTime)
        val nowKey = clock.nowKey(case.cutover)
        val projection = BoardProjector.project(case.answer, mode, nowKey)
        val expected = requireNotNull(case.expectedAndroid) { "${case.caseId} has no expected.android" }
        val expectedRows = expected.getJSONArray("rows")
        assertEquals("${case.caseId} row count", expectedRows.length(), projection.rows.size)
        for (i in 0 until expectedRows.length()) {
            val want = expectedRows.getJSONObject(i)
            val got = projection.rows[i]
            assertEquals("${case.caseId}[$i] key", want.getString("key"), got.key)
            assertEquals("${case.caseId}[$i] scheduledHhmm", want.getString("scheduledHhmm"), got.scheduledHhmm)
            val expectedHhmm = if (want.isNull("expectedHhmm")) null else want.getString("expectedHhmm")
            assertEquals("${case.caseId}[$i] expectedHhmm", expectedHhmm, got.expectedHhmm)
            assertEquals("${case.caseId}[$i] effectiveKey", want.getInt("effectiveKey"), got.effectiveKey)
            assertEquals("${case.caseId}[$i] cancelled", want.getBoolean("cancelled"), got.isCancelled)
            assertEquals("${case.caseId}[$i] upcoming", want.getBoolean("upcoming"), got.upcoming)
            assertEquals("${case.caseId}[$i] section", want.getString("section"), got.section.wire)
        }
        if (expected.has("emptyState")) {
            val token = expected.getString("emptyState")
            val mapped = when (token) {
                "no-data" -> EmptyState.NoData
                "no-match" -> EmptyState.NoMatch
                "no-more-today" -> EmptyState.NoMoreToday
                else -> error("unknown emptyState token $token")
            }
            assertEquals("${case.caseId} emptyState", mapped, projection.emptyState)
        }
    }

    private fun loadAndroidCases(): List<FixtureCase> {
        val files = File(boardDir(), "cases").listFiles { f -> f.isFile && f.name.endsWith(".json") }
        assertNotNull("cases/ cannot be listed", files)
        return files!!.map { JSONObject(it.readText()) }
            .filter { it.getJSONArray("scope").toStringList().contains("android") }
            .map { parseCase(it) }
            .sortedBy { it.caseId }
    }

    private fun loadCase(caseId: String): FixtureCase =
        parseCase(JSONObject(File(boardDir(), "cases/$caseId.json").readText()))

    private fun parseCase(json: JSONObject): FixtureCase {
        val scope = json.getJSONArray("scope").toStringList()
        val now = json.getJSONObject("now")
        val answerJson = json.getJSONObject("rows").getJSONObject("answer")
        val requests = json.getJSONArray("requests").toObjectList()
        val expected = json.optJSONObject("expected")
        return FixtureCase(
            caseId = json.getString("caseId"),
            description = json.getString("description"),
            scope = scope,
            nowDate = now.getString("date"),
            nowTime = now.getString("time"),
            cutover = json.getString("cutover"),
            answer = parseAnswer(answerJson),
            requests = requests,
            expectedAndroid = expected?.optJSONObject("android"),
            expectedExplore = expected?.optJSONObject("explore"),
        )
    }

    private fun parseAnswer(json: JSONObject): BoardAnswer {
        val trains = json.getJSONArray("trains").toObjectList().map { parseTrain(it, json) }
        return BoardAnswer(
            calendarDate = json.getString("calendarDate"),
            crs = json.getString("crs"),
            toCrs = json.optNullableString("toCrs"),
            trains = trains,
            serviceDate = json.optStringOr("serviceDate", json.getString("calendarDate")),
            cutover = LondonServiceDayClock.validCutover(json.optNullableString("cutover")),
            hasMoreBefore = json.optBoolean("hasMoreBefore", false),
            hasMoreAfter = json.optBoolean("hasMoreAfter", false),
            earlierCount = json.optInt("earlierCount", 0),
            appliedLimit = json.optInt("appliedLimit", 200),
            ceilingCut = json.optBoolean("ceilingCut", false),
        )
    }

    private fun parseTrain(json: JSONObject, answer: JSONObject): BoardTrain {
        val board = json.getJSONObject("board")
        val nextCalls = json.optJSONArray("nextCalls")?.toObjectList()?.map {
            NextCall(crs = it.getString("crs"), time = it.optNullableString("time"))
        }.orEmpty()
        return BoardTrain(
            serviceGuid = json.optNullableString("serviceGuid"),
            trainUid = json.optStringOr("trainUid", ""),
            originCrs = json.getString("originCrs"),
            destCrs = json.getString("destCrs"),
            statusLabel = StatusLabel.fromWire(json.getString("statusLabel")),
            problem = json.getBoolean("problem"),
            delayMinutes = json.optNullableInt("delayMinutes"),
            reachedCrs = json.optNullableString("reachedCrs"),
            nextCrs = json.optNullableString("nextCrs"),
            boardTime = json.optNullableString("boardTime"),
            board = BoardStopTimes(
                publicArr = board.optNullableString("publicArr"),
                publicDep = board.optNullableString("publicDep"),
                forecastArr = board.optNullableString("forecastArr"),
                forecastDep = board.optNullableString("forecastDep"),
                arr = board.optNullableString("arr"),
                dep = board.optNullableString("dep"),
                platform = board.optNullableString("platform"),
                platformSuppressed = board.optBoolean("platformSuppressed", false),
                trainLength = board.optNullableInt("trainLength"),
            ),
            eventTags = EventTag.fromWireList(json.optJSONArray("eventTags")?.toStringList()),
            cancellationLabel = json.optNullableString("cancellationLabel"),
            runDate = json.optStringOr("runDate", answer.optStringOr("serviceDate", answer.getString("calendarDate"))),
            callIndex = json.optInt("callIndex", 0),
            nextCalls = nextCalls,
        )
    }

    private fun boardDir(): File {
        val path = System.getProperty("board.contract.dir")
        if (path.isNullOrBlank()) {
            fail("system property board.contract.dir is not set; the fixture folder cannot be read (this test never skips)")
        }
        return File(path!!)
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

    private fun modeOf(raw: String): BoardMode = when (raw) {
        "arrivals" -> BoardMode.Arrivals
        else -> BoardMode.Departures
    }

    private data class FixtureCase(
        val caseId: String,
        val description: String,
        val scope: List<String>,
        val nowDate: String,
        val nowTime: String,
        val cutover: String,
        val answer: BoardAnswer,
        val requests: List<JSONObject>,
        val expectedAndroid: JSONObject?,
        val expectedExplore: JSONObject?,
    )

    companion object {
        val ANDROID_CASE_IDS = listOf(
            "midnight-order-client",
            "past-cancelled-row-client",
            "service-day-0330-client",
            "no-platform-client",
            "equal-time-tie-break-client",
            "early-forecast-null-time-client",
            "delayed-0355-at-0400-client",
            "delayed-train-paging-client",
            "strict-modes-client",
            "strict-modes-arrivals-client",
            "next-60-min-2350-client",
            "clock-change-spring-client",
            "clock-change-autumn-client",
            "known-station-no-calls-client",
        )
    }
}

private fun JSONArray.toStringList(): List<String> =
    (0 until length()).map { getString(it) }

private fun JSONArray.toObjectList(): List<JSONObject> =
    (0 until length()).map { getJSONObject(it) }

private fun JSONObject.optNullableString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return getString(key)
}

private fun JSONObject.optStringOr(key: String, fallback: String): String {
    if (!has(key) || isNull(key)) return fallback
    val value = optString(key)
    return value.ifBlank { fallback }
}

private fun JSONObject.optNullableInt(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    return getInt(key)
}
