package com.ukrailtracker.localtimetable.domain.model

data class StationLayout(
    val crs: String,
    val x: Double,
    val y: Double,
    val rank: Int,
    val lane: Int,
)

data class CorridorPoint(
    val x: Double,
    val y: Double,
)

data class CorridorLayout(
    val from: String,
    val to: String,
    val via: List<String> = emptyList(),
    val points: List<CorridorPoint> = emptyList(),
    val color: String,
)

data class SchematicLine(
    val id: String,
    val stations: List<String>,
)

data class NetworkDiagram(
    val loadDay: String,
    val hdSequence: String,
    val stations: List<StationLayout>,
    val corridors: List<CorridorLayout>,
    val lines: List<SchematicLine> = emptyList(),
    val width: Double,
    val height: Double,
)
