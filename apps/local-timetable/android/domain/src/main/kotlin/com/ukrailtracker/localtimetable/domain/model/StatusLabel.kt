package com.ukrailtracker.localtimetable.domain.model

enum class StatusLabel(val wire: String) {
    Cancelled("cancelled"),
    Deactivated("deactivated"),
    Delayed("delayed"),
    OnTime("on time"),
    ;

    companion object {
        fun fromWire(value: String?): StatusLabel = when (value) {
            Cancelled.wire -> Cancelled
            Deactivated.wire -> Deactivated
            Delayed.wire -> Delayed
            else -> OnTime
        }
    }
}
