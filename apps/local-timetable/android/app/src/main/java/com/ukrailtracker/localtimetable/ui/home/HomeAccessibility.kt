package com.ukrailtracker.localtimetable.ui.home

/** TalkBack content description builders for Home & AtStation commute UI (SCRUM-94, F18). */
object HomeAccessibility {
    fun cardDescription(
        originName: String,
        destinationName: String?,
        reasonLabel: String,
        targetDepartureHhmm: String? = null,
    ): String = buildString {
        append(originName)
        if (!destinationName.isNullOrBlank()) {
            append(" to ")
            append(destinationName)
        } else {
            append(" departures")
        }
        if (reasonLabel.isNotBlank()) {
            append(", ")
            append(reasonLabel)
        }
        if (!targetDepartureHhmm.isNullOrBlank()) {
            append(", aiming for ")
            append(targetDepartureHhmm)
        }
    }

    fun trainRowDescription(
        scheduledHhmm: String,
        destinationName: String,
        platform: String?,
        statusLabel: String,
        delayMinutes: Int?,
    ): String = buildString {
        append(scheduledHhmm)
        append(" to ")
        append(destinationName)
        if (!platform.isNullOrBlank()) {
            append(", platform ")
            append(platform)
        }
        append(", ")
        when {
            statusLabel == "cancelled" -> append("cancelled")
            delayMinutes != null && delayMinutes > 0 -> append("delayed by $delayMinutes minutes")
            else -> append("on time")
        }
    }
}
