package com.ukrailtracker.localtimetable.domain.repository

import com.ukrailtracker.localtimetable.domain.model.DepartureBoard

interface DepartureRepository {
    suspend fun getBoard(
        crs: String,
        forceRefresh: Boolean = false,
        filterCrs: String? = null,
        filterType: String = "to",
        numRows: Int = 10,
    ): DepartureBoard
}
