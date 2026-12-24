package com.ukrailtracker.localtimetable.domain.model

enum class LoadState(val wire: String) {
    Idle("idle"),
    Running("running"),
    Succeeded("succeeded"),
    Failed("failed"),
    ;

    companion object {
        fun fromWire(value: String?): LoadState = when (value) {
            Running.wire -> Running
            Succeeded.wire -> Succeeded
            Failed.wire -> Failed
            else -> Idle
        }
    }
}

data class LoadProgress(
    val state: LoadState,
    val howFar: String? = null,
    val sentence: String,
    val timetableDate: String? = null,
)
