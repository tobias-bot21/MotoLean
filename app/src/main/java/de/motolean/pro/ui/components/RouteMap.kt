package de.motolean.pro.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.motolean.pro.analysis.RouteGeometry
import de.motolean.pro.analysis.RoutePoint
import de.motolean.pro.model.AppSettings
import de.motolean.pro.model.TelemetrySample
import de.motolean.pro.ui.theme.PureWhite
import de.motolean.pro.ui.theme.SportRed
import de.motolean.pro.ui.theme.StrokeSubtle
import de.motolean.pro.ui.theme.TelemetryCyan
import de.motolean.pro.ui.theme.TextSecondary
import de.motolean.pro.util.FormatUtils
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.pow

private data class RouteTransform(val cx: Double, val cy: Double, val pixelsPerMeter: Double, val center: Offset) {
    fun point(east: Double, north: Double): Offset =
        Offset(center.x + ((east - cx) * pixelsPerMeter).toFloat(), center.y - ((north - cy) * pixelsPerMeter).toFloat())
    fun point(p: RoutePoint): Offset = point(p.eastM, p.northM)
}

private fun transform(g: RouteGeometry, width: Float, height: Float, zoom: Float, pan: Offset): RouteTransform {
    val fit = min((width * 0.82) / g.widthM, (height * 0.82) / g.heightM).coerceAtLeast(0.000001)
    return RouteTransform((g.minEast + g.maxEast) / 2.0, (g.minNorth + g.maxNorth) / 2.0,
        fit * zoom, Offset(width / 2f, height / 2f) + pan)
}

private fun gridSpacing(desired: Double): Double {
    val power = 10.0.pow(floor(log10(desired.coerceAtLeast(0.1))))
    return listOf(power, power * 2, power * 5, power * 10).firstOrNull { it >= desired } ?: power
}

private fun leanColor(lean: Float): Color {
    val mid = Color(0xFF8994A6)
    return lerp(mid, if (lean < 0f) TelemetryCyan else Color(0xFFFF9867), (abs(lean) / 45f).coerceIn(0f, 1f))
}

