package com.ukrailtracker.localtimetable.data.local.source

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AssetStationsDataSource(
    private val context: Context,
    private val assetPath: String = "stations.json",
) {
    suspend fun fetchBytes(): ByteArray = withContext(Dispatchers.IO) {
        context.assets.open(assetPath).use { it.readBytes() }
    }
}
