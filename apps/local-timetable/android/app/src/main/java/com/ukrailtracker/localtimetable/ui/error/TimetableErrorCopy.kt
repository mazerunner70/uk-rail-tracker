package com.ukrailtracker.localtimetable.ui.error

import com.ukrailtracker.localtimetable.domain.AskResult

/**
 * FE-matching user-facing copy for [AskResult.Kind].
 * Comms → “comms is lost”; train-failure empty → “No data can be retrieved”.
 */
fun AskResult.Kind.userMessage(reason: String? = null, hasHeldData: Boolean = false): String =
    when (this) {
        AskResult.Kind.Comms -> "comms is lost"
        AskResult.Kind.TrainFailure -> {
            if (hasHeldData) {
                "Timetable unavailable${reason?.let { " ($it)" } ?: ""}"
            } else {
                "No data can be retrieved${reason?.let { " ($it)" } ?: ""}"
            }
        }
        AskResult.Kind.Parse -> when (reason) {
            "sign-in required" -> "Sign in required"
            null, "" -> "Unexpected timetable response"
            else -> "Unexpected timetable response: $reason"
        }
    }

data class TimetableError(
    val kind: AskResult.Kind,
    val reason: String? = null,
) {
    fun message(hasHeldData: Boolean = false): String =
        kind.userMessage(reason, hasHeldData)
}
