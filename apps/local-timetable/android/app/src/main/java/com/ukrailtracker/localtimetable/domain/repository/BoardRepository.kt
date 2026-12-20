package com.ukrailtracker.localtimetable.domain.repository

import com.ukrailtracker.localtimetable.domain.model.BoardRequest
import com.ukrailtracker.localtimetable.domain.model.BoardResult
import com.ukrailtracker.localtimetable.domain.model.CallingPointsResult

interface BoardRepository {
    suspend fun board(request: BoardRequest): BoardResult
    suspend fun callingPoints(serviceGuid: String, runDate: String): CallingPointsResult
}
