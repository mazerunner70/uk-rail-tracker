package com.ukrailtracker.localtimetable.ui.explore

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.ukrailtracker.localtimetable.domain.map.SchematicTrainMarker
import com.ukrailtracker.localtimetable.domain.map.stackedOffset
import com.ukrailtracker.localtimetable.domain.model.CorridorLayout
import com.ukrailtracker.localtimetable.domain.model.NetworkDiagram
import com.ukrailtracker.localtimetable.domain.model.StationLayout
import com.ukrailtracker.localtimetable.ui.theme.NeonAmber
import com.ukrailtracker.localtimetable.ui.theme.NeonCyan
import com.ukrailtracker.localtimetable.ui.theme.NeonGreen
import com.ukrailtracker.localtimetable.ui.theme.NeonSurface
import kotlin.math.hypot
import kotlin.math.max

/** Fit (1f) is the farthest out; 12f ≈ 3× previous max for legible station labels. */
private const val MIN_ZOOM = 1.0f
private const val MAX_ZOOM = 12f
private const val FIT_MARGIN = 0.92f

/** Zoom factor and pan offset of the schematic within its canvas. */
private data class Viewport(val scale: Float, val pan: Offset)

private sealed interface TapTarget {
    data class Train(val serviceGuid: String) : TapTarget
    data class Station(val crs: String) : TapTarget
}

private fun contentWidth(diagram: NetworkDiagram): Float = max(diagram.width, 1.0).toFloat()

private fun contentHeight(diagram: NetworkDiagram): Float = max(diagram.height, 1.0).toFloat()

/** Scale at which the whole diagram fits the canvas of the given size. */
private fun fitScale(diagram: NetworkDiagram, width: Float, height: Float): Float =
    minOf(width / contentWidth(diagram), height / contentHeight(diagram)) * FIT_MARGIN

/** New viewport after a pinch/pan gesture, keeping the pinch centroid fixed on screen. */
private fun applyGesture(
    diagram: NetworkDiagram,
    width: Float,
    height: Float,
    view: Viewport,
    centroid: Offset,
    gesturePan: Offset,
    zoom: Float,
): Viewport {
    val fit = fitScale(diagram, width, height)
    val baseBefore = (fit * view.scale).coerceAtLeast(0.01f)
    val cxBefore = width / 2f + view.pan.x
    val cyBefore = height / 2f + view.pan.y
    val newScale = (view.scale * zoom).coerceIn(MIN_ZOOM, MAX_ZOOM)
    val baseAfter = (fit * newScale).coerceAtLeast(0.01f)
    val zoomRatio = (baseAfter / baseBefore).coerceAtLeast(0.0001f)
    val newCenterX = centroid.x + (cxBefore - centroid.x) * zoomRatio + gesturePan.x
    val newCenterY = centroid.y + (cyBefore - centroid.y) * zoomRatio + gesturePan.y
    return Viewport(
        scale = newScale,
        pan = Offset(newCenterX - width / 2f, newCenterY - height / 2f),
    )
}

/** The train or station under [tap] (trains win), or null when nothing is close enough. */
private fun tapTargetAt(
    diagram: NetworkDiagram,
    width: Float,
    height: Float,
    view: Viewport,
    tap: Offset,
    markers: List<SchematicTrainMarker>,
    stations: List<StationLayout>,
): TapTarget? {
    val baseScale = fitScale(diagram, width, height) * view.scale
    if (baseScale == 0f) return null
    val worldX = (tap.x - (width / 2f + view.pan.x)) / baseScale + contentWidth(diagram) / 2f
    val worldY = (tap.y - (height / 2f + view.pan.y)) / baseScale + contentHeight(diagram) / 2f
    val hitRadius = 18.0 / baseScale

    val trainHit = markers
        .map { it to stackedOffset(it) }
        .minByOrNull { (_, at) -> hypot(at.first - worldX, at.second - worldY) }
    if (trainHit != null) {
        val (marker, at) = trainHit
        if (hypot(at.first - worldX, at.second - worldY) <= hitRadius) {
            return TapTarget.Train(marker.serviceGuid.split(",").first())
        }
    }
    val stationHit = stations.minByOrNull { hypot(it.x - worldX, it.y - worldY) } ?: return null
    val withinReach = hypot(stationHit.x - worldX, stationHit.y - worldY) <= hitRadius * 1.2
    return if (withinReach) TapTarget.Station(stationHit.crs) else null
}

