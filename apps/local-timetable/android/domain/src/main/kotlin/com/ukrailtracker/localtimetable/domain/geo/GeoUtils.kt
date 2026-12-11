package com.ukrailtracker.localtimetable.domain.geo

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object GeoUtils {
    private const val EARTH_RADIUS_M = 6_371_000.0

    fun haversineMetres(
        lat1: Double,
        lng1: Double,
        lat2: Double,
        lng2: Double,
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLng / 2) * sin(dLng / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_M * c
    }

    /** Approximate degrees of latitude/longitude for a radius in metres. */
    fun boundingBoxDegrees(radiusMetres: Double): Double =
        radiusMetres / 111_320.0

    fun formatDistance(metres: Double): String =
        when {
            metres < 1000 -> "${metres.toInt()} m"
            metres < 10_000 -> String.format("%.1f km", metres / 1000.0)
            else -> "${(metres / 1000.0).toInt()} km"
        }
}
