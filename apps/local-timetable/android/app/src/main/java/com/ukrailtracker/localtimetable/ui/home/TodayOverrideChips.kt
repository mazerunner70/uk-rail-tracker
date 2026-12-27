package com.ukrailtracker.localtimetable.ui.home

import com.ukrailtracker.localtimetable.domain.commute.DestinationOverride

/** UI label helpers for interactive Destination pill and Aim/Now chip (SCRUM-96, KDD-010). */
object TodayOverrideChips {
    fun destinationPillLabel(destinationCrs: String?): String =
        if (destinationCrs.isNullOrBlank()) "ALL" else destinationCrs.trim().uppercase()

    fun aimChipLabel(targetDepartureHhmm: String): String {
        val clean = targetDepartureHhmm.trim()
        val formatted = if (clean.length == 4) "${clean.substring(0, 2)}:${clean.substring(2, 4)}" else clean
        return "Aim $formatted"
    }

    fun nextOverride(current: DestinationOverride?, candidateCrs: String?): DestinationOverride =
        when {
            current is DestinationOverride.AllDepartures && !candidateCrs.isNullOrBlank() ->
                DestinationOverride.SpecificCrs(candidateCrs.trim().uppercase())
            else -> DestinationOverride.AllDepartures
        }

    fun toggleNowOrigin(current: Set<String>, originCrs: String): Set<String> {
        val norm = originCrs.trim().uppercase()
        return if (norm in current) current - norm else current + norm
    }
}
