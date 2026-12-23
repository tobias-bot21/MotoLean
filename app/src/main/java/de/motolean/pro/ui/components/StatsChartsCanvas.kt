package de.motolean.pro.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.motolean.pro.model.TelemetrySample
import de.motolean.pro.ui.theme.PureWhite
import de.motolean.pro.ui.theme.SportRed
import de.motolean.pro.ui.theme.StrokeSubtle
import de.motolean.pro.ui.theme.TelemetryCyan
import de.motolean.pro.ui.theme.TextMuted
import de.motolean.pro.ui.theme.TextSecondary
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Mirrored left vs. right lean angle distribution histogram in 10° buckets:
 * 0-10°, 10-20°, 20-30°, 30-40°, 40-50°, 50°+
 */
@Composable
fun LeanHistogramCanvas(
    leftBins: List<Int>,
    rightBins: List<Int>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val labels = listOf("0–10°", "10–20°", "20–30°", "30–40°", "40–50°", "50°+")
        val rowCount = 6
        val rowH = size.height / rowCount
        val centerX = size.width / 2f
        val centerGap = 28.dp.toPx()
        val maxBarW = (centerX - centerGap - 16.dp.toPx()).coerceAtLeast(20f)
        val totalSamples = (leftBins.sum() + rightBins.sum()).coerceAtLeast(1)
        val maxBin = max(leftBins.maxOrNull() ?: 1, rightBins.maxOrNull() ?: 1).coerceAtLeast(1)

        val labelPaint = Paint().apply {
            color = TextSecondary.toArgb()
            textSize = 10.sp.toPx()
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val pctPaint = Paint().apply {
            color = TextMuted.toArgb()
            textSize = 9.5.sp.toPx()
            isAntiAlias = true
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }

        for (i in 0 until rowCount) {
            val idx = rowCount - 1 - i // show deepest lean angles at top!
            val yCenter = i * rowH + rowH / 2f
            val barH = rowH * 0.56f
            val lCount = leftBins.getOrElse(idx) { 0 }
            val rCount = rightBins.getOrElse(idx) { 0 }
            val lW = (lCount.toFloat() / maxBin) * maxBarW
            val rW = (rCount.toFloat() / maxBin) * maxBarW

            // Left track & bar
            drawRoundRect(
                color = Color(0xFF1A212D),
                topLeft = Offset(centerX - centerGap - maxBarW, yCenter - barH / 2f),
                size = Size(maxBarW, barH),
                cornerRadius = CornerRadius(4.dp.toPx())
            )
            if (lW > 1f) {
                drawRoundRect(
                    color = TelemetryCyan,
                    topLeft = Offset(centerX - centerGap - lW, yCenter - barH / 2f),
                    size = Size(lW, barH),
                    cornerRadius = CornerRadius(4.dp.toPx())
                )
            }

            // Right track & bar
            drawRoundRect(
                color = Color(0xFF1A212D),
                topLeft = Offset(centerX + centerGap, yCenter - barH / 2f),
                size = Size(maxBarW, barH),
                cornerRadius = CornerRadius(4.dp.toPx())
            )
            if (rW > 1f) {
                drawRoundRect(
                    color = SportRed,
                    topLeft = Offset(centerX + centerGap, yCenter - barH / 2f),
                    size = Size(rW, barH),
                    cornerRadius = CornerRadius(4.dp.toPx())
                )
            }

            drawContext.canvas.nativeCanvas.drawText(
                labels[idx],
                centerX,
                yCenter + labelPaint.textSize * 0.35f,
                labelPaint
            )

            // Small percentage values near outer edges
            val lPct = (lCount * 100f / totalSamples).roundToInt()
            val rPct = (rCount * 100f / totalSamples).roundToInt()
            if (lPct > 0) {
                pctPaint.textAlign = Paint.Align.RIGHT
                drawContext.canvas.nativeCanvas.drawText(
                    "$lPct%",
                    centerX - centerGap - lW - 3.dp.toPx(),
                    yCenter + pctPaint.textSize * 0.35f,
                    pctPaint
                )
            }
            if (rPct > 0) {
                pctPaint.textAlign = Paint.Align.LEFT
                drawContext.canvas.nativeCanvas.drawText(
                    "$rPct%",
                    centerX + centerGap + rW + 3.dp.toPx(),
                    yCenter + pctPaint.textSize * 0.35f,
                    pctPaint
                )
            }
        }
    }
}

/**
 * Interactive telemetry timeline plot showing lean angle (left cyan / right red) over ride time.
 * Supports tap/drag scrubbing to inspect exact lean, speed and G-force at any moment.
 */
