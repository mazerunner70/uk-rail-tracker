package com.ukrailtracker.localtimetable.data.local.datastore

import kotlinx.coroutines.flow.Flow

interface BoardFavouritesAccess {
    val orderedFavouritesFlow: Flow<List<String>>
    suspend fun getOrderedFavourites(): List<String>
    suspend fun toggle(crs: String): Boolean
}