@Composable
fun NetworkSchematicCanvas(
    diagram: NetworkDiagram,
    corridors: List<CorridorLayout>,
    stations: List<StationLayout>,
    markers: List<SchematicTrainMarker>,
    onStationClick: (String) -> Unit,
    onTrainClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val labelPaint = remember {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#00F0FF")
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(280.dp)
            .background(NeonSurface, RoundedCornerShape(12.dp))
            .pointerInput(Unit) {
                detectTransformGestures { centroid, gesturePan, zoom, _ ->
                    val next = applyGesture(
                        diagram, size.width.toFloat(), size.height.toFloat(),
                        Viewport(scale, pan), centroid, gesturePan, zoom,
                    )
                    scale = next.scale
                    pan = next.pan
                }
            }
            .pointerInput(diagram, markers, scale, pan, stations) {
                detectTapGestures { tap ->
                    val target = tapTargetAt(
                        diagram, size.width.toFloat(), size.height.toFloat(),
                        Viewport(scale, pan), tap, markers, stations,
                    )
                    when (target) {
                        is TapTarget.Train -> onTrainClick(target.serviceGuid)
                        is TapTarget.Station -> onStationClick(target.crs)
                        null -> Unit
                    }
                }
            },
    ) {
        val contentW = contentWidth(diagram)
        val contentH = contentHeight(diagram)
        val baseScale = fitScale(diagram, size.width, size.height) * scale
        val cx = size.width / 2f + pan.x
        val cy = size.height / 2f + pan.y
        val stroke = (4f / baseScale.coerceAtLeast(0.01f)).coerceIn(0.5f, 12f)
        val stationR = (5f / baseScale.coerceAtLeast(0.01f)).coerceIn(1f, 10f)
        val trainR = (6f / baseScale.coerceAtLeast(0.01f)).coerceIn(1.5f, 12f)
        // Fixed diagram units so CRS text scales with the map (smaller out, larger in).
        labelPaint.textSize = 12f

        withTransform({
            translate(cx, cy)
            scale(baseScale, baseScale, pivot = Offset.Zero)
            translate(-contentW / 2f, -contentH / 2f)
        }) {
            for (corridor in corridors) drawCorridor(corridor, stations, stroke)
            drawStations(stations, stationR, labelPaint)
            drawTrainMarkers(markers, trainR)
        }
    }
}

private fun DrawScope.drawCorridor(
    corridor: CorridorLayout,
    stations: List<StationLayout>,
    stroke: Float,
) {
    val color = parseHexColor(corridor.color)
    val points = corridor.points
    if (points.size >= 2) {
        drawPath(
            polyline(points.map { Offset(it.x.toFloat(), it.y.toFloat()) }),
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        return
    }
    val seq = listOf(corridor.from) + corridor.via + corridor.to
    val coords = seq.mapNotNull { crs -> stations.find { it.crs == crs } }
    if (coords.size >= 2) {
        drawPath(
            polyline(coords.map { Offset(it.x.toFloat(), it.y.toFloat()) }),
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}

private fun polyline(points: List<Offset>): Path = Path().apply {
    moveTo(points[0].x, points[0].y)
    for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
}

private fun DrawScope.drawStations(
    stations: List<StationLayout>,
    radius: Float,
    labelPaint: android.graphics.Paint,
) {
    for (station in stations) {
        drawCircle(
            color = NeonCyan,
            radius = radius,
            center = Offset(station.x.toFloat(), station.y.toFloat()),
        )
        drawContext.canvas.nativeCanvas.drawText(
            station.crs,
            station.x.toFloat(),
            station.y.toFloat() - radius * 1.6f,
            labelPaint,
        )
    }
}

private fun DrawScope.drawTrainMarkers(markers: List<SchematicTrainMarker>, radius: Float) {
    for (marker in markers) {
        val (mx, my) = stackedOffset(marker)
        drawCircle(
            color = if (marker.problem) NeonAmber else NeonGreen,
            radius = radius,
            center = Offset(mx.toFloat(), my.toFloat()),
        )
    }
}

private fun parseHexColor(hex: String): Color {
    val raw = hex.removePrefix("#")
    return when (raw.length) {
        6 -> Color(
            red = raw.substring(0, 2).toInt(16) / 255f,
            green = raw.substring(2, 4).toInt(16) / 255f,
            blue = raw.substring(4, 6).toInt(16) / 255f,
        )
        else -> NeonCyan
    }
}