@Composable
fun RideTimelineCanvas(
    samples: List<TelemetrySample>,
    scrubIndex: Int?,
    onScrubChange: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(samples) {
                detectTapGestures { offset ->
                    if (samples.isNotEmpty()) {
                        val frac = (offset.x / size.width).coerceIn(0f, 1f)
                        onScrubChange((frac * (samples.size - 1)).roundToInt())
                    }
                }
            }
            .pointerInput(samples) {
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, _ ->
                        if (samples.isNotEmpty()) {
                            val frac = (change.position.x / size.width).coerceIn(0f, 1f)
                            onScrubChange((frac * (samples.size - 1)).roundToInt())
                        }
                    }
                )
            }
    ) {
        val w = size.width
        val h = size.height
        val midY = h / 2f
        val maxAbs = 58f

        // Horizontal grid lines (+40, +20, 0, -20, -40)
        listOf(-40f, -20f, 0f, 20f, 40f).forEach { deg ->
            val y = midY - (deg / maxAbs) * (h * 0.44f)
            drawLine(
                color = if (deg == 0f) StrokeSubtle else StrokeSubtle.copy(alpha = 0.4f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = if (deg == 0f) 1.5.dp.toPx() else 0.8.dp.toPx()
            )
        }

        if (samples.size < 2) return@Canvas

        // Downsample smoothly for huge rides (> 400 pts)
        val stride = (samples.size / 300).coerceAtLeast(1)
        val linePath = Path()
        val fillPath = Path()
        var first = true

        var i = 0
        while (i < samples.size) {
            val s = samples[i]
            val x = (i.toFloat() / (samples.size - 1).coerceAtLeast(1)) * w
            val y = midY - (s.leanDeg / maxAbs).coerceIn(-1f, 1f) * (h * 0.44f)
            if (first) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, midY)
                fillPath.lineTo(x, y)
                first = false
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
            i += stride
        }
        val last = samples.last()
        val lastY = midY - (last.leanDeg / maxAbs).coerceIn(-1f, 1f) * (h * 0.44f)
        linePath.lineTo(w, lastY)
        fillPath.lineTo(w, lastY)
        fillPath.lineTo(w, midY)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(SportRed.copy(alpha = 0.25f), Color.Transparent, TelemetryCyan.copy(alpha = 0.22f))
            )
        )
        drawPath(
            path = linePath,
            brush = Brush.verticalGradient(
                colors = listOf(SportRed, PureWhite.copy(alpha = 0.8f), TelemetryCyan)
            ),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Active scrub cursor
        scrubIndex?.coerceIn(0, samples.lastIndex)?.let { idx ->
            val sx = (idx.toFloat() / (samples.size - 1).coerceAtLeast(1)) * w
            val sy = midY - (samples[idx].leanDeg / maxAbs).coerceIn(-1f, 1f) * (h * 0.44f)
            drawLine(
                color = PureWhite.copy(alpha = 0.85f),
                start = Offset(sx, 0f),
                end = Offset(sx, h),
                strokeWidth = 1.2.dp.toPx()
            )
            drawCircle(
                color = if (samples[idx].leanDeg >= 0f) SportRed else TelemetryCyan,
                radius = 5.5.dp.toPx(),
                center = Offset(sx, sy)
            )
            drawCircle(
                color = PureWhite,
                radius = 2.2.dp.toPx(),
                center = Offset(sx, sy)
            )
        }
    }
}

/**
 * Scatter plot of all recorded G-force points for a ride (Kamm'scher Kreis envelope).
 */
@Composable
fun RideGScatterCanvas(
    samples: List<TelemetrySample>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val r = (size.minDimension * 0.42f)
        val c = Offset(size.width / 2f, size.height / 2f)
        val maxG = 1.5f

        listOf(0.5f, 1.0f, 1.5f).forEachIndexed { idx, g ->
            drawCircle(
                color = if (idx == 2) StrokeSubtle else StrokeSubtle.copy(alpha = 0.45f),
                radius = r * (g / maxG),
                center = c,
                style = Stroke(1.dp.toPx())
            )
        }
        drawLine(StrokeSubtle.copy(alpha = 0.5f), Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.dp.toPx())
        drawLine(StrokeSubtle.copy(alpha = 0.5f), Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1.dp.toPx())

        val stride = (samples.size / 350).coerceAtLeast(1)
        var i = 0
        while (i < samples.size) {
            val s = samples[i]
            val px = c.x + (s.gLat / maxG).coerceIn(-1f, 1f) * r
            val py = c.y - (s.gLon / maxG).coerceIn(-1f, 1f) * r
            val col = if (s.gLon < -0.35f) SportRed.copy(alpha = 0.55f) else TelemetryCyan.copy(alpha = 0.5f)
            drawCircle(color = col, radius = 2.5.dp.toPx(), center = Offset(px, py))
            i += stride
        }
    }
}
