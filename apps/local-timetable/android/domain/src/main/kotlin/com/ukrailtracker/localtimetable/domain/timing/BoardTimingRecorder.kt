package com.ukrailtracker.localtimetable.domain.timing

enum class BoardTimingName(val wire: String) {
    TapToFirstBoard("tap_to_first_board"),
    BoardRequest("board_request"),
    PollToRefresh("poll_to_refresh"),
}

enum class BoardTimingKind(val wire: String) {
    Warm("warm"),
    Cold("cold"),
}

class BoardTimingRecorder(
    private val enabled: Boolean,
    private val sink: BoardTimingSink,
) {
    var lastLoadMs: Long? = null
        private set

    fun recordTapToFirstBoard(ms: Long, kind: BoardTimingKind, crs: String) {
        write(BoardTimingName.TapToFirstBoard, ms, kind, crs)
    }

    fun recordBoardRequest(ms: Long, crs: String) {
        write(BoardTimingName.BoardRequest, ms, kind = null, crs)
    }

    fun recordPollToRefresh(ms: Long, crs: String) {
        val clamped = clampMs(ms)
        lastLoadMs = clamped
        write(BoardTimingName.PollToRefresh, clamped, kind = null, crs)
    }

    fun median(values: List<Long>): Long {
        require(values.isNotEmpty()) { "median is undefined for an empty list" }
        val sorted = values.sorted()
        return sorted[(sorted.size - 1) / 2]
    }

    private fun write(
        name: BoardTimingName,
        ms: Long,
        kind: BoardTimingKind?,
        crs: String,
    ) {
        if (!enabled) return
        val line = buildString {
            append("BoardTiming: ")
            append(name.wire)
            append(" ms=")
            append(clampMs(ms))
            if (kind != null) {
                append(" kind=")
                append(kind.wire)
            }
            val station = crs.trim().uppercase()
            if (STATION_CODE.matches(station)) {
                append(" crs=")
                append(station)
            }
        }
        if (!ALLOW_LIST.matches(line)) return
        if (line.contains("lat", ignoreCase = true) || line.contains("lon", ignoreCase = true)) return
        sink.log(line)
    }

    companion object {
        private val STATION_CODE = Regex("^[A-Z]{3}$")
        val ALLOW_LIST =
            Regex("^BoardTiming: (tap_to_first_board|board_request|poll_to_refresh) ms=[0-9]+( kind=(warm|cold))?( crs=[A-Z]{3})?$")

        fun clampMs(ms: Long): Long = if (ms < 0L) 0L else ms
    }
}
