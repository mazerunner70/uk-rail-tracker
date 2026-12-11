package com.ukrailtracker.localtimetable.domain.network

import com.ukrailtracker.localtimetable.domain.model.NetworkAnswer
import com.ukrailtracker.localtimetable.domain.model.NetworkStop
import com.ukrailtracker.localtimetable.domain.model.NetworkTrain
import com.ukrailtracker.localtimetable.domain.model.RemovedTrain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MergeNetworkAnswerTest {

    @Test
    fun replacesOneHeldTrainAndLeavesTheOthers() {
        val previous = NetworkMergeState(
            network = NetworkAnswer(
                calendarDate = "251102",
                generation = "g1",
                revision = 1,
                full = true,
                trains = listOf(
                    train("a", scheduledTime = "1200"),
                    train("b", scheduledTime = "1300"),
                ),
            ),
        )
        val next = mergeNetworkAnswer(
            previous,
            NetworkAnswer(
                calendarDate = "251102",
                generation = "g1",
                revision = 2,
                full = false,
                trains = listOf(train("b", scheduledTime = "1310", problem = true)),
            ),
        )
        assertEquals(2, next.network?.trains?.size)
        assertEquals(
            "1310",
            next.network?.trains?.find { it.serviceGuid == "b" }?.scheduledTime,
        )
        assertEquals(2L, next.network?.revision)
    }

    @Test
    fun movesRemovedGuidOntoCancellationsWithPriorStops() {
        val previous = NetworkMergeState(
            network = NetworkAnswer(
                calendarDate = "251102",
                generation = "g1",
                revision = 1,
                full = true,
                trains = listOf(
                    train(
                        "gone",
                        stops = listOf(
                            NetworkStop(crs = "CRE", dep = "0900"),
                            NetworkStop(crs = "BHM", arr = "1000", dep = "1000"),
                        ),
                    ),
                ),
            ),
        )
        val next = mergeNetworkAnswer(
            previous,
            NetworkAnswer(
                calendarDate = "251102",
                generation = "g1",
                revision = 2,
                full = false,
                trains = emptyList(),
                removed = listOf(RemovedTrain(serviceGuid = "gone", trainUid = "C1")),
            ),
        )
        assertEquals(0, next.network?.trains?.size)
        assertEquals("C1", next.cancellations.first().trainUid)
        assertEquals("CRE", next.cancellations.first().stops.first().crs)
    }

    @Test
    fun replacesSnapshotOnNewGeneration() {
        val previous = NetworkMergeState(
            network = NetworkAnswer(
                calendarDate = "251102",
                generation = "g1",
                revision = 9,
                full = true,
                trains = listOf(train("old")),
            ),
            cancellations = listOf(
                com.ukrailtracker.localtimetable.domain.model.CancelledTrain(
                    serviceGuid = "old",
                    trainUid = "X",
                ),
            ),
        )
        val next = mergeNetworkAnswer(
            previous,
            NetworkAnswer(
                calendarDate = "251103",
                generation = "g2",
                revision = 0,
                full = true,
                trains = listOf(train("new")),
            ),
        )
        assertEquals("g2", next.network?.generation)
        assertEquals("new", next.network?.trains?.first()?.serviceGuid)
        assertTrue(next.cancellations.isEmpty())
    }

    private fun train(
        guid: String,
        scheduledTime: String? = null,
        problem: Boolean = false,
        stops: List<NetworkStop> = emptyList(),
    ) = NetworkTrain(
        serviceGuid = guid,
        scheduledTime = scheduledTime,
        problem = problem,
        stops = stops,
    )
}
