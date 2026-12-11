package com.ukrailtracker.localtimetable.ui.explore

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.ukrailtracker.localtimetable.domain.route.SegmentSeverity
import com.ukrailtracker.localtimetable.domain.route.StripLayout
import com.ukrailtracker.localtimetable.ui.theme.NeonAmber
import com.ukrailtracker.localtimetable.ui.theme.NeonCyan
import com.ukrailtracker.localtimetable.ui.theme.NeonGreen
import com.ukrailtracker.localtimetable.ui.theme.NeonMagenta
import com.ukrailtracker.localtimetable.ui.theme.NeonMuted
import kotlin.math.hypot

private val SegmentStroke = Color(0xFF5A7A9A)

@Composable
fun RouteStripCanvas(
    layout: StripLayout,
    focusCrs: String?,
    selectedGuid: String?,
    onTrainClick: (serviceGuid: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val widthDp = with(density) { layout.width.toFloat().toDp() }
    val heightDp = with(density) { layout.height.toFloat().toDp().coerceAtLeast(160.dp) }

    Canvas(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .width(widthDp)
            .height(heightDp)
            .pointerInput(layout, selectedGuid) {
                detectTapGestures { offset ->
                    val hit = layout.markers.minByOrNull { marker ->
                        hypot(marker.x - offset.x, marker.y - offset.y)
                    } ?: return@detectTapGestures
                    if (hypot(hit.x - offset.x, hit.y - offset.y) <= 28f) {
                        onTrainClick(hit.serviceGuid)
                    }
                }
            },
    ) {
        for (segment in layout.segments) {
            drawLine(
                color = SegmentStroke,
                start = Offset(segment.x1.toFloat(), segment.y.toFloat()),
                end = Offset(segment.x2.toFloat(), segment.y.toFloat()),
                strokeWidth = 6f,
                cap = StrokeCap.Round,
            )
        }
        for (spur in layout.sideBranches) {
            val spurY = spur.stations.firstOrNull()?.y ?: spur.fromY
            drawLine(
                color = SegmentStroke,
                start = Offset(spur.fromX.toFloat(), spur.fromY.toFloat()),
                end = Offset(spur.fromX.toFloat(), spurY.toFloat()),
                strokeWidth = 4f,
                cap = StrokeCap.Round,
            )
            for (segment in spur.segments) {
                drawLine(
                    color = SegmentStroke,
                    start = Offset(segment.x1.toFloat(), segment.y.toFloat()),
                    end = Offset(segment.x2.toFloat(), segment.y.toFloat()),
                    strokeWidth = 4f,
                    cap = StrokeCap.Round,
                )
            }
            for (station in spur.stations) {
                drawCircle(
                    color = NeonMuted,
                    radius = 5f,
                    center = Offset(station.x.toFloat(), station.y.toFloat()),
                )
            }
        }
        for (station in layout.stations) {
            val focused = station.crs.equals(focusCrs, ignoreCase = true)
            drawCircle(
                color = if (focused) NeonGreen else NeonCyan,
                radius = if (focused) 8f else 7f,
                center = Offset(station.x.toFloat(), station.y.toFloat()),
            )
            drawContext.canvas.nativeCanvas.drawText(
                station.crs,
                station.x.toFloat(),
                station.y.toFloat() + 22f,
                android.graphics.Paint().apply {
                    color = if (focused) {
                        android.graphics.Color.parseColor("#3DDC97")
                    } else {
                        android.graphics.Color.parseColor("#8AA4C8")
                    }
                    textAlign = android.graphics.Paint.Align.CENTER
                    textSize = 22f
                    isAntiAlias = true
                },
            )
        }
        for (marker in layout.markers) {
            val fill = when (marker.severity) {
                SegmentSeverity.OnTime -> NeonGreen
                SegmentSeverity.Minor -> NeonAmber
                SegmentSeverity.Severe -> NeonMagenta
            }
            val selected = marker.serviceGuid == selectedGuid
            withTransform({
                translate(marker.x.toFloat(), marker.y.toFloat())
                rotate(degrees = Math.toDegrees(marker.angle).toFloat(), pivot = Offset.Zero)
            }) {
                val path = Path().apply {
                    moveTo(-8f, -5f)
                    lineTo(12f, 0f)
                    lineTo(-8f, 5f)
                    close()
                }
                drawPath(path, color = fill)
                if (selected) {
                    drawPath(path, color = NeonCyan, style = Stroke(width = 2f))
                }
            }
        }
    }
}
