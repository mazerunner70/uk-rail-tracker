package com.ukrailtracker.localtimetable.data.local.parse

import org.junit.Assert.assertEquals
import org.junit.Test

class StationsAssetVersionTest {

    /**
     * The name trim happens in the mapper, not in the bundled asset, so the asset version must not be
     * bumped by this release: a bump would force every install to re-import the stations (ADR-014).
     */
    @Test
    fun stationsAssetVersionIsStillTwo() {
        assertEquals(2, STATIONS_ASSET_VERSION)
    }
}
