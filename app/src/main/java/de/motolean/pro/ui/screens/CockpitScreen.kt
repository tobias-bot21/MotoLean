package de.motolean.pro.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.motolean.pro.model.AppSettings
import de.motolean.pro.model.CalibrationData
import de.motolean.pro.model.CockpitWidgetMode
import de.motolean.pro.model.LiveTelemetry
import de.motolean.pro.model.RecordingState
import de.motolean.pro.ui.components.KammCircleCanvas
import de.motolean.pro.ui.components.LeanGaugeCanvas
import de.motolean.pro.ui.components.LiveSparklineCanvas
import de.motolean.pro.ui.components.MetricMiniBox
import de.motolean.pro.ui.components.StatusPill
import de.motolean.pro.ui.components.TelemetryCard
import de.motolean.pro.ui.theme.BgObsidian
import de.motolean.pro.ui.theme.GripGreen
import de.motolean.pro.ui.theme.PureWhite
import de.motolean.pro.ui.theme.SportRed
import de.motolean.pro.ui.theme.StrokeSubtle
import de.motolean.pro.ui.theme.SurfaceElevated
import de.motolean.pro.ui.theme.TelemetryCyan
import de.motolean.pro.ui.theme.TextMuted
import de.motolean.pro.ui.theme.TextPrimary
import de.motolean.pro.ui.theme.TextSecondary
import de.motolean.pro.ui.theme.WarnAmber
import de.motolean.pro.util.FormatUtils
import kotlin.math.abs

