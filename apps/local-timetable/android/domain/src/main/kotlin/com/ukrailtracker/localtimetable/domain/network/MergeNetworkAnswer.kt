package com.ukrailtracker.localtimetable.domain.network

import com.ukrailtracker.localtimetable.domain.model.CancelledTrain
import com.ukrailtracker.localtimetable.domain.model.NetworkAnswer
import com.ukrailtracker.localtimetable.domain.model.NetworkTrain

/**
 * Held network snapshot + cancellations retained for pair panel
 * (FE `networkHeld` + `cancellationsHeld`).
 */
data class NetworkMergeState(
    val network: NetworkAnswer? = null,
    val cancellations: List<CancelledTrain> = emptyList(),
)

/**
 * Pure merge of a `/network` answer into held state (FE `mergeNetworkAnswer`).
 *
 * - Full snapshot or generation change replaces held trains and clears cancellations.
 * - Incremental: upsert trains by `serviceGuid`, move removed onto cancellations
 *   (keeping prior stops when available).
 */
fun mergeNetworkAnswer(
    previous: NetworkMergeState,
    data: NetworkAnswer,
): NetworkMergeState {
    val held = previous.network
    if (data.full || held?.generation != data.generation) {
        return NetworkMergeState(network = data, cancellations = emptyList())
    }

    val byGuid = linkedMapOf<String, NetworkTrain>()
    held.trains.forEach { byGuid[it.serviceGuid] = it }

    var cancellations = previous.cancellations
    for (train in data.trains) {
        byGuid[train.serviceGuid] = train
        cancellations = cancellations.filter { it.serviceGuid != train.serviceGuid }
    }

    for (removed in data.removed) {
        val prior = byGuid.remove(removed.serviceGuid)
        if (cancellations.none { it.serviceGuid == removed.serviceGuid }) {
            cancellations = cancellations + CancelledTrain(
                serviceGuid = removed.serviceGuid,
                trainUid = removed.trainUid,
                eventTags = removed.eventTags,
                stops = prior?.stops.orEmpty(),
            )
        }
    }

    return NetworkMergeState(
        network = data.copy(
            full = false,
            trains = byGuid.values.toList(),
            removed = data.removed,
        ),
        cancellations = cancellations,
    )
}

fun NetworkAnswer.toCursor(): NetworkCursor =
    NetworkCursor(since = revision, generation = generation)
