package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.domain.geo.GeoUtils

/**
 * Station board header subtitle: `CRS`, `CRS · <distance>`, or
 * `CRS · <distance> · You're here`. Distance uses [GeoUtils.formatDistance]; never `"0 m"`.
 */
object HeaderSubtitle {
    const val YOU_ARE_HERE = "You're here"

    fun format(header: HeaderState): String {
        val parts = mutableListOf(header.crs)
        val distance = header.distanceMetres
        if (distance != null && distance > 0) {
            parts += GeoUtils.formatDistance(distance.toDouble())
        }
        if (header.youAreHere) {
            parts += YOU_ARE_HERE
        }
        return parts.joinToString(" · ")
    }
}