@Composable
fun CockpitScreen(
    telemetry: LiveTelemetry,
    settings: AppSettings,
    calibration: CalibrationData,
    recording: RecordingState,
    sparkline: List<Float>,
    kammTrail: List<Pair<Float, Float>>,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onQuickZero: () -> Unit,
    onResetPeaks: () -> Unit,
    onStartRecording: () -> Unit,
    onTogglePause: () -> Unit,
    onStopRecording: () -> Unit,
    onToggleDemo: () -> Unit,
    onRequestPermission: () -> Unit,
    hasLocationPermission: Boolean
) {
    val alarmBg by animateColorAsState(
        targetValue = when {
            telemetry.alertLevel >= 2 -> SportRed.copy(alpha = 0.14f)
            telemetry.alertLevel == 1 -> WarnAmber.copy(alpha = 0.08f)
            else -> Color.Transparent
        },
        animationSpec = tween(120),
        label = "alarm_bg"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .background(alarmBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Top Telemetry Status Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (recording.isRecording) {
                    StatusPill(
                        text = if (recording.isPaused) "PAUSE" else "REC ${FormatUtils.formatDuration(recording.elapsedMs)}",
                        color = if (recording.isPaused) WarnAmber else SportRed
                    )
                } else {
                    StatusPill(
                        text = when {
                            settings.demoModeEnabled -> "DEMO"
                            !telemetry.hasValidAttitude -> "SENSOR?"
                            telemetry.activeSensorName.startsWith("ACCELEROMETER") -> "STAND"
                            !calibration.isCalibrated -> "NULL?"
                            else -> "LIVE"
                        },
                        color = if (!settings.demoModeEnabled && telemetry.hasValidAttitude && calibration.isCalibrated &&
                            !telemetry.activeSensorName.startsWith("ACCELEROMETER")) GripGreen else WarnAmber,
                        onClick = onToggleDemo
                    )
                }

                // GPS Status Pill
                val gpsColor = when {
                    !hasLocationPermission -> SportRed
                    telemetry.hasGpsFix && telemetry.gpsAccuracyM <= 10f -> GripGreen
                    telemetry.hasGpsFix -> WarnAmber
                    else -> TextMuted
                }
                val gpsText = when {
                    !hasLocationPermission -> "GPS ?"
                    telemetry.hasGpsFix -> "${String.format(java.util.Locale.GERMAN, "%.0f", telemetry.gpsAccuracyM)}m"
                    else -> "GPS"
                }
                StatusPill(
                    text = gpsText,
                    color = gpsColor,
                    onClick = if (!hasLocationPermission) onRequestPermission else null
                )

                if (telemetry.fusionActive && !settings.demoModeEnabled) {
                    StatusPill(text = "FUSION", color = TelemetryCyan)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onQuickZero, modifier = Modifier.size(38.dp)) {
                    Icon(
                        Icons.Rounded.MyLocation,
                        contentDescription = "Schnell-Nullpunkt",
                        tint = if (calibration.isCalibrated) TelemetryCyan else WarnAmber,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(38.dp)) {
                    Icon(
                        if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        contentDescription = "Vollbild",
                        tint = TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // Subtle warning banner if phone hasn't been calibrated yet
        if (!calibration.isCalibrated && !settings.demoModeEnabled) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onQuickZero),
                shape = RoundedCornerShape(12.dp),
                color = WarnAmber.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Noch nicht kalibriert – Bike gerade halten & Nullpunkt tippen.",
                        fontSize = 11.5.sp,
                        color = WarnAmber,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "NULL",
                        fontSize = 11.sp,
                        color = PureWhite,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }

        if (!settings.demoModeEnabled && (!telemetry.hasValidAttitude || telemetry.activeSensorName.startsWith("ACCELEROMETER"))) {
            Text("Keine verlässliche 3D-Fahrtmessung verfügbar. Werte nicht für Fahrentscheidungen nutzen.",
                fontSize = 12.sp, color = WarnAmber)
        }

        // Main Semicircular Motorsport Lean Gauge
        TelemetryCard(
            borderColor = when {
                telemetry.alertLevel >= 2 -> SportRed
                telemetry.alertLevel == 1 -> WarnAmber.copy(alpha = 0.7f)
                else -> StrokeSubtle
            }
        ) {
            LeanGaugeCanvas(
                leanDeg = telemetry.leanDeg,
                peakLeftDeg = telemetry.peakLeftDeg,
                peakRightDeg = telemetry.peakRightDeg,
                maxGaugeAngleDeg = settings.maxGaugeAngleDeg,
                warningAngleDeg = settings.warningAngleDeg,
                alarmAngleDeg = settings.alarmAngleDeg,
                showDecimals = settings.showDecimals,
                highContrast = settings.highContrastSunlight,
                alertLevel = telemetry.alertLevel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (fullscreen) 300.dp else 248.dp)
            )

            // Compact Pitch / Wheelie / Stoppie bar underneath gauge
            PitchIndicatorBar(pitchDeg = telemetry.pitchDeg)
        }

        // Key Live Telemetry Metrics Row (Speed, G-Force, Pitch, Distance/Rate)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricMiniBox(
                label = "Speed",
                value = if (telemetry.hasGpsSpeed || settings.demoModeEnabled) FormatUtils.formatSpeed(telemetry.speedMs, settings.speedUnit.factorFromMs) else "–",
                unit = settings.speedUnit.label,
                accentColor = if (telemetry.hasGpsFix || settings.demoModeEnabled) PureWhite else TextMuted,
                modifier = Modifier.weight(1f)
            )
            MetricMiniBox(
                label = "Total G",
                value = FormatUtils.formatG(telemetry.gTotal),
                unit = "G",
                accentColor = TelemetryCyan,
                modifier = Modifier.weight(1f)
            )
            MetricMiniBox(
                label = "Pitch",
                value = FormatUtils.formatDeg(telemetry.pitchDeg, false),
                accentColor = if (abs(telemetry.pitchDeg) > 10f) WarnAmber else TelemetryCyan,
                modifier = Modifier.weight(1f)
            )
            if (recording.isRecording) {
                MetricMiniBox(
                    label = "Distanz",
                    value = String.format(
                        java.util.Locale.GERMAN,
                        "%.1f",
                        recording.distanceMeters * settings.speedUnit.distanceFactorFromMeters
                    ),
                    unit = settings.speedUnit.distanceLabel,
                    accentColor = PureWhite,
                    modifier = Modifier.weight(1f)
                )
            } else {
                MetricMiniBox(
                    label = "Sensor",
                    value = "${telemetry.sensorHz.toInt()}",
                    unit = "Hz",
                    accentColor = if (telemetry.sensorHz > 0f) TelemetryCyan else TextMuted,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Optional lower telemetry widget (Kamm'scher Kreis / Live Graph / Compact)
        when (settings.cockpitWidgetMode) {
            CockpitWidgetMode.KAMM_CIRCLE -> {
                TelemetryCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        KammCircleCanvas(
                            gLat = telemetry.gLat,
                            gLon = telemetry.gLon,
                            trail = kammTrail,
                            modifier = Modifier.size(134.dp)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text(
                                text = "G-KRAFT-DIAGRAMM",
                                style = MaterialTheme.typography.labelSmall,
                                color = TelemetryCyan
                            )
                            Text("Keine Anzeige der Haftungsreserve", fontSize = 10.sp, color = TextMuted)
                            PeakLine("Quer Max", "${FormatUtils.formatG(telemetry.peakLatG)} G", TelemetryCyan)
                            PeakLine("Bremsen Max", "${FormatUtils.formatG(telemetry.peakBrakeG)} G", SportRed)
                            PeakLine("Gas Max", "${FormatUtils.formatG(telemetry.peakAccelG)} G", GripGreen)
                            PeakLine("Wheelie Max", FormatUtils.formatDeg(telemetry.peakPitchUpDeg, false), WarnAmber)
                        }
                    }
                }
            }

            CockpitWidgetMode.LIVE_GRAPH -> {
                TelemetryCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "LIVE-SCHRÄGLAGENVERLAUF",
                            style = MaterialTheme.typography.labelSmall,
                            color = TelemetryCyan
                        )
                        Text(
                            text = "L ${FormatUtils.formatDeg(telemetry.peakLeftDeg)} / R ${FormatUtils.formatDeg(telemetry.peakRightDeg)}",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LiveSparklineCanvas(
                        values = sparkline,
                        maxAbsAngle = settings.maxGaugeAngleDeg.toFloat(),
                        warningAngle = settings.warningAngleDeg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp)
                    )
                }
            }

            CockpitWidgetMode.COMPACT -> Unit
        }

        // Glove-friendly action buttons
        if (!recording.isRecording) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onStartRecording,
                    modifier = Modifier
                        .weight(1.4f)
                        .height(54.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SportRed, contentColor = PureWhite)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("AUFZEICHNEN", fontWeight = FontWeight.Black, letterSpacing = 0.6.sp)
                }
                OutlinedButton(
                    onClick = onResetPeaks,
                    modifier = Modifier
                        .weight(0.8f)
                        .height(54.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, StrokeSubtle)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Reset", tint = TextPrimary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("PEAKS", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onToggleDemo,
                    modifier = Modifier
                        .height(54.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (settings.demoModeEnabled) WarnAmber else StrokeSubtle)
                ) {
                    Icon(
                        Icons.Rounded.Science,
                        contentDescription = "Demo",
                        tint = if (settings.demoModeEnabled) WarnAmber else TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onTogglePause,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.7f))
                ) {
                    Icon(
                        if (recording.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        tint = WarnAmber
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (recording.isPaused) "WEITER" else "PAUSE",
                        color = WarnAmber,
                        fontWeight = FontWeight.Bold
                    )
                }
                Button(
                    onClick = onStopRecording,
                    modifier = Modifier
                        .weight(1.2f)
                        .height(54.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated, contentColor = SportRed),
                    border = BorderStroke(1.5.dp, SportRed)
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("STOPP & SPEICHERN", fontWeight = FontWeight.Black, fontSize = 12.5.sp)
                }
            }
        }

        // Tiny footer sensor line
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = telemetry.activeSensorName,
                fontSize = 10.sp,
                color = TextMuted,
                fontFamily = FontFamily.Monospace
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    if (telemetry.hasGpsFix) Icons.Rounded.GpsFixed else Icons.Rounded.GpsOff,
                    contentDescription = null,
                    tint = if (telemetry.hasGpsFix) GripGreen else TextMuted,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = if (recording.isRecording) "${recording.sampleCount} Pts" else "Quad-Lock Mitte",
                    fontSize = 10.sp,
                    color = TextMuted
                )
            }
        }
    }
}

