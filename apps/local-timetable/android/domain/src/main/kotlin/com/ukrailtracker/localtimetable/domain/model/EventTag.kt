package com.ukrailtracker.localtimetable.domain.model

/** Matches server EventTag / kafka-parsing §6. */
enum class EventTag(val wire: String) {
    Arrived("arrived"),
    Departed("departed"),
    PassForecast("pass_forecast"),
    PassedLocation("passed_location"),
    CallForecast("call_forecast"),
    Delayed("delayed"),
    ActualRemoved("actual_removed"),
    Cancelled("cancelled"),
    CancelCleared("cancel_cleared"),
    Deactivated("deactivated"),
    PlatformSet("platform_set"),
    PlatformSuppressed("platform_suppressed"),
    LengthReported("length_reported"),
    FormationChanged("formation_changed"),
    Rerouted("rerouted"),
    Associated("associated"),
    Alert("alert"),
    ;

    companion object {
        private val byWire = entries.associateBy { it.wire }

        fun fromWire(value: String): EventTag? = byWire[value]

        fun fromWireList(values: List<String>?): List<EventTag> =
            values.orEmpty().mapNotNull(::fromWire)
    }
}
