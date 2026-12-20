package com.ukrailtracker.localtimetable.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardResultShapeTest {

    @Test
    fun boardResultHoldsExactlyOneOfAnswerOrKind() {
        val answer = BoardAnswer(
            calendarDate = "261214",
            crs = "SOL",
            trains = emptyList(),
        )
        val success: BoardResult = BoardResult.Success(answer)
        val failure: BoardResult = BoardResult.Failure(BoardFailure.Missing)

        assertEquals(answer, success.answerOrNull)
        assertNull(success.kindOrNull)
        assertTrue(success is BoardResult.Success)

        assertNull(failure.answerOrNull)
        assertEquals(BoardFailure.Missing, failure.kindOrNull)
        assertTrue(failure is BoardResult.Failure)
    }

    @Test
    fun callingPointsResultHoldsExactlyOneOfViewNotFoundOrKind() {
        val view = CallingPointsView(
            serviceGuid = "g1",
            runDate = "261214",
            stops = emptyList(),
        )
        val success: CallingPointsResult = CallingPointsResult.Success(view)
        val notFound: CallingPointsResult = CallingPointsResult.NotFound
        val failure: CallingPointsResult = CallingPointsResult.Failure(BoardFailure.BadRequest)

        assertTrue(success is CallingPointsResult.Success)
        assertEquals(view, (success as CallingPointsResult.Success).view)

        assertTrue(notFound is CallingPointsResult.NotFound)

        assertTrue(failure is CallingPointsResult.Failure)
        assertEquals(BoardFailure.BadRequest, (failure as CallingPointsResult.Failure).kind)
    }

    @Test
    fun boardFailureNamesTheSeamKinds() {
        val kinds = BoardFailure.entries.map { it.name }.toSet()
        assertEquals(
            setOf(
                "Missing",
                "Deleted",
                "Locked",
                "OlderSchema",
                "BadRequest",
                "SignInRequired",
                "Network",
                "Timeout",
                "ServerError",
                "Decode",
            ),
            kinds,
        )
    }
}
