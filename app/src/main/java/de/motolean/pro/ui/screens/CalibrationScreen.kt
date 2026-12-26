package de.motolean.pro.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.motolean.pro.model.CalibrationData
import de.motolean.pro.model.CalibrationUiState
import de.motolean.pro.model.LiveTelemetry
import de.motolean.pro.model.MountOrientation
import de.motolean.pro.model.SensorCapabilities
import de.motolean.pro.ui.components.BubbleLevelCanvas
import de.motolean.pro.ui.components.QuadLockSchematicCanvas
import de.motolean.pro.ui.components.SectionHeader
import de.motolean.pro.ui.components.SelectablePill
import de.motolean.pro.ui.components.TelemetryCard
import de.motolean.pro.ui.theme.GripGreen
import de.motolean.pro.ui.theme.PureWhite
import de.motolean.pro.ui.theme.SportRed
import de.motolean.pro.ui.theme.StrokeSubtle
import de.motolean.pro.ui.theme.TelemetryCyan
import de.motolean.pro.ui.theme.TextMuted
import de.motolean.pro.ui.theme.TextPrimary
import de.motolean.pro.ui.theme.TextSecondary
import de.motolean.pro.ui.theme.WarnAmber
import de.motolean.pro.util.FormatUtils

@Composable
fun CalibrationScreen(
    telemetry: LiveTelemetry,
    calibration: CalibrationData,
    uiState: CalibrationUiState,
    capabilities: SensorCapabilities,
    hasLocationPermission: Boolean,
    demoMode: Boolean,
    onStartCountdown: () -> Unit,
    onCancelCalibration: () -> Unit,
    onUpdateCalibration: ((CalibrationData) -> CalibrationData) -> Unit,
    onResetDefaults: () -> Unit,
    onDisableDemo: () -> Unit,
    onRequestPermission: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Quad-Lock Kalibrierung",
            style = MaterialTheme.typography.headlineMedium,
            color = PureWhite
        )

        if (demoMode) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = WarnAmber.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, WarnAmber)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Demo-Modus ist aktiv. Zum Kalibrieren deines echten Handys auf Live-Sensoren umschalten.",
                        color = WarnAmber,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = onDisableDemo, border = BorderStroke(1.dp, WarnAmber)) {
                        Text("LIVE", color = WarnAmber, fontSize = 11.sp, fontWeight = FontWeight.Black)
                    }
                }
            }
        }

        // Visual Bubble Level + Fork-Stem Mount Tilt Schematic
        TelemetryCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BubbleLevelCanvas(
                        devRollDeg = telemetry.calibDevRollDeg,
                        devPitchDeg = telemetry.calibDevPitchDeg,
                        modifier = Modifier.size(135.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "R ${FormatUtils.formatDeg(telemetry.calibDevRollDeg, true)} • P ${FormatUtils.formatDeg(telemetry.calibDevPitchDeg, true)}",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TextSecondary
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    QuadLockSchematicCanvas(
                        mountTiltDeg = telemetry.mountTiltNowDeg,
                        yawOffsetDeg = calibration.yawOffsetDeg,
                        modifier = Modifier.size(135.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Neigung: ${FormatUtils.formatDeg(telemetry.mountTiltNowDeg, false)}",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TelemetryCyan
                    )
                }
            }
        }

        // 3-2-1 Nullpunkt Calibration Card
        TelemetryCard(borderColor = if (calibration.isCalibrated) GripGreen.copy(alpha = 0.5f) else StrokeSubtle) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    if (calibration.isCalibrated) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = if (calibration.isCalibrated) GripGreen else WarnAmber,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = if (calibration.isCalibrated) "Kalibriert (Quad-Lock Mitte)" else "Noch keine Nullpunkt-Kalibrierung",
                        fontWeight = FontWeight.Bold,
                        color = PureWhite,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "Letzte Messung: ${FormatUtils.formatDateTime(calibration.calibratedAtMillis)} • gespeichert ${FormatUtils.formatDeg(calibration.mountTiltDeg, false)}",
                        fontSize = 11.sp,
                        color = TextMuted
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Motorrad im Stand auf ebenem Boden senkrecht und sicher abgestützt halten, Lenker geradeaus. Nach dem Start hast du 3 Sekunden Zeit, bevor 60 Sensor-Samples gemittelt werden.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            if (uiState.isCountingDown) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Halte ruhig... ${uiState.countdownValue}",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Black,
                    color = WarnAmber,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            } else if (uiState.isSampling) {
                Spacer(modifier = Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { uiState.sampleProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                    color = GripGreen,
                    trackColor = StrokeSubtle
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = uiState.lastMessage ?: "Messe...",
                    fontSize = 12.sp,
                    color = GripGreen
                )
            } else if (uiState.lastMessage != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = uiState.lastMessage, fontSize = 12.sp, color = TelemetryCyan)
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (uiState.isCountingDown || uiState.isSampling) {
                    OutlinedButton(
                        onClick = onCancelCalibration,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Abbrechen", color = SportRed, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = onStartCountdown,
                        modifier = Modifier.weight(1f).height(50.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SportRed)
                    ) {
                        Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(19.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("3-2-1 KALIBRIEREN", fontWeight = FontWeight.Black)
                    }
                    OutlinedButton(
                        onClick = onResetDefaults,
                        modifier = Modifier.height(50.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StrokeSubtle)
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset", tint = TextPrimary)
                    }
                }
            }
        }

        // Mounting Orientation Selector
        SectionHeader("Handy-Ausrichtung auf der Gabelbrücke", subtitle = "Auto übernimmt die Displayausrichtung beim Kalibrieren. Nach Montagewechsel neu kalibrieren.")
        TelemetryCard {
            val rows = MountOrientation.entries.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { orient ->
                            SelectablePill(
                                text = orient.shortLabel,
                                selected = calibration.mountOrientation == orient,
                                onClick = {
                                    onUpdateCalibration { it.copy(mountOrientation = orient) }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Fine Trim Sliders
        SectionHeader("Feintrimmung (Roll / Pitch / Yaw)")
        TelemetryCard {
            TrimSliderRow(
                label = "Roll-Nullpunkt-Trim",
                value = calibration.rollTrimDeg,
                range = -5f..5f,
                step = 0.1f,
                suffix = "°",
                onValueChange = { v -> onUpdateCalibration { it.copy(rollTrimDeg = v) } }
            )
            Spacer(modifier = Modifier.height(10.dp))
            TrimSliderRow(
                label = "Pitch-Nullpunkt-Trim",
                value = calibration.pitchTrimDeg,
                range = -15f..15f,
                step = 0.5f,
                suffix = "°",
                onValueChange = { v -> onUpdateCalibration { it.copy(pitchTrimDeg = v) } }
            )
            Spacer(modifier = Modifier.height(10.dp))
            TrimSliderRow(
                label = "Quad-Lock Kopf-Yaw-Offset",
                value = calibration.yawOffsetDeg,
                range = -45f..45f,
                step = 1f,
                suffix = "°",
                onValueChange = { v -> onUpdateCalibration { it.copy(yawOffsetDeg = v) } }
            )
        }

        // Hardware Diagnostics Card
        SectionHeader("Sensor- & GPS-Diagnose")
        TelemetryCard {
            DiagLine("Game Rotation Vector", if (capabilities.hasGameRotationVector) "Vorhanden" else "Fehlt", capabilities.hasGameRotationVector)
            DiagLine("Rotation Vector (Kompass)", if (capabilities.hasRotationVector) "Vorhanden" else "Fehlt", capabilities.hasRotationVector)
            DiagLine("Gyroskop (3-Achsen)", if (capabilities.hasGyroscope) "Vorhanden" else "Fehlt", capabilities.hasGyroscope)
            DiagLine("Linear Acceleration", if (capabilities.hasLinearAccel) "Vorhanden" else "Fallback Accel", capabilities.hasLinearAccel)
            DiagLine("GPS-Berechtigung", if (hasLocationPermission) "Erteilt" else "Fehlt (Antippen)", hasLocationPermission)
            DiagLine("Live-Abtastrate", "${telemetry.sensorHz.toInt()} Hz", telemetry.sensorHz > 5f)
            if (!hasLocationPermission) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, TelemetryCyan)
                ) {
                    Text("GPS-Berechtigung anfragen", color = TelemetryCyan, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Practical Mount Tip
        TelemetryCard(borderColor = TelemetryCyan.copy(alpha = 0.35f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = TelemetryCyan, modifier = Modifier.size(20.dp))
                Text(
                    text = "Quad-Lock-Tipp: Verwende am Motorrad immer einen Vibrationsdämpfer. Das schützt die Kamera-Stabilisierung und sorgt für deutlich sauberere Gyro- & G-Force-Messwerte.",
                    fontSize = 12.sp,
                    color = TextSecondary,
                    lineHeight = 17.sp
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun TrimSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    suffix: String,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, fontSize = 12.5.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
            Text(
                text = String.format(java.util.Locale.GERMAN, "%+.1f%s", value, suffix),
                fontSize = 12.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = TelemetryCyan
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { onValueChange((value - step).coerceIn(range.start, range.endInclusive)) },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
            }
            Slider(
                value = value,
                onValueChange = { raw ->
                    val snapped = kotlin.math.round(raw / step) * step
                    onValueChange(snapped.coerceIn(range.start, range.endInclusive))
                },
                valueRange = range,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = SportRed,
                    activeTrackColor = SportRed,
                    inactiveTrackColor = StrokeSubtle
                )
            )
            IconButton(
                onClick = { onValueChange((value + step).coerceIn(range.start, range.endInclusive)) },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun DiagLine(label: String, status: String, ok: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 12.sp, color = TextSecondary)
        Text(
            text = status,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = if (ok) GripGreen else WarnAmber
        )
    }
}
