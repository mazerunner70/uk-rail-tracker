package com.ukrailtracker.localtimetable.domain.commute

/**
 * Serializable configuration holding all thresholds, radii, buffers, and rule bounds for
 * Release 0.6 context ranking (KDD-010). No magic numbers live in ViewModels or Compose screens.
 */
data class CommuteRuleConfig(
    val maxHomeCards: Int = 3,
    val homeDisplayRows: Int = 4,
    val boardFetchLimitWithHistory: Int = 8,
    val maxWalkUpDestinations: Int = 4,
    val walkUpRows: Int = 3,
    val pinnedProximityRadiusMetres: Int = 2_000,
    val unpinnedWalkUpRadiusMetres: Int = 500,
    val targetPreviewLeadMinutes: Int = 15,
    val defaultWalkSpeedMps: Double = 1.20,
    val minWalkSpeedMps: Double = 0.80,
    val maxWalkSpeedMps: Double = 2.00,
    val walkEmaAlpha: Double = 0.15,
    val walkDetourFactor: Double = 1.25,
    val platformBufferMinutes: Int = 5,
    val atStationCountdownRadiusMetres: Int = 100,
    val usualSlotToleranceMinutes: Int = 15,
    val usualSameWeekdayMinHits: Int = 2,
    val usualAllWeekdayMinHits: Int = 3,
    val usualHistoryLookbackDays: Int = 60,
    val travelledRetentionDays: Int = 90,
) {
    companion object {
        val DEFAULT_V0_6 = CommuteRuleConfig()
    }
}

/** Diagnostic pair attached to every ranked card and annotated row (KDD-010). */
data class RuleTrace(
    val ruleId: String,
    val reasonLabel: String,
)

/** Identity of a commute card on Home. Null destinationCrs means all departures. */
data class CardKey(
    val originCrs: String,
    val destinationCrs: String? = null,
) {
    fun normalized(): CardKey =
        if (destinationCrs != null && destinationCrs == originCrs) {
            copy(destinationCrs = null)
        } else {
            this
        }
}

sealed interface DestinationOverride {
    data class SpecificCrs(val crs: String) : DestinationOverride
    data object AllDepartures : DestinationOverride
}

data class TodayOverrideSnapshot(
    val serviceDate: String,
    val promotedTopCard: CardKey? = null,
    val destinationOverridesByOrigin: Map<String, DestinationOverride> = emptyMap(),
)

data class CommuteWindow(
    val originCrs: String,
    val destinationCrs: String? = null,
    val startKeyMinutes: Int,
    val endKeyMinutes: Int,
    val targetDepartureKeyMinutes: Int? = null,
) {
    fun isActiveAt(nowKeyMinutes: Int): Boolean =
        if (startKeyMinutes <= endKeyMinutes) {
            nowKeyMinutes in startKeyMinutes..endKeyMinutes
        } else {
            nowKeyMinutes >= startKeyMinutes || nowKeyMinutes <= endKeyMinutes
        }
}

data class NearbyStation(
    val crs: String,
    val distanceMetres: Double,
    val hasTrains: Boolean = true,
)

data class CommuteContextSnapshot(
    val serviceDate: String,
    /** London service-day key in `0..1439` from the `04:00` cutover. */
    val nowKeyMinutes: Int,
    val gpsAvailable: Boolean,
    val nearbyStations: List<NearbyStation> = emptyList(),
    val homeCrs: String? = null,
    val workCrs: String? = null,
    val activeWindows: List<CommuteWindow> = emptyList(),
    val orderedJourneyPins: List<CardKey> = emptyList(),
    val orderedStationPins: List<String> = emptyList(),
    val todayOverride: TodayOverrideSnapshot? = null,
    /** Origins where the user toggled the card's `Now` chip to disable remote preview. */
    val nowOverrideOrigins: Set<String> = emptySet(),
)

data class RankedCommuteCardSpec(
    val originCrs: String,
    val destinationCrs: String?,
    val queryAfterHhmm: String,
    val isRemotePreview: Boolean,
    val targetDepartureHhmm: String?,
    val trace: RuleTrace,
)

data class ContextRankingResult(
    val cards: List<RankedCommuteCardSpec>,
    val showEnableGpsCta: Boolean,
    val isColdStart: Boolean,
)
