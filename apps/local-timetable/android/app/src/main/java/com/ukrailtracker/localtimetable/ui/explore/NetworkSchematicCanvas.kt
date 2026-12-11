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
                    // Fit (1f) is the farthest out; 12f ≈ 3× previous max for legible station labels.
                    val contentW = max(diagram.width, 1.0).toFloat()
                    val contentH = max(diagram.height, 1.0).toFloat()
                    val fit = minOf(size.width / contentW, size.height / contentH) * 0.92f
                    val oldScale = scale
                    val oldPan = pan
                    val baseBefore = (fit * oldScale).coerceAtLeast(0.01f)
                    val cxBefore = size.width / 2f + oldPan.x
                    val cyBefore = size.height / 2f + oldPan.y
                    val newScale = (oldScale * zoom).coerceIn(1.0f, 12f)
                    val baseAfter = (fit * newScale).coerceAtLeast(0.01f)
                    val zoomRatio = (baseAfter / baseBefore).coerceAtLeast(0.0001f)
                    val newCenterX = centroid.x + (cxBefore - centroid.x) * zoomRatio + gesturePan.x
                    val newCenterY = centroid.y + (cyBefore - centroid.y) * zoomRatio + gesturePan.y
                    val newPan = Offset(
                        newCenterX - size.width / 2f,
                        newCenterY - size.height / 2f,
                    )
                    scale = newScale
                    pan = newPan
                }
            }
            .pointerInput(diagram, markers, scale, pan, stations) {
                detectTapGestures { tap ->
                    val contentW = max(diagram.width, 1.0).toFloat()
                    val contentH = max(diagram.height, 1.0).toFloat()
                    val fit = minOf(size.width / contentW, size.height / contentH) * 0.92f
                    val baseScale = fit * scale
                    if (baseScale == 0f) return@detectTapGestures
                    val cx = size.width / 2f + pan.x
                    val cy = size.height / 2f + pan.y
                    val worldX = (tap.x - cx) / baseScale + contentW / 2f
                    val worldY = (tap.y - cy) / baseScale + contentH / 2f
                    val hitRadius = 18.0 / baseScale

                    val trainHit = markers.minByOrNull { marker ->
                        val (mx, my) = stackedOffset(marker)
                        hypot(mx - worldX, my - worldY)
                    }
                    if (trainHit != null) {
                        val (mx, my) = stackedOffset(trainHit)
                        if (hypot(mx - worldX, my - worldY) <= hitRadius) {
                            onTrainClick(trainHit.serviceGuid.split(",").first())
                            return@detectTapGestures
                        }
                    }
                    val stationHit = stations.minByOrNull { station ->
                        hypot(station.x - worldX, station.y - worldY)
                    } ?: return@detectTapGestures
                    if (hypot(stationHit.x - worldX, stationHit.y - worldY) <= hitRadius * 1.2) {
                        onStationClick(stationHit.crs)
                    }
                }
            },
    ) {
        val contentW = max(diagram.width, 1.0).toFloat()
        val contentH = max(diagram.height, 1.0).toFloat()
        val fit = minOf(size.width / contentW, size.height / contentH) * 0.92f
        val baseScale = fit * scale
        val cx = size.width / 2f + pan.x
        val cy = size.height / 2f + pan.y
        val stroke = (4f / baseScale.coerceAtLeast(0.01f)).coerceIn(0.5f, 12f)
        val stationR = (5f / baseScale.coerceAtLeast(0.01f)).coerceIn(1f, 10f)
        val trainR = (6f / baseScale.coerceAtLeast(0.01f)).coerceIn(1.5f, 12f)
        // Fixed diagram units so CRS text scales with the map (smaller out, larger in).
        val labelSize = 12f

        withTransform({
            translate(cx, cy)
            scale(baseScale, baseScale, pivot = Offset.Zero)
            translate(-contentW / 2f, -contentH / 2f)
        }) {
            for (corridor in corridors) {
                val color = parseHexColor(corridor.color)
                val points = corridor.points
                if (points.size >= 2) {
                    val path = Path().apply {
                        moveTo(points[0].x.toFloat(), points[0].y.toFloat())
                        for (i in 1 until points.size) {
                            lineTo(points[i].x.toFloat(), points[i].y.toFloat())
                        }
                    }
                    drawPath(
                        path,
                        color = color,
                        style = Stroke(
                            width = stroke,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                } else {
                    val seq = listOf(corridor.from) + corridor.via + corridor.to
                    val coords = seq.mapNotNull { crs -> stations.find { it.crs == crs } }
                    if (coords.size >= 2) {
                        val path = Path().apply {
                            moveTo(coords[0].x.toFloat(), coords[0].y.toFloat())
                            for (i in 1 until coords.size) {
                                lineTo(coords[i].x.toFloat(), coords[i].y.toFloat())
                            }
                        }
                        drawPath(
                            path,
                            color = color,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }
                }
            }
            labelPaint.textSize = labelSize
            for (station in stations) {
                drawCircle(
                    color = NeonCyan,
                    radius = stationR,
                    center = Offset(station.x.toFloat(), station.y.toFloat()),
                )
                drawContext.canvas.nativeCanvas.drawText(
                    station.crs,
                    station.x.toFloat(),
                    station.y.toFloat() - stationR * 1.6f,
                    labelPaint,
                )
            }
            for (marker in markers) {
                val (mx, my) = stackedOffset(marker)
                drawCircle(
                    color = if (marker.problem) NeonAmber else NeonGreen,
                    radius = trainR,
                    center = Offset(mx.toFloat(), my.toFloat()),
                )
            }
        }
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
