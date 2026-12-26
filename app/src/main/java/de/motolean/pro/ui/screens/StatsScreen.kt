package de.motolean.pro.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material.icons.rounded.Videocam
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.motolean.pro.model.AppSettings
import de.motolean.pro.model.ExportFormat
import de.motolean.pro.model.RideRecord
import de.motolean.pro.model.RideSummary
import de.motolean.pro.ui.components.LeanHistogramCanvas
import de.motolean.pro.ui.components.MetricMiniBox
import de.motolean.pro.ui.components.RideGScatterCanvas
import de.motolean.pro.ui.components.RideTimelineCanvas
import de.motolean.pro.ui.components.SectionHeader
import de.motolean.pro.ui.components.TelemetryCard
import de.motolean.pro.ui.theme.GripGreen
import de.motolean.pro.ui.theme.PureWhite
import de.motolean.pro.ui.theme.SportRed
import de.motolean.pro.ui.theme.StrokeSubtle
import de.motolean.pro.ui.theme.SurfaceCarbon
import de.motolean.pro.ui.theme.SurfaceElevated
import de.motolean.pro.ui.theme.TelemetryCyan
import de.motolean.pro.ui.theme.TextMuted
import de.motolean.pro.ui.theme.TextPrimary
import de.motolean.pro.ui.theme.TextSecondary
import de.motolean.pro.ui.theme.WarnAmber
import de.motolean.pro.util.FormatUtils