@Composable
fun RouteMap(
    geometry: RouteGeometry,
    samples: List<TelemetrySample>,
    selectedIndex: Int?,
    onSelect: (Int) -> Unit,
    settings: AppSettings
) {
    var zoom by remember(geometry) { mutableFloatStateOf(1f) }
    var pan by remember(geometry) { mutableStateOf(Offset.Zero) }
    var bounds by remember(geometry) { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val scaleMeters = if (bounds.width > 0 && bounds.height > 0) {
        val scale = transform(geometry, bounds.width.toFloat(), bounds.height.toFloat(), zoom, pan).pixelsPerMeter
        gridSpacing(with(density) { 58.dp.toPx() } / scale)
    } else 1.0
    val scaleLabel = when {
        scaleMeters >= 1000 -> "${scaleMeters / 1000} km"
        scaleMeters >= 1 -> "${scaleMeters.toInt()} m"
        else -> "${(scaleMeters * 100).toInt()} cm"
    }
    val selected = selectedIndex?.let { i -> samples.getOrNull(i) }
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Box(
            modifier = Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(15.dp))
                .background(Color(0xFF0A111B))
        ) {
            Canvas(
                Modifier.fillMaxSize().onSizeChanged { bounds = it }
                    .pointerInput(geometry, zoom, pan) {
                        detectTapGestures { tap ->
                            val tr = transform(geometry, size.width.toFloat(), size.height.toFloat(), zoom, pan)
                            val nearest = geometry.points.minByOrNull { (tr.point(it) - tap).getDistance() }
                            if (nearest != null && (tr.point(nearest) - tap).getDistance() <= 44.dp.toPx()) {
                                onSelect(nearest.sampleIndex)
                            }
                        }
                    }
                    .pointerInput(geometry) {
                        detectTransformGestures { centroid, drag, factor, _ ->
                            val next = (zoom * factor).coerceIn(1f, 24f)
                            val ratio = next / zoom
                            val center = Offset(size.width / 2f, size.height / 2f)
                            pan = centroid - center - (centroid - center - pan) * ratio + drag
                            zoom = next
                            if (zoom == 1f) pan = Offset.Zero
                            else pan = Offset(pan.x.coerceIn(-size.width * zoom, size.width * zoom),
                                pan.y.coerceIn(-size.height * zoom, size.height * zoom))
                        }
                    }
            ) {
                val tr = transform(geometry, size.width, size.height, zoom, pan)
                val gridM = gridSpacing(58.dp.toPx() / tr.pixelsPerMeter)
                val gridPx = (gridM * tr.pixelsPerMeter).toFloat().coerceAtLeast(12f)
                val anchor = tr.point(0.0, 0.0)
                var x = ((anchor.x % gridPx) + gridPx) % gridPx
                while (x < size.width) {
                    drawLine(StrokeSubtle.copy(alpha = 0.42f), Offset(x, 0f), Offset(x, size.height), 1f)
                    x += gridPx
                }
                var y = ((anchor.y % gridPx) + gridPx) % gridPx
                while (y < size.height) {
                    drawLine(StrokeSubtle.copy(alpha = 0.42f), Offset(0f, y), Offset(size.width, y), 1f)
                    y += gridPx
                }
                var prev: RoutePoint? = null
                for (p in geometry.points) {
                    val before = prev
                    val pos = tr.point(p)
                    if (before != null && p.connect) {
                        drawLine(Color(0xFF02070C), tr.point(before), pos, 7.dp.toPx(), StrokeCap.Round)
                        val representative = if (abs(before.leanDeg) > abs(p.leanDeg)) before.leanDeg else p.leanDeg
                        drawLine(leanColor(representative), tr.point(before), pos, 4.dp.toPx(), StrokeCap.Round)
                    } else drawCircle(leanColor(p.leanDeg), 2.5.dp.toPx(), pos)
                    prev = p
                }
                val start = tr.point(geometry.points.first())
                val end = tr.point(geometry.points.last())
                drawCircle(Color(0xFF101722), 7.dp.toPx(), start)
                drawCircle(TelemetryCyan, 4.5.dp.toPx(), start)
                drawCircle(Color(0xFF101722), 7.dp.toPx(), end)
                drawCircle(PureWhite, 4.5.dp.toPx(), end)
                selectedIndex?.takeIf { samples.getOrNull(it)?.gpsOk == true }?.let { idx ->
                    // Find the closest retained sample in index space (not across a GPS gap).
                    val chosen = geometry.points.minByOrNull { abs(it.sampleIndex - idx) }
                    if (chosen != null && abs(chosen.sampleIndex - idx) <= 20) {
                        val pos = tr.point(chosen)
                        drawCircle(PureWhite.copy(alpha = 0.3f), 11.dp.toPx(), pos)
                        drawCircle(PureWhite, 5.dp.toPx(), pos)
                    }
                }
                // Visible metric scale (grid spacing).
                val barY = size.height - 18.dp.toPx()
                val left = 14.dp.toPx()
                drawLine(PureWhite, Offset(left, barY), Offset(left + gridPx, barY), 2.dp.toPx())
                drawLine(PureWhite, Offset(left, barY - 5.dp.toPx()), Offset(left, barY), 2.dp.toPx())
                drawLine(PureWhite, Offset(left + gridPx, barY - 5.dp.toPx()), Offset(left + gridPx, barY), 2.dp.toPx())

            }
            Text("N ↑", color = PureWhite, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp))
            Text(scaleLabel, color = TextSecondary, fontSize = 9.sp,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 23.dp))
            Row(Modifier.align(Alignment.BottomEnd).padding(7.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = { zoom = (zoom / 1.5f).coerceAtLeast(1f); if (zoom == 1f) pan = Offset.Zero }) { Text("−") }
                OutlinedButton(onClick = { zoom = (zoom * 1.5f).coerceAtMost(24f) }) { Text("+") }
                OutlinedButton(onClick = { zoom = 1f; pan = Offset.Zero }) { Text("Fit") }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("● Links", color = TelemetryCyan, fontSize = 11.sp)
            Text("● Gerade", color = Color(0xFF8994A6), fontSize = 11.sp)
            Text("● Rechts", color = Color(0xFFFF9867), fontSize = 11.sp)
        }
        Text("Farbintensität = Schräglagenbetrag · ohne Straßenkarte · antippen zum Prüfen",
            color = TextSecondary, fontSize = 11.sp)
        if (selected != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricMiniBox("Zeit", FormatUtils.formatDuration(selected.tMs), PureWhite, modifier = Modifier.weight(1f))
                MetricMiniBox("Lean", FormatUtils.formatDeg(selected.leanDeg, true), leanColor(selected.leanDeg), modifier = Modifier.weight(1f))
                MetricMiniBox("Tempo", if (selected.speedOk) FormatUtils.formatSpeed(selected.speedMs, settings.speedUnit.factorFromMs) else "–",
                    PureWhite, settings.speedUnit.label, Modifier.weight(1f))
            }
        }
    }
}