@Composable
private fun PitchIndicatorBar(pitchDeg: Float) {
    val norm = (pitchDeg / 25f).coerceIn(-1f, 1f)
    Column(modifier = Modifier.padding(top = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("STOPPIE / BREMSEN", fontSize = 9.sp, color = TextMuted, fontWeight = FontWeight.Bold)
            Text(
                text = if (pitchDeg >= 0f) "PITCH +${FormatUtils.formatDeg(pitchDeg)}" else "PITCH ${FormatUtils.formatDeg(pitchDeg)}",
                fontSize = 9.5.sp,
                fontFamily = FontFamily.Monospace,
                color = if (abs(pitchDeg) > 10f) WarnAmber else TextSecondary,
                fontWeight = FontWeight.Bold
            )
            Text("WHEELIE / STEIGUNG", fontSize = 9.sp, color = TextMuted, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .background(BgObsidian, RoundedCornerShape(50))
        ) {
Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
                    if (norm < 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(abs(norm))
                                .fillMaxHeight()
                                .background(SportRed, RoundedCornerShape(50))
                        )
                    }
                }
                Box(modifier = Modifier.width(2.dp).fillMaxHeight().background(TextSecondary))
                Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                    if (norm > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(norm)
                                .fillMaxHeight()
                                .background(TelemetryCyan, RoundedCornerShape(50))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PeakLine(label: String, value: String, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, fontSize = 11.5.sp, color = TextSecondary)
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace,
            color = color
        )
    }
}