@Composable
fun StatsScreen(
    summaries: List<RideSummary>,
    selectedRide: RideRecord?,
    settings: AppSettings,
    onSelectRide: (String) -> Unit,
    onLoadSample: () -> Unit,
    onDeleteRide: (String) -> Unit,
    onExportRide: (ExportFormat) -> Unit
) {
    var scrubIndex by remember(selectedRide?.summary?.id) { mutableStateOf<Int?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Statistik & Telemetrie",
            style = MaterialTheme.typography.headlineMedium,
            color = PureWhite
        )

        if (summaries.isEmpty()) {
            TelemetryCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.TwoWheeler,
                        contentDescription = null,
                        tint = TelemetryCyan,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = "Noch keine Fahrten gespeichert",
                        style = MaterialTheme.typography.titleMedium,
                        color = PureWhite
                    )
                    Text(
                        text = "Starte im Cockpit eine Aufzeichnung (oder teste den Demo-Modus) – oder lade die Beispieltour, um alle Diagramme & Exporte sofort auszuprobieren.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = onLoadSample,
                        colors = ButtonDefaults.buttonColors(containerColor = SportRed),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Timeline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Beispieltour laden", fontWeight = FontWeight.Bold)
                    }
                }
            }
            return@Column
        }

        // Overall aggregate summary across all rides
        val realRides = summaries.filterNot { it.isSample }
        val allMaxLeft = realRides.maxOfOrNull { it.maxLeftDeg } ?: 0f
        val allMaxRight = realRides.maxOfOrNull { it.maxRightDeg } ?: 0f
        val totalDist = realRides.sumOf { it.distanceMeters }
        val totalCorners = realRides.sumOf { it.leftCorners + it.rightCorners }

        SectionHeader("Gesamt-Bilanz (${realRides.size} echte Fahrten)")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricMiniBox("Max L", FormatUtils.formatDeg(allMaxLeft, settings.showDecimals), TelemetryCyan, modifier = Modifier.weight(1f))
            MetricMiniBox("Max R", FormatUtils.formatDeg(allMaxRight, settings.showDecimals), SportRed, modifier = Modifier.weight(1f))
            MetricMiniBox(
                "Distanz",
                String.format(java.util.Locale.GERMAN, "%.1f", totalDist * settings.speedUnit.distanceFactorFromMeters),
                PureWhite,
                unit = settings.speedUnit.distanceLabel,
                modifier = Modifier.weight(1f)
            )
            MetricMiniBox("Kurven", "$totalCorners", GripGreen, modifier = Modifier.weight(1f))
        }

        // Detailed view of selected ride
        val ride = selectedRide
        if (ride != null) {
            val s = ride.summary
            SectionHeader(
                title = "Ausgewählte Tour",
                subtitle = "${s.name} • ${FormatUtils.formatDateTime(s.startedAtMs)}"
            )

            TelemetryCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricMiniBox("Max Links", FormatUtils.formatDeg(s.maxLeftDeg, true), TelemetryCyan, modifier = Modifier.weight(1f))
                    MetricMiniBox("Max Rechts", FormatUtils.formatDeg(s.maxRightDeg, true), SportRed, modifier = Modifier.weight(1f))
                    MetricMiniBox("Ø Kurve", FormatUtils.formatDeg(s.avgCornerLeanDeg, true), WarnAmber, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricMiniBox(
                        "Vmax",
                        FormatUtils.formatSpeed(s.maxSpeedMs, settings.speedUnit.factorFromMs),
                        PureWhite,
                        unit = settings.speedUnit.label,
                        modifier = Modifier.weight(1f)
                    )
                    MetricMiniBox(
                        "Brems G",
                        FormatUtils.formatG(s.maxBrakeG),
                        SportRed,
                        unit = "G",
                        modifier = Modifier.weight(1f)
                    )
                    MetricMiniBox(
                        "Kurven L/R",
                        "${s.leftCorners}/${s.rightCorners}",
                        GripGreen,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(ExportFormat.CSV, ExportFormat.GPX, ExportFormat.JSON).forEach { fmt ->
                        OutlinedButton(
                            onClick = { onExportRide(fmt) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, StrokeSubtle)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, tint = TelemetryCyan, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(fmt.shortLabel, fontSize = 11.sp, color = TextPrimary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { onExportRide(ExportFormat.TELEMETRY_OVERLAY) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, TelemetryCyan.copy(alpha = 0.6f))
                ) {
                    Icon(Icons.Rounded.Videocam, contentDescription = null, tint = TelemetryCyan, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        "Telemetry Overlay CSV (DJI / Action)",
                        fontSize = 11.5.sp,
                        color = PureWhite,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Mirrored Lean Histogram
            TelemetryCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("◀ LINKS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TelemetryCyan)
                    Text("SCHRÄGLAGEN-VERTEILUNG", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Text("RECHTS ▶", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = SportRed)
                }
                Spacer(modifier = Modifier.height(8.dp))
                LeanHistogramCanvas(
                    leftBins = s.leftBins,
                    rightBins = s.rightBins,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                )
            }

            // Interactive Timeline Chart
            if (ride.samples.size >= 2) {
                TelemetryCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("ZEITVERLAUF (ZIEHEN ZUM INSPEKTIEREN)", style = MaterialTheme.typography.labelSmall, color = TelemetryCyan)
                        Text(FormatUtils.formatDuration(ride.samples.last().tMs), fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = TextMuted)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    RideTimelineCanvas(
                        samples = ride.samples,
                        scrubIndex = scrubIndex,
                        onScrubChange = { scrubIndex = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(145.dp)
                    )
                    val activeSample = scrubIndex?.let { ride.samples.getOrNull(it) }
                    if (activeSample != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "t=${FormatUtils.formatDuration(activeSample.tMs)}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = TextSecondary
                            )
                            Text(
                                "${if (activeSample.leanDeg < 0) "L" else "R"} ${FormatUtils.formatDeg(kotlin.math.abs(activeSample.leanDeg), true)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = if (activeSample.leanDeg < 0) TelemetryCyan else SportRed
                            )
                            Text(
                                if (activeSample.speedOk) "${FormatUtils.formatSpeed(activeSample.speedMs, settings.speedUnit.factorFromMs)} ${settings.speedUnit.label}" else "GPS –",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = PureWhite
                            )
                            Text(
                                "G ${FormatUtils.formatG(kotlin.math.hypot(activeSample.gLat, activeSample.gLon))}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = WarnAmber
                            )
                        }
                    }
                }

                // G-Force envelope scatter
                TelemetryCard {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        RideGScatterCanvas(
                            samples = ride.samples,
                            modifier = Modifier.size(125.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("G-FORCE HÜLLKURVE", style = MaterialTheme.typography.labelSmall, color = TelemetryCyan)
                            Text("Max Quer: ${FormatUtils.formatG(s.maxLatG)} G", fontSize = 12.sp, color = PureWhite, fontFamily = FontFamily.Monospace)
                            Text("Max Gas: ${FormatUtils.formatG(s.maxAccelG)} G", fontSize = 12.sp, color = GripGreen, fontFamily = FontFamily.Monospace)
                            Text("Max Brems: ${FormatUtils.formatG(s.maxBrakeG)} G", fontSize = 12.sp, color = SportRed, fontFamily = FontFamily.Monospace)
                            Text("Max Wheelie: ${FormatUtils.formatDeg(s.maxWheelieDeg, true)}", fontSize = 12.sp, color = WarnAmber, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }

        // Rides History List
        SectionHeader("Gespeicherte Fahrten")
        summaries.forEach { item ->
            val isSelected = item.id == selectedRide?.summary?.id
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelectRide(item.id) },
                shape = RoundedCornerShape(14.dp),
                color = if (isSelected) SurfaceElevated else SurfaceCarbon,
                border = BorderStroke(1.dp, if (isSelected) SportRed else StrokeSubtle)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.name, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = PureWhite)
                        Text(
                            "${FormatUtils.formatDateTime(item.startedAtMs)} • ${FormatUtils.formatDuration(item.durationMs)} • ${FormatUtils.formatDistance(item.distanceMeters, settings.speedUnit.distanceFactorFromMeters, settings.speedUnit.distanceLabel)}",
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("L ${FormatUtils.formatDeg(item.maxLeftDeg)}", fontSize = 11.5.sp, color = TelemetryCyan, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            Text("R ${FormatUtils.formatDeg(item.maxRightDeg)}", fontSize = 11.5.sp, color = SportRed, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            Text("${item.leftCorners + item.rightCorners} Kurven", fontSize = 11.5.sp, color = TextSecondary)
                        }
                    }
                    IconButton(onClick = { onDeleteRide(item.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Löschen", tint = TextMuted, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}
