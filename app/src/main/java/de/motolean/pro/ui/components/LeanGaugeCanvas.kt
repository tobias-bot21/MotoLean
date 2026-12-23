package de.motolean.pro.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.motolean.pro.ui.theme.GripGreen
import de.motolean.pro.ui.theme.PureWhite
import de.motolean.pro.ui.theme.SportRed
import de.motolean.pro.ui.theme.StrokeSubtle
import de.motolean.pro.ui.theme.TelemetryCyan
import de.motolean.pro.ui.theme.TextMuted
import de.motolean.pro.ui.theme.TextSecondary
import de.motolean.pro.ui.theme.WarnAmber
import de.motolean.pro.util.FormatUtils
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
fun LeanGaugeCanvas(
    leanDeg: Float,
    peakLeftDeg: Float,
    peakRightDeg: Float,
    maxGaugeAngleDeg: Int,
    warningAngleDeg: Float,
    alarmAngleDeg: Float,
    showDecimals: Boolean,
    highContrast: Boolean,
    alertLevel: Int,
    modifier: Modifier = Modifier
) {
    val maxAng = maxGaugeAngleDeg.toFloat().coerceIn(45f, 65f)
    val smoothLean by animateFloatAsState(
        targetValue = leanDeg.coerceIn(-maxAng, maxAng),
        animationSpec = tween(durationMillis = 55),
        label = "lean_smooth"
    )
    val absLean = abs(smoothLean)
    val activeColor = when {
        alertLevel >= 2 || absLean >= alarmAngleDeg -> SportRed
        alertLevel == 1 || absLean >= warningAngleDeg -> WarnAmber
        absLean < 3f -> TelemetryCyan
        else -> GripGreen
    }

    val directionLabel = when {
        leanDeg < -2.0f -> "◀ LINKS"
        leanDeg > 2.0f -> "RECHTS ▶"
        else -> "GERADE"
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val radius = min(w * 0.44f, h * 0.78f)
            val center = Offset(w / 2f, h * 0.80f)
            val arcTopLeft = Offset(center.x - radius, center.y - radius)
            val arcSize = Size(radius * 2f, radius * 2f)
            val sweepHalf = 74f // ±74° visual span for clean legibility

            // Ambient danger halo glow when leaning hard
            if (absLean > 12f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(activeColor.copy(alpha = if (alertLevel >= 2) 0.24f else 0.11f), Color.Transparent),
                        center = Offset(center.x, center.y - radius * 0.35f),
                        radius = radius * 0.95f
                    ),
                    radius = radius * 0.95f,
                    center = Offset(center.x, center.y - radius * 0.35f)
                )
            }

            // Track background arc
            val trackStroke = if (highContrast) 22.dp.toPx() else 18.dp.toPx()
            drawArc(
                color = if (highContrast) Color(0xFF232936) else Color(0xFF1A212D),
                startAngle = 270f - sweepHalf,
                sweepAngle = sweepHalf * 2f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = trackStroke, cap = StrokeCap.Round)
            )

            // Warning & alarm zone outer indicator strips
            val warnStart = (warningAngleDeg / maxAng) * sweepHalf
            val alarmStart = (alarmAngleDeg / maxAng) * sweepHalf
            val zoneRadius = radius + trackStroke * 0.68f
            val zoneTL = Offset(center.x - zoneRadius, center.y - zoneRadius)
            val zoneSize = Size(zoneRadius * 2f, zoneRadius * 2f)
            if (alarmStart > warnStart) {
                // Left warn/alarm
                drawArc(
                    color = WarnAmber.copy(alpha = 0.65f),
                    startAngle = 270f - alarmStart,
                    sweepAngle = alarmStart - warnStart,
                    useCenter = false,
                    topLeft = zoneTL,
                    size = zoneSize,
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Butt)
                )
                drawArc(
                    color = SportRed.copy(alpha = 0.85f),
                    startAngle = 270f - sweepHalf,
                    sweepAngle = (sweepHalf - alarmStart).coerceAtLeast(1f),
                    useCenter = false,
                    topLeft = zoneTL,
                    size = zoneSize,
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                )
                // Right warn/alarm
                drawArc(
                    color = WarnAmber.copy(alpha = 0.65f),
                    startAngle = 270f + warnStart,
                    sweepAngle = alarmStart - warnStart,
                    useCenter = false,
                    topLeft = zoneTL,
                    size = zoneSize,
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Butt)
                )
                drawArc(
                    color = SportRed.copy(alpha = 0.85f),
                    startAngle = 270f + alarmStart,
                    sweepAngle = (sweepHalf - alarmStart).coerceAtLeast(1f),
                    useCenter = false,
                    topLeft = zoneTL,
                    size = zoneSize,
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Active live lean sweep arc from 0° (top center)
            val sweepAngle = (smoothLean / maxAng) * sweepHalf
            if (abs(sweepAngle) > 0.5f) {
                drawArc(
                    color = activeColor,
                    startAngle = 270f,
                    sweepAngle = sweepAngle,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = trackStroke, cap = StrokeCap.Round)
                )
            }

            // Tick marks every 5°, bold ticks & labels every 10°
            val textPaint = Paint().apply {
                color = (if (highContrast) PureWhite else TextSecondary).toArgb()
                textSize = 11.5.sp.toPx()
                textAlign = Paint.Align.CENTER
                isAntiAlias = true
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }

            var deg = -maxGaugeAngleDeg
            while (deg <= maxGaugeAngleDeg) {
                val frac = deg.toFloat() / maxAng
                val visualDeg = 270f + frac * sweepHalf
                val rad = visualDeg * (PI / 180.0)
                val isMajor = deg % 10 == 0
                val innerR = radius - trackStroke * (if (isMajor) 0.92f else 0.72f)
                val outerR = radius - trackStroke * 0.54f
                val start = Offset(
                    center.x + (cos(rad) * innerR).toFloat(),
                    center.y + (sin(rad) * innerR).toFloat()
                )
                val end = Offset(
                    center.x + (cos(rad) * outerR).toFloat(),
                    center.y + (sin(rad) * outerR).toFloat()
                )
                drawLine(
                    color = when {
                        deg == 0 -> TelemetryCyan
                        abs(deg) >= alarmAngleDeg -> SportRed.copy(alpha = 0.9f)
                        isMajor -> PureWhite.copy(alpha = 0.72f)
                        else -> StrokeSubtle
                    },
                    start = start,
                    end = end,
                    strokeWidth = if (deg == 0) 3.dp.toPx() else if (isMajor) 2.2.dp.toPx() else 1.2.dp.toPx(),
                    cap = StrokeCap.Round
                )

                if (isMajor && deg != 0) {
                    val labelR = radius - trackStroke * 1.62f
                    val lx = center.x + (cos(rad) * labelR).toFloat()
                    val ly = center.y + (sin(rad) * labelR).toFloat() + textPaint.textSize * 0.36f
                    drawContext.canvas.nativeCanvas.drawText(
                        "${abs(deg)}",
                        lx,
                        ly,
                        textPaint
                    )
                }
                deg += 5
            }

            // Peak LEFT & RIGHT ghost markers on the track
            if (peakLeftDeg > 1f) {
                val clamped = peakLeftDeg.coerceAtMost(maxAng)
                val visDeg = 270f - (clamped / maxAng) * sweepHalf
                val rad = visDeg * (PI / 180.0)
                val marker = Offset(
                    center.x + (cos(rad) * radius).toFloat(),
                    center.y + (sin(rad) * radius).toFloat()
                )
                drawCircle(color = PureWhite, radius = 6.dp.toPx(), center = marker)
                drawCircle(color = TelemetryCyan, radius = 3.5.dp.toPx(), center = marker)
            }
            if (peakRightDeg > 1f) {
                val clamped = peakRightDeg.coerceAtMost(maxAng)
                val visDeg = 270f + (clamped / maxAng) * sweepHalf
                val rad = visDeg * (PI / 180.0)
                val marker = Offset(
                    center.x + (cos(rad) * radius).toFloat(),
                    center.y + (sin(rad) * radius).toFloat()
                )
                drawCircle(color = PureWhite, radius = 6.dp.toPx(), center = marker)
                drawCircle(color = SportRed, radius = 3.5.dp.toPx(), center = marker)
            }

            // Subtle bike silhouette tilting smoothly around bottom hub
            val bikePivot = Offset(center.x, center.y - 4.dp.toPx())
            rotate(degrees = smoothLean, pivot = bikePivot) {
                // Ground-to-head mast line
                drawLine(
                    color = activeColor.copy(alpha = 0.35f),
                    start = bikePivot,
                    end = Offset(bikePivot.x, bikePivot.y - radius * 0.48f),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                // Small motorcycle triangle pointer at tip
                val pointer = Path().apply {
                    moveTo(bikePivot.x, bikePivot.y - radius * 0.56f)
                    lineTo(bikePivot.x - 5.dp.toPx(), bikePivot.y - radius * 0.46f)
                    lineTo(bikePivot.x + 5.dp.toPx(), bikePivot.y - radius * 0.46f)
                    close()
                }
                drawPath(pointer, color = activeColor)
            }

            // Top center zero reference chevron
            val zeroTip = Offset(center.x, center.y - radius - trackStroke * 0.62f)
            val zeroPath = Path().apply {
                moveTo(zeroTip.x, zeroTip.y + 7.dp.toPx())
                lineTo(zeroTip.x - 5.dp.toPx(), zeroTip.y - 2.dp.toPx())
                lineTo(zeroTip.x + 5.dp.toPx(), zeroTip.y - 2.dp.toPx())
                close()
            }
            drawPath(zeroPath, color = TelemetryCyan)

            // Horizontal baseline
            drawLine(
                color = StrokeSubtle.copy(alpha = 0.6f),
                start = Offset(center.x - radius * 0.88f, center.y),
                end = Offset(center.x + radius * 0.88f, center.y),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Crisp center numeric hero readout + side Peak badges
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = directionLabel,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = activeColor,
                letterSpacing = 1.6.sp
            )
            Text(
                text = FormatUtils.formatDeg(abs(leanDeg), showDecimals),
                fontSize = if (showDecimals) 64.sp else 74.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                color = if (alertLevel >= 2) SportRed else PureWhite,
                letterSpacing = (-2.5).sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "MAX L ",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMuted
                )
                Text(
                    text = FormatUtils.formatDeg(peakLeftDeg, showDecimals),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    color = TelemetryCyan
                )
                Spacer(modifier = Modifier.width(22.dp))
                Text(
                    text = "MAX R ",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMuted
                )
                Text(
                    text = FormatUtils.formatDeg(peakRightDeg, showDecimals),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    color = SportRed
                )
            }
        }
    }
}
