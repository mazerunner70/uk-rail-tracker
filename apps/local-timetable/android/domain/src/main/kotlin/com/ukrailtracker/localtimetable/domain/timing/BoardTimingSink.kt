package com.ukrailtracker.localtimetable.domain.timing

fun interface BoardTimingSink {
    fun log(line: String)
}
