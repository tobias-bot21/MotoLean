package de.motolean.pro.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import de.motolean.pro.ui.theme.GripGreen
import de.motolean.pro.ui.theme.PureWhite
import de.motolean.pro.ui.theme.SportRed
import de.motolean.pro.ui.theme.StrokeSubtle
import de.motolean.pro.ui.theme.TelemetryCyan
import de.motolean.pro.ui.theme.WarnAmber
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * 2D bubble level visualizing deviation from calibrated upright zero position.
 */
@Composable
fun BubbleLevelCanvas(
    devRollDeg: Float,
    devPitchDeg: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val r = min(w, h) * 0.44f
        val c = Offset(w / 2f, h / 2f)

        val totalErr = hypot(devRollDeg, devPitchDeg)
        val bubbleColor = when {
            totalErr < 1.2f -> GripGreen
            totalErr < 3.5f -> WarnAmber
            else -> SportRed
        }

        drawCircle(color = Color(0xFF151B25), radius = r, center = c)
        drawCircle(color = StrokeSubtle, radius = r, center = c, style = Stroke(2.dp.toPx()))
        drawCircle(color = StrokeSubtle.copy(alpha = 0.6f), radius = r * 0.55f, center = c, style = Stroke(1.dp.toPx()))
        // Target center ring (±1.2° green zone)
        drawCircle(
            color = GripGreen.copy(alpha = if (totalErr < 1.2f) 0.9f else 0.4f),
            radius = r * 0.22f,
            center = c,
            style = Stroke(1.8.dp.toPx())
        )
        drawLine(StrokeSubtle, Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.dp.toPx())
        drawLine(StrokeSubtle, Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1.dp.toPx())

        // Map ±15° to circle edge
        val dx = (devRollDeg / 15f).coerceIn(-0.88f, 0.88f) * r
        val dy = -(devPitchDeg / 15f).coerceIn(-0.88f, 0.88f) * r
        val bPos = Offset(c.x + dx, c.y + dy)
        drawCircle(color = bubbleColor.copy(alpha = 0.28f), radius = 15.dp.toPx(), center = bPos)
        drawCircle(color = bubbleColor, radius = 9.dp.toPx(), center = bPos)
        drawCircle(color = PureWhite, radius = 3.dp.toPx(), center = bPos)
    }
}

/**
 * Simple side-profile schematic of a Quad Lock fork-stem mount showing the phone's tilt angle.
 */
@Composable
fun QuadLockSchematicCanvas(
    mountTiltDeg: Float,
    yawOffsetDeg: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val baseCenter = Offset(w * 0.45f, h * 0.78f)

        // Triple clamp & fork tubes (side view)
        drawLine(
            color = Color(0xFF475569),
            start = Offset(baseCenter.x - 10.dp.toPx(), h * 0.96f),
            end = Offset(baseCenter.x + 8.dp.toPx(), baseCenter.y - 6.dp.toPx()),
            strokeWidth = 7.dp.toPx(),
            cap = StrokeCap.Round
        )
        // Top triple clamp plate
        drawRoundRect(
            color = Color(0xFF334155),
            topLeft = Offset(baseCenter.x - 16.dp.toPx(), baseCenter.y - 12.dp.toPx()),
            size = Size(50.dp.toPx(), 10.dp.toPx()),
            cornerRadius = CornerRadius(4.dp.toPx())
        )
        // Quad Lock blue lever stem accent
        drawCircle(color = TelemetryCyan, radius = 5.dp.toPx(), center = Offset(baseCenter.x + 9.dp.toPx(), baseCenter.y - 15.dp.toPx()))

        // Vertical reference line
        drawLine(
            color = StrokeSubtle,
            start = Offset(baseCenter.x + 9.dp.toPx(), baseCenter.y - 15.dp.toPx()),
            end = Offset(baseCenter.x + 9.dp.toPx(), h * 0.14f),
            strokeWidth = 1.dp.toPx()
        )

        // Phone body tilted toward rider by mountTiltDeg (0° vertical, 90° flat)
        val pivot = Offset(baseCenter.x + 9.dp.toPx(), baseCenter.y - 18.dp.toPx())
        rotate(degrees = mountTiltDeg.coerceIn(0f, 85f), pivot = pivot) {
            drawRoundRect(
                color = PureWhite.copy(alpha = 0.9f),
                topLeft = Offset(pivot.x - 4.dp.toPx(), pivot.y - 54.dp.toPx()),
                size = Size(8.dp.toPx(), 54.dp.toPx()),
                cornerRadius = CornerRadius(3.dp.toPx())
            )
            // Screen glow edge facing rider (right side)
            drawLine(
                color = if (abs(yawOffsetDeg) > 10f) WarnAmber else SportRed,
                start = Offset(pivot.x + 4.dp.toPx(), pivot.y - 50.dp.toPx()),
                end = Offset(pivot.x + 4.dp.toPx(), pivot.y - 4.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}
