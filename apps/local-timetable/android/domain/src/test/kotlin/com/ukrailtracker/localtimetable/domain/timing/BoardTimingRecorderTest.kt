package com.ukrailtracker.localtimetable.domain.timing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardTimingRecorderTest {

    @Test
    fun writesTheThreeTimingNamesWhenEnabled() {
        val sink = FakeSink()
        val recorder = BoardTimingRecorder(enabled = true, sink = sink)
        recorder.recordTapToFirstBoard(12, BoardTimingKind.Warm, "sol")
        recorder.recordBoardRequest(8, "SOL")
        recorder.recordPollToRefresh(15, "SOL")
        assertEquals(3, sink.lines.size)
        assertTrue(sink.lines[0].startsWith("BoardTiming: tap_to_first_board ms=12"))
        assertTrue(sink.lines[1].startsWith("BoardTiming: board_request ms=8"))
        assertTrue(sink.lines[2].startsWith("BoardTiming: poll_to_refresh ms=15"))
        sink.lines.forEach { line ->
            assertTrue(line, BoardTimingRecorder.ALLOW_LIST.matches(line))
        }
    }

    @Test
    fun tapLineCarriesWarmOrColdKind() {
        val sink = FakeSink()
        val recorder = BoardTimingRecorder(enabled = true, sink = sink)
        recorder.recordTapToFirstBoard(4, BoardTimingKind.Warm, "SOL")
        recorder.recordTapToFirstBoard(9, BoardTimingKind.Cold, "SOL")
        assertTrue(sink.lines[0].contains("kind=warm"))
        assertTrue(sink.lines[1].contains("kind=cold"))
    }

    @Test
    fun disabledRecorderNeverCallsTheSink() {
        val sink = FakeSink()
        val recorder = BoardTimingRecorder(enabled = false, sink = sink)
        recorder.recordTapToFirstBoard(12, BoardTimingKind.Warm, "SOL")
        recorder.recordBoardRequest(8, "SOL")
        recorder.recordPollToRefresh(15, "SOL")
        assertTrue(sink.lines.isEmpty())
        assertEquals(15L, recorder.lastLoadMs)
        assertEquals(8L, recorder.median(listOf(3, 8, 20)))
    }

    @Test
    fun allowListDropsALineThatDoesNotMatch() {
        val sink = FakeSink()
        val recorder = BoardTimingRecorder(enabled = true, sink = sink)
        recorder.recordBoardRequest(5, "not-a-code")
        assertEquals(1, sink.lines.size)
        assertEquals("BoardTiming: board_request ms=5", sink.lines[0])
        assertTrue(BoardTimingRecorder.ALLOW_LIST.matches(sink.lines[0]))
    }

    @Test
    fun writtenLinesCarryNoLatOrLonText() {
        val sink = FakeSink()
        val recorder = BoardTimingRecorder(enabled = true, sink = sink)
        recorder.recordTapToFirstBoard(1, BoardTimingKind.Cold, "BHM")
        recorder.recordBoardRequest(2, "BHM")
        recorder.recordPollToRefresh(3, "BHM")
        sink.lines.forEach { line ->
            assertFalse(line.contains("lat", ignoreCase = true))
            assertFalse(line.contains("lon", ignoreCase = true))
        }
    }

    @Test
    fun medianOddCountIsTheMiddleValue() {
        val recorder = BoardTimingRecorder(enabled = false, sink = FakeSink())
        assertEquals(5L, recorder.median(listOf(9, 1, 5)))
    }

    @Test
    fun medianEvenCountIsTheLowerMiddleValue() {
        val recorder = BoardTimingRecorder(enabled = false, sink = FakeSink())
        assertEquals(4L, recorder.median(listOf(10, 2, 4, 8)))
    }

    @Test
    fun medianOfASingleValueIsThatValue() {
        val recorder = BoardTimingRecorder(enabled = false, sink = FakeSink())
        assertEquals(7L, recorder.median(listOf(7)))
    }

    @Test
    fun negativeDurationIsClampedToZero() {
        val sink = FakeSink()
        val recorder = BoardTimingRecorder(enabled = true, sink = sink)
        recorder.recordBoardRequest(-4, "SOL")
        assertEquals("BoardTiming: board_request ms=0 crs=SOL", sink.lines.single())
    }

    private class FakeSink : BoardTimingSink {
        val lines = mutableListOf<String>()
        override fun log(line: String) {
            lines += line
        }
    }
}
