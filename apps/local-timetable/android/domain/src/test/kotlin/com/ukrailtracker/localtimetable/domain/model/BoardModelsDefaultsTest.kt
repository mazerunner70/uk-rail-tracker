package com.ukrailtracker.localtimetable.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardModelsDefaultsTest {

    @Test
    fun missingAnswerAdditivesTakeBr21Defaults() {
        val answer = BoardAnswer(
            calendarDate = "261214",
            crs = "SOL",
            trains = emptyList(),
        )
        assertEquals("261214", answer.serviceDate)
        assertEquals("0400", answer.cutover)
        assertFalse(answer.hasMoreBefore)
        assertFalse(answer.hasMoreAfter)
        assertEquals(0, answer.earlierCount)
        assertEquals(200, answer.appliedLimit)
        assertFalse(answer.ceilingCut)
    }

    @Test
    fun missingTrainAdditivesTakeBr21Defaults() {
        val train = BoardTrain(
            serviceGuid = "g1",
            originCrs = "BHM",
            destCrs = "WVH",
            statusLabel = StatusLabel.OnTime,
            problem = false,
            board = BoardStopTimes(),
        )
        assertEquals("", train.trainUid)
        assertEquals("", train.runDate)
        assertEquals(0, train.callIndex)
        assertTrue(train.nextCalls.isEmpty())
    }

    @Test
    fun nullAndAbsentServiceGuidAreTheSame() {
        val withNull = sampleTrain(serviceGuid = null)
        val omitted = BoardTrain(
            serviceGuid = null,
            originCrs = "BHM",
            destCrs = "WVH",
            statusLabel = StatusLabel.Cancelled,
            problem = true,
            board = BoardStopTimes(),
        )
        assertNull(withNull.serviceGuid)
        assertNull(omitted.serviceGuid)
        assertEquals(withNull.serviceGuid, omitted.serviceGuid)
    }

    @Test
    fun storeNamesTrainUidRunDateAndCallIndexStay() {
        val train = BoardTrain(
            serviceGuid = "g1",
            trainUid = "U-1",
            originCrs = "BHM",
            destCrs = "WVH",
            statusLabel = StatusLabel.OnTime,
            problem = false,
            board = BoardStopTimes(),
            runDate = "261214",
            callIndex = 2,
        )
        assertEquals("U-1", train.trainUid)
        assertEquals("261214", train.runDate)
        assertEquals(2, train.callIndex)
        val names = BoardTrain::class.java.declaredFields.map { it.name }.toSet()
        assertTrue(names.contains("trainUid"))
        assertTrue(names.contains("runDate"))
        assertTrue(names.contains("callIndex"))
    }

    @Test
    fun existingFieldsKeepTodaysMeaning() {
        val answer = BoardAnswer(
            calendarDate = "261215",
            crs = "SOL",
            toCrs = "WVH",
            trains = listOf(sampleTrain(serviceGuid = "g1")),
            serviceDate = "261214",
            cutover = "0330",
        )
        assertEquals("261215", answer.calendarDate)
        assertEquals("SOL", answer.crs)
        assertEquals("WVH", answer.toCrs)
        assertEquals(1, answer.trains.size)
        assertEquals("261214", answer.serviceDate)
        assertEquals("0330", answer.cutover)
    }

    private fun sampleTrain(serviceGuid: String?) = BoardTrain(
        serviceGuid = serviceGuid,
        trainUid = "U-1",
        originCrs = "BHM",
        destCrs = "WVH",
        statusLabel = if (serviceGuid == null) StatusLabel.Cancelled else StatusLabel.OnTime,
        problem = serviceGuid == null,
        board = BoardStopTimes(publicDep = "0805"),
        cancellationLabel = if (serviceGuid == null) "cancelled" else null,
    )
}
