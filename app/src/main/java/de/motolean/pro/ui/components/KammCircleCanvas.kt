package de.motolean.pro.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.motolean.pro.ui.theme.GripGreen
import de.motolean.pro.ui.theme.PureWhite
import de.motolean.pro.ui.theme.SportRed
import de.motolean.pro.ui.theme.StrokeSubtle
import de.motolean.pro.ui.theme.TelemetryCyan
import de.motolean.pro.ui.theme.TextMuted
import de.motolean.pro.ui.theme.WarnAmber
import kotlin.math.hypot
import kotlin.math.min

/**
 * Friction circle (Kamm'scher Kreis) plotting combined lateral and longitudinal G-force.
 * Top = acceleration (+gLon), Bottom = braking (-gLon), Left/Right = cornering G (±gLat).
 */
@Composable
fun KammCircleCanvas(
    gLat: Float,
    gLon: Float,
    trail: List<Pair<Float, Float>>,
    maxG: Float = 1.5f,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val r = min(w, h) * 0.42f
        val c = Offset(w / 2f, h / 2f)

        // Concentric G rings (0.5G, 1.0G, 1.5G)
        val rings = listOf(0.5f, 1.0f, maxG)
        rings.forEachIndexed { idx, gVal ->
            val rr = r * (gVal / maxG)
            drawCircle(
                color = if (idx == 2) StrokeSubtle else StrokeSubtle.copy(alpha = 0.5f),
                radius = rr,
                center = c,
                style = Stroke(width = if (idx == 1) 1.5.dp.toPx() else 1.dp.toPx())
            )
        }

        // Crosshairs
        drawLine(
            color = StrokeSubtle.copy(alpha = 0.65f),
            start = Offset(c.x - r, c.y),
            end = Offset(c.x + r, c.y),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = StrokeSubtle.copy(alpha = 0.65f),
            start = Offset(c.x, c.y - r),
            end = Offset(c.x, c.y + r),
            strokeWidth = 1.dp.toPx()
        )

        val labelPaint = Paint().apply {
            color = TextMuted.toArgb()
            textSize = 9.sp.toPx()
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        drawContext.canvas.nativeCanvas.drawText("GAS", c.x, c.y - r - 4.dp.toPx(), labelPaint)
        drawContext.canvas.nativeCanvas.drawText("BREMSEN", c.x, c.y + r + 10.dp.toPx(), labelPaint)
        drawContext.canvas.nativeCanvas.drawText("1.0G", c.x + r * (1f / maxG), c.y - 4.dp.toPx(), labelPaint)

        // Trail dots fading oldest -> newest
        if (trail.size > 1) {
            val n = trail.size
            for (i in 0 until n) {
                val (tl, tn) = trail[i]
                val frac = (i + 1).toFloat() / n
                val px = c.x + (tl / maxG).coerceIn(-1f, 1f) * r
                val py = c.y - (tn / maxG).coerceIn(-1f, 1f) * r
                drawCircle(
                    color = TelemetryCyan.copy(alpha = frac * 0.45f),
                    radius = (1.5f + frac * 2f).dp.toPx(),
                    center = Offset(px, py)
                )
            }
        }

        // Vector line + live G dot
        val total = hypot(gLat, gLon)
        val dotColor = when {
            total >= 1.15f -> SportRed
            total >= 0.8f -> WarnAmber
            else -> GripGreen
        }
        val dx = (gLat / maxG).coerceIn(-1f, 1f) * r
        val dy = -(gLon / maxG).coerceIn(-1f, 1f) * r
        val tip = Offset(c.x + dx, c.y + dy)

        drawLine(
            color = dotColor.copy(alpha = 0.7f),
            start = c,
            end = tip,
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawCircle(color = dotColor.copy(alpha = 0.3f), radius = 10.dp.toPx(), center = tip)
        drawCircle(color = dotColor, radius = 5.5.dp.toPx(), center = tip)
        drawCircle(color = PureWhite, radius = 2.2.dp.toPx(), center = tip)
    }
}
