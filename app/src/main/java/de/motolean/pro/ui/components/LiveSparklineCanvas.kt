package de.motolean.pro.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import de.motolean.pro.ui.theme.SportRed
import de.motolean.pro.ui.theme.StrokeSubtle
import de.motolean.pro.ui.theme.TelemetryCyan
import de.motolean.pro.ui.theme.WarnAmber

@Composable
fun LiveSparklineCanvas(
    values: List<Float>,
    maxAbsAngle: Float = 55f,
    warningAngle: Float = 42f,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val midY = h / 2f

        // Zero line & warning lines
        drawLine(
            color = StrokeSubtle,
            start = Offset(0f, midY),
            end = Offset(w, midY),
            strokeWidth = 1.dp.toPx()
        )
        val warnOffset = (warningAngle / maxAbsAngle).coerceIn(0.1f, 0.98f) * (h * 0.45f)
        drawLine(
            color = WarnAmber.copy(alpha = 0.35f),
            start = Offset(0f, midY - warnOffset),
            end = Offset(w, midY - warnOffset),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = WarnAmber.copy(alpha = 0.35f),
            start = Offset(0f, midY + warnOffset),
            end = Offset(w, midY + warnOffset),
            strokeWidth = 1.dp.toPx()
        )

        if (values.size < 2) return@Canvas

        val linePath = Path()
        val fillPath = Path()
        val stepX = w / (values.size - 1).coerceAtLeast(1)

        values.forEachIndexed { idx, v ->
            val x = idx * stepX
            val norm = (v / maxAbsAngle).coerceIn(-1f, 1f)
            val y = midY - norm * (h * 0.45f)
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, midY)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, midY)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(SportRed.copy(alpha = 0.25f), TelemetryCyan.copy(alpha = 0.12f))
            )
        )
        drawPath(
            path = linePath,
            brush = Brush.verticalGradient(
                colors = listOf(SportRed, TelemetryCyan)
            ),
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
