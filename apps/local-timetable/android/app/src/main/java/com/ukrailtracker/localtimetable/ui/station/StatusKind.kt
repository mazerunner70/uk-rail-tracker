package com.ukrailtracker.localtimetable.ui.station

/** Shared by Home and journey chrome. The Station board uses [com.ukrailtracker.localtimetable.domain.model.RowStatus]. */
enum class StatusKind {
    OnTime,
    Delayed,
    Cancelled,
    Other,
}
