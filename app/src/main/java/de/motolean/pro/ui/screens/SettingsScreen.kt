package de.motolean.pro.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.motolean.pro.BuildConfig
import de.motolean.pro.monetization.Membership
import de.motolean.pro.monetization.ProFeature
import de.motolean.pro.model.AppSettings
import de.motolean.pro.model.CockpitWidgetMode
import de.motolean.pro.model.FusionAlgorithm
import de.motolean.pro.model.OrientationLock
import de.motolean.pro.model.SensorCapabilities
import de.motolean.pro.model.SensorRateMode
import de.motolean.pro.model.SensorSourceType
import de.motolean.pro.model.SpeedUnit
import de.motolean.pro.ui.components.SectionHeader
import de.motolean.pro.ui.components.SelectablePill
import de.motolean.pro.ui.components.TelemetryCard
import de.motolean.pro.ui.theme.PureWhite
import de.motolean.pro.ui.theme.SportRed
import de.motolean.pro.ui.theme.StrokeSubtle
import de.motolean.pro.ui.theme.TelemetryCyan
import de.motolean.pro.ui.theme.TextMuted
import de.motolean.pro.ui.theme.TextPrimary
import de.motolean.pro.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
    settings: AppSettings,
    capabilities: SensorCapabilities,
    rideCount: Int,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onDeleteAllRides: () -> Unit,
    onShowToast: (String) -> Unit,
    membership: Membership,
    onUpgrade: () -> Unit,
    membershipPanel: @Composable () -> Unit
) {
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Einstellungen",
            style = MaterialTheme.typography.headlineMedium,
            color = PureWhite
        )

        membershipPanel()

        // Sensor & Physics Engine
        SectionHeader("Sensoren & Physik-Engine")
        TelemetryCard {
            Text("Sensorquelle", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            SensorSourceType.entries.forEach { src ->
                SelectablePill(
                    text = src.label,
                    selected = settings.sensorSource == src,
                    onClick = { onUpdateSettings { it.copy(sensorSource = src) } },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                )
            }
            Text(
                text = settings.sensorSource.description,
                fontSize = 11.sp,
                color = TextMuted,
                modifier = Modifier.padding(top = 4.dp)
            )
            if (!capabilities.hasGameRotationVector && !capabilities.hasRotationVector) {
                Text(
                    text = "Hinweis: Dieses Gerät meldet keinen Hardware-Rotationssensor – Fallback auf Accelerometer aktiv.",
                    fontSize = 11.sp,
                    color = SportRed,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = StrokeSubtle)
            Spacer(modifier = Modifier.height(10.dp))

            Text("Berechnungs-Modus (Fusion)", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            FusionAlgorithm.entries.forEach { alg ->
                SelectablePill(
                    text = alg.label,
                    selected = settings.fusionAlgorithm == alg,
                    onClick = { onUpdateSettings { it.copy(fusionAlgorithm = alg) } },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    accentColor = TelemetryCyan
                )
            }
            Text(
                text = settings.fusionAlgorithm.description,
                fontSize = 11.sp,
                color = TextMuted,
                modifier = Modifier.padding(top = 4.dp)
            )

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = StrokeSubtle)
            Spacer(modifier = Modifier.height(10.dp))

            Text("Sensor-Abtastrate", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SensorRateMode.entries.forEach { rate ->
                    SelectablePill(
                        text = "${rate.targetHz} Hz",
                        selected = settings.sensorRateMode == rate,
                        onClick = { onUpdateSettings { it.copy(sensorRateMode = rate) } },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            SliderSettingRow(
                label = "Vibrationsfilter / Dämpfung",
                valueLabel = when {
                    settings.filterAlpha <= 0.14f -> "Stark"
                    settings.filterAlpha <= 0.28f -> "Ausgewogen"
                    settings.filterAlpha <= 0.45f -> "Direkt"
                    else -> "Ultra-Schnell"
                },
                value = settings.filterAlpha,
                range = 0.06f..0.60f,
                onValueChange = { v -> onUpdateSettings { it.copy(filterAlpha = v) } }
            )

            SliderSettingRow(
                label = "GPS-Zentripetal ab",
                valueLabel = "${settings.centripetalMinSpeedKmh.toInt()} km/h",
                value = settings.centripetalMinSpeedKmh,
                range = 10f..45f,
                onValueChange = { v -> onUpdateSettings { it.copy(centripetalMinSpeedKmh = v) } }
            )

            SliderSettingRow(
                label = "Kurven-Erkennung (Statistik)",
                valueLabel = "${settings.cornerThresholdDeg.toInt()}°",
                value = settings.cornerThresholdDeg,
                range = 10f..28f,
                onValueChange = { v -> onUpdateSettings { it.copy(cornerThresholdDeg = v) } }
            )
        }

        // Display & Alerts
        SectionHeader("Cockpit, Skala & Warnungen")
        TelemetryCard {
            Text("Maximaler Skalenbereich", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(45, 50, 55, 60, 65).forEach { maxDeg ->
                    SelectablePill(
                        text = "$maxDeg°",
                        selected = settings.maxGaugeAngleDeg == maxDeg,
                        onClick = { onUpdateSettings { it.copy(maxGaugeAngleDeg = maxDeg) } },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            SliderSettingRow(
                label = "Warn-Schräglage (Amber)",
                valueLabel = "${settings.warningAngleDeg.toInt()}°",
                value = settings.warningAngleDeg,
                range = 25f..60f,
                onValueChange = { v -> onUpdateSettings { it.copy(warningAngleDeg = kotlin.math.round(v)) } }
            )

            SliderSettingRow(
                label = "Alarm-Schräglage (Rot)",
                valueLabel = "${settings.alarmAngleDeg.toInt()}°",
                value = settings.alarmAngleDeg,
                range = 30f..65f,
                onValueChange = { v -> onUpdateSettings { it.copy(alarmAngleDeg = kotlin.math.round(v)) } }
            )

            Spacer(modifier = Modifier.height(8.dp))
            Text("Cockpit-Unterwidget", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CockpitWidgetMode.entries.forEach { mode ->
                    SelectablePill(
                        text = if (mode == CockpitWidgetMode.KAMM_CIRCLE && !membership.allows(ProFeature.KAMM_CIRCLE)) "${mode.label} · Pro" else mode.label,
                        selected = (if (settings.cockpitWidgetMode == CockpitWidgetMode.KAMM_CIRCLE && !membership.allows(ProFeature.KAMM_CIRCLE)) CockpitWidgetMode.LIVE_GRAPH else settings.cockpitWidgetMode) == mode,
                        onClick = {
                            if (mode == CockpitWidgetMode.KAMM_CIRCLE && !membership.allows(ProFeature.KAMM_CIRCLE)) onUpgrade()
                            else onUpdateSettings { it.copy(cockpitWidgetMode = mode) }
                        },
                        modifier = Modifier.weight(1f),
                        accentColor = TelemetryCyan
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text("Geschwindigkeit & Distanz", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SpeedUnit.entries.forEach { u ->
                    SelectablePill(
                        text = "${u.label} / ${u.distanceLabel}",
                        selected = settings.speedUnit == u,
                        onClick = { onUpdateSettings { it.copy(speedUnit = u) } },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text("Bildschirm-Ausrichtung", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OrientationLock.entries.forEach { lock ->
                    SelectablePill(
                        text = lock.label,
                        selected = settings.orientationLock == lock,
                        onClick = { onUpdateSettings { it.copy(orientationLock = lock) } },
                        modifier = Modifier.weight(1f),
                        accentColor = TelemetryCyan
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = StrokeSubtle)

            SwitchSettingRow(
                label = "Akustischer Warnton bei Limit",
                checked = settings.audioAlertEnabled,
                onCheckedChange = { c -> onUpdateSettings { it.copy(audioAlertEnabled = c) } }
            )
            SwitchSettingRow(
                label = "Haptik / Vibration bei Limit",
                checked = settings.hapticAlertEnabled,
                onCheckedChange = { c -> onUpdateSettings { it.copy(hapticAlertEnabled = c) } }
            )
            SwitchSettingRow(
                label = "Nachkommastellen (0,1°)",
                checked = settings.showDecimals,
                onCheckedChange = { c -> onUpdateSettings { it.copy(showDecimals = c) } }
            )
            SwitchSettingRow(
                label = "Display immer eingeschaltet",
                checked = settings.keepScreenOn,
                onCheckedChange = { c -> onUpdateSettings { it.copy(keepScreenOn = c) } }
            )
            SwitchSettingRow(
                label = "Sonnenlicht-Hochkontrast (AMOLED)",
                checked = settings.highContrastSunlight,
                onCheckedChange = { c -> onUpdateSettings { it.copy(highContrastSunlight = c) } }
            )
            SwitchSettingRow(
                label = "Links / Rechts tauschen",
                checked = settings.swapLeftRight,
                onCheckedChange = { c -> onUpdateSettings { it.copy(swapLeftRight = c) } }
            )
            SwitchSettingRow(
                label = "Peaks bei Fahrtstart zurücksetzen",
                checked = settings.autoResetPeaksOnStart,
                onCheckedChange = { c -> onUpdateSettings { it.copy(autoResetPeaksOnStart = c) } }
            )
        }

        // Data Logging & Storage
        SectionHeader("Aufzeichnung & Speicher")
        TelemetryCard {
            Text("Logging-Frequenz", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 20).forEach { hz ->
                    SelectablePill(
                        text = "$hz Hz",
                        selected = settings.loggingRateHz == hz,
                        onClick = { onUpdateSettings { it.copy(loggingRateHz = hz) } },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            SwitchSettingRow(
                label = "Demo-/Simulationsmodus aktiv",
                checked = settings.demoModeEnabled,
                onCheckedChange = { c ->
                    onUpdateSettings { it.copy(demoModeEnabled = c) }
                    onShowToast(if (c) "Demo-Modus aktiviert" else "Live-Sensoren aktiviert")
                }
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = { confirmDeleteAll = true },
                enabled = rideCount > 0,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (rideCount > 0) SportRed.copy(alpha = 0.7f) else StrokeSubtle),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = SportRed)
            ) {
                Text("Alle gespeicherten Fahrten löschen ($rideCount)", fontWeight = FontWeight.Bold)
            }
        }

        SectionHeader("Datenschutz & Berechtigungen")
        TelemetryCard {
            Text("Fahrdaten werden auf diesem Gerät verarbeitet. GPS und Benachrichtigungen kannst du jederzeit in Android ändern.", color = TextSecondary, fontSize = 12.sp)
            OutlinedButton(onClick = { showPrivacy = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Datenschutzerklärung")
            }
            OutlinedButton(onClick = {
                val intent = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", context.packageName, null))
                runCatching { context.startActivity(intent) }.onFailure { onShowToast("Systemeinstellungen nicht verfügbar.") }
            }, modifier = Modifier.fillMaxWidth()) { Text("Android-Berechtigungen öffnen") }
        }
        // App Info
        TelemetryCard {
            Text("MotoLean v${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.Bold, color = PureWhite, fontSize = 13.5.sp)
            Text(
                "Nativer Kotlin-Schräglagenmesser • Quad-Lock Gabelbrücken-Optimierung • 3D-Rotation-Vector + GPS-Zentripetal-Fusion",
                fontSize = 11.5.sp,
                color = TextMuted,
                modifier = Modifier.padding(top = 3.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "Messwerte und Warnschwellen sind Schätzungen, keine Grip- oder Sicherheitsgrenze. Nicht während der Fahrt bedienen.",
                fontSize = 10.5.sp,
                color = TextMuted
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
    }

    if (showPrivacy) {
        val privacy = remember { context.assets.open("privacy_de.txt").bufferedReader(Charsets.UTF_8).use { it.readText() } }
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            title = { Text("Datenschutzerklärung") },
            text = {
                Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                    Text(privacy, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
                }
            },
            confirmButton = { TextButton(onClick = { showPrivacy = false }) { Text("Schließen") } }
        )
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text("Alle Fahrten löschen?") },
            text = { Text("Alle $rideCount aufgezeichneten Fahrten inklusive Telemetrie-Rohdaten werden unwiderruflich entfernt.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeleteAll = false
                        onDeleteAllRides()
                    }
                ) {
                    Text("Löschen", color = SportRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) {
                    Text("Abbrechen")
                }
            }
        )
    }
}

@Composable
private fun SwitchSettingRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = TextPrimary,
            modifier = Modifier.weight(1f).padding(end = 10.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = PureWhite,
                checkedTrackColor = SportRed,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = StrokeSubtle
            )
        )
    }
}

@Composable
private fun SliderSettingRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, fontSize = 12.5.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
            Text(
                text = valueLabel,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = TelemetryCyan
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = SportRed,
                activeTrackColor = SportRed,
                inactiveTrackColor = StrokeSubtle
            )
        )
    }
}
