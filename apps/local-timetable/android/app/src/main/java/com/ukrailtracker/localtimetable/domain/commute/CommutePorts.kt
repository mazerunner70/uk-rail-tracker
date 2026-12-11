package com.ukrailtracker.localtimetable.domain.commute

import com.ukrailtracker.localtimetable.domain.model.JourneyOption
import com.ukrailtracker.localtimetable.domain.model.PinnedJourney
import kotlinx.coroutines.flow.Flow

interface CommuteFavouritesAccess {
    suspend fun getFavourites(): List<String>
}

interface CommutePinStore {
    val pinnedFlow: Flow<PinnedJourney?>
    suspend fun pin(journey: PinnedJourney)
    suspend fun clear()
}

interface CommuteJourneyLogger {
    suspend fun logFromOption(option: JourneyOption)
}
