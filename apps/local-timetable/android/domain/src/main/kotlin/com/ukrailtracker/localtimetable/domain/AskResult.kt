package com.ukrailtracker.localtimetable.domain

/**
 * Result of a local-timetable HTTP ask (FE [AskResult] parity).
 * Train asks may return [Kind.TrainFailure] with a server [reason].
 */
sealed class AskResult<out T> {
    data class Ok<T>(val data: T) : AskResult<T>()

    data class Err(
        val kind: Kind,
        val reason: String? = null,
    ) : AskResult<Nothing>()

    enum class Kind {
        Comms,
        TrainFailure,
        Parse,
    }

    val ok: Boolean get() = this is Ok
}
