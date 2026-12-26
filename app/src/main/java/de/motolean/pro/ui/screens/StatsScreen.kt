package de.motolean.pro.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.motolean.pro.analysis.CornerDetail
import de.motolean.pro.analysis.RideAnalysis
import de.motolean.pro.analysis.RouteGeometry
import de.motolean.pro.model.AppSettings
import de.motolean.pro.model.ExportFormat
import de.motolean.pro.monetization.*
import de.motolean.pro.model.RideRecord
import de.motolean.pro.model.RideSummary
import de.motolean.pro.model.TelemetrySample
import de.motolean.pro.ui.components.LeanHistogramCanvas
import de.motolean.pro.ui.components.MetricMiniBox
import de.motolean.pro.ui.components.RideGScatterCanvas
import de.motolean.pro.ui.components.RideTimelineCanvas
import de.motolean.pro.ui.components.RouteMap
import de.motolean.pro.ui.components.SectionHeader
import de.motolean.pro.ui.components.SelectablePill
import de.motolean.pro.ui.components.TelemetryCard
import de.motolean.pro.ui.components.VideoTelemetryPreview
import de.motolean.pro.ui.theme.PureWhite
import de.motolean.pro.ui.theme.SportRed
import de.motolean.pro.ui.theme.StrokeSubtle
import de.motolean.pro.ui.theme.SurfaceCarbon
import de.motolean.pro.ui.theme.SurfaceElevated
import de.motolean.pro.ui.theme.TelemetryCyan
import de.motolean.pro.ui.theme.TextSecondary
import de.motolean.pro.ui.theme.TextMuted
import de.motolean.pro.ui.theme.WarnAmber
import de.motolean.pro.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot

private enum class RidePage(val label: String) {
    OVERVIEW("Übersicht"), ROUTE("Karte"), CORNERS("Kurven"), COMPARE("Vergleich"), VIDEO("Video")
}
private data class DetailAnalysis(val id: String, val route: RouteGeometry?, val corners: List<CornerDetail>)

@Composable
fun StatsScreen(
    summaries: List<RideSummary>,
    selectedRide: RideRecord?,
    settings: AppSettings,
    onSelectRide: (String) -> Unit,
    onLoadSample: () -> Unit,
    onDeleteRide: (String) -> Unit,
    onExportRide: (ExportFormat) -> Unit,
    onImport: () -> Unit,
    onExportSrt: (Long, Long) -> Unit,
    busy: Boolean = false,
    membership: Membership,
    storeAllowed: Boolean,
    onUpgrade: () -> Unit,
    showBanner: Boolean,
    banner: @Composable () -> Unit
) {
    var page by remember { mutableStateOf(RidePage.OVERVIEW) }
    var scrubIndex by remember(selectedRide?.summary?.id) { mutableStateOf<Int?>(null) }
    var delete by remember { mutableStateOf<RideSummary?>(null) }
    val listState = rememberLazyListState()
    val real = remember(summaries) { summaries.filterNot { it.isSample } }
    val demoCount = summaries.size - real.size
    val detail by produceState<DetailAnalysis?>(initialValue = null, key1 = selectedRide, key2 = membership.unlocked) {
        value = null
        val record = selectedRide ?: return@produceState
        value = withContext(Dispatchers.Default) {
            DetailAnalysis(record.summary.id, RideAnalysis.route(record.samples),
                if (membership.unlocked) RideAnalysis.corners(record.samples, record.summary.cornerThresholdDeg) else emptyList())
        }
    }
    fun locked(page: RidePage) = when (page) {
        RidePage.CORNERS -> !membership.allows(ProFeature.CORNER_DETAILS)
        RidePage.COMPARE -> !membership.allows(ProFeature.RIDE_COMPARISON)
        RidePage.VIDEO -> !membership.allows(ProFeature.VIDEO)
        else -> false
    }
    val matchingDetail = detail?.takeIf { it.id == selectedRide?.summary?.id }
    LaunchedEffect(page, selectedRide?.summary?.id) { listState.scrollToItem(0) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item("header") {
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Touren", style = MaterialTheme.typography.headlineMedium, color = PureWhite)
                    Text("${real.size} echte Fahrten · $demoCount Demo", fontSize = 12.sp, color = TextSecondary)
                }
                OutlinedButton(onClick = onImport, enabled = !busy) {
                    Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp)); Text("Import")
                }
            }
        }
        if (showBanner) item("banner") { banner() }
        if (busy) item("busy") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text("Tour wird verarbeitet …", color = TextSecondary, fontSize = 12.sp)
            }
        }
        if (summaries.isEmpty()) {
            item("empty") {
                TelemetryCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                        Icon(Icons.Rounded.TwoWheeler, contentDescription = null, tint = TelemetryCyan, modifier = Modifier.size(44.dp))
                        Text("Noch keine Touren", style = MaterialTheme.typography.titleMedium, color = PureWhite)
                        Text("Importiere eine MotoLean-JSON/CSV oder lade zwei Beispieltouren zum Ausprobieren.",
                            color = TextSecondary, fontSize = 13.sp)
                        Button(onClick = onLoadSample, enabled = !busy) { Text("2 Beispieltouren laden") }
                    }
                }
            }
        } else {
            item("rides") {
                SectionHeader("Tour auswählen")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(summaries, key = { it.id }) { summary ->
                        val active = summary.id == selectedRide?.summary?.id
                        Surface(
                            modifier = Modifier.width(178.dp).clickable(enabled = !busy) { onSelectRide(summary.id) },
                            color = if (active) SurfaceElevated else SurfaceCarbon, shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, if (active) TelemetryCyan else StrokeSubtle)
                        ) {
                            Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(if (summary.isSample) "DEMO" else if (summary.hasAbsoluteTime) FormatUtils.formatDateTime(summary.startedAtMs) else "IMPORT · ohne UTC",
                                    color = if (summary.isSample) WarnAmber else TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(summary.name, color = PureWhite, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                                Text(FormatUtils.formatDistance(summary.distanceMeters, settings.speedUnit.distanceFactorFromMeters,
                                    settings.speedUnit.distanceLabel), color = TelemetryCyan, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    }
                    item("load-demos") {
                        OutlinedButton(onClick = onLoadSample, enabled = !busy, modifier = Modifier.height(76.dp)) { Text("+ Demo") }
                    }
                }
            }
            item("tabs") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RidePage.entries.forEach { entry ->
                        SelectablePill(if (locked(entry)) "${entry.label} · Pro" else entry.label, page == entry, { page = entry }, accentColor = TelemetryCyan)
                    }
                }
            }

            val record = selectedRide
            if (locked(page)) {
                item("locked-$page") { LockedProFeature(page.label, onUpgrade, storeAllowed) }
            } else if (page == RidePage.COMPARE) {
                item("compare") { CompareRides(summaries, settings) }
            } else if (record == null) {
                item("select") { TelemetryCard { Text("Wähle eine Tour zum Auswerten.", color = TextSecondary) } }
            } else {
                val summary = record.summary
                when (page) {
                    RidePage.OVERVIEW -> {
                        item("summary") {
                            OverviewCard(summary, settings)
                        }
                        if (record.samples.size > 1) {
                            item("timeline") {
                                TelemetryCard {
                                    SectionHeader("Schräglagenverlauf", "${FormatUtils.formatDuration(record.samples.last().tMs)} · antippen oder ziehen")
                                    RideTimelineCanvas(record.samples, scrubIndex, { scrubIndex = it }, Modifier.fillMaxWidth().height(170.dp))
                                    scrubIndex?.let { record.samples.getOrNull(it) }?.let {
                                        Spacer(Modifier.height(8.dp))
                                        SampleMetrics(it, settings)
                                    }
                                }
                            }
                            item("histogram") {
                                TelemetryCard {
                                    SectionHeader("Verteilung", "Links / Rechts nach Winkelklasse")
                                    LeanHistogramCanvas(summary.leftBins, summary.rightBins, Modifier.fillMaxWidth().height(185.dp))
                                }
                            }
                            if (membership.allows(ProFeature.KAMM_CIRCLE)) item("gforce") {
                                TelemetryCard {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        RideGScatterCanvas(record.samples, Modifier.size(122.dp))
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                            SectionHeader("G-Kräfte", "Keine Haftungsreserve")
                                            Text("Quer max. ${FormatUtils.formatG(summary.maxLatG)} G", color = PureWhite, fontSize = 12.sp)
                                            Text("Beschleunigung ${FormatUtils.formatG(summary.maxAccelG)} G", color = TextSecondary, fontSize = 12.sp)
                                            Text("Bremsen ${FormatUtils.formatG(summary.maxBrakeG)} G", color = TextSecondary, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                        item("exports") {
                            TelemetryCard {
                                SectionHeader("Exportieren")
                                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    listOf(ExportFormat.CSV, ExportFormat.GPX, ExportFormat.JSON).forEach { format ->
                                        OutlinedButton(onClick = { onExportRide(format) }, modifier = Modifier.weight(1f), enabled = !busy && record.samples.isNotEmpty()) { Text(format.shortLabel) }
                                    }
                                }
                                OutlinedButton(onClick = {
                                    if (membership.allows(ProFeature.ADVANCED_EXPORT)) onExportRide(ExportFormat.TELEMETRY_OVERLAY)
                                    else onUpgrade()
                                },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = if (membership.allows(ProFeature.ADVANCED_EXPORT)) !busy && summary.hasAbsoluteTime && record.samples.isNotEmpty() else storeAllowed) {
                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp)); Text(if (membership.allows(ProFeature.ADVANCED_EXPORT)) "Telemetry Overlay CSV" else "Overlay CSV · Pro")
                                }
                                if (!summary.hasAbsoluteTime) Text("Keine absolute UTC-Zeit vorhanden. Video-SRT mit manuellem Offset nutzen.", color = TextSecondary, fontSize = 11.sp)
                            }
                        }
                        item("overall") {
                            TelemetryCard {
                                SectionHeader("Gesamtbilanz", "Nur echte Fahrten")
                                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                                    MetricMiniBox("Distanz", String.format(java.util.Locale.GERMAN, "%.1f",
                                        real.sumOf { it.distanceMeters } * settings.speedUnit.distanceFactorFromMeters),
                                        PureWhite, settings.speedUnit.distanceLabel, Modifier.weight(1f))
                                    MetricMiniBox("Fahrtzeit", FormatUtils.formatDuration(real.sumOf { it.durationMs }), TelemetryCyan,
                                        modifier = Modifier.weight(1f))
                                    MetricMiniBox("Kurven", real.sumOf { it.leftCorners + it.rightCorners }.toString(), PureWhite, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                        item("delete") {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(summary.name, color = TextSecondary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                IconButton(onClick = { delete = summary }, enabled = !busy) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Tour löschen", tint = TextSecondary)
                                }
                            }
                        }
                    }
                    RidePage.ROUTE -> item("map") {
                        TelemetryCard {
                            SectionHeader("GPS-Strecke", "Offline · Nord oben")
                            if (matchingDetail == null) Text("Strecke wird berechnet …", color = TextSecondary)
                            else if (matchingDetail.route == null) Text("Keine gültigen GPS-Punkte in dieser Tour.", color = TextSecondary)
                            else RouteMap(matchingDetail.route, record.samples, scrubIndex, { scrubIndex = it }, settings)
                        }
                    }
                    RidePage.CORNERS -> {
                        item("corner-heading") {
                            SectionHeader("Einzelkurven", "Erkennung ab ${summary.cornerThresholdDeg.toInt()}° · L/R · keine Sicherheitsbewertung")
                        }
                        val corners = matchingDetail?.corners
                        if (corners == null) item("wait-corners") { Text("Kurven werden analysiert …", color = TextSecondary) }
                        else if (corners.isEmpty()) item("no-corners") { TelemetryCard { Text("Keine Kurven über der Schwelle erkannt.", color = TextSecondary) } }
                        else items(corners.size, key = { i -> "corner-$i" }) { i ->
                            val detailItem = corners[i]
                            CornerCard(i + 1, detailItem, record.samples, settings) {
                                scrubIndex = detailItem.peakIndex
                                page = if (matchingDetail?.route != null && record.samples[detailItem.peakIndex].gpsOk) RidePage.ROUTE else RidePage.OVERVIEW
                            }
                        }
                    }
                    RidePage.VIDEO -> item("video") {
                        TelemetryCard {
                            SectionHeader("Video-Telemetrie", "Lokale Vorschau und synchronisierte Untertitel")
                            if (record.samples.isEmpty()) Text("Keine Messdaten verfügbar.", color = TextSecondary)
                            else VideoTelemetryPreview(record, settings, onExportSrt)
                        }
                    }
                    RidePage.COMPARE -> Unit
                }
            }
        }
        item("bottom") { Spacer(Modifier.height(8.dp)) }
    }

    delete?.let { summary ->
        AlertDialog(onDismissRequest = { delete = null }, title = { Text("Tour löschen?") },
            text = { Text("„${summary.name}“ wird dauerhaft gelöscht.") },
            confirmButton = { TextButton(onClick = { delete = null; onDeleteRide(summary.id) }) { Text("Löschen", color = SportRed) } },
            dismissButton = { TextButton(onClick = { delete = null }) { Text("Abbrechen") } })
    }
}

@Composable
private fun OverviewCard(s: RideSummary, settings: AppSettings) {
    TelemetryCard(backgroundColor = SurfaceCarbon) {
        Text(s.name, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = PureWhite)
        Text(if (s.isSample) "Simulierte Tour" else if (s.hasAbsoluteTime) FormatUtils.formatDateTime(s.startedAtMs) else "Import ohne UTC-Zeit",
            fontSize = 12.sp, color = if (s.isSample) WarnAmber else TextSecondary)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f).background(Color(0xFF102631), RoundedCornerShape(13.dp)).padding(12.dp)) {
                Text("MAX LINKS", color = TelemetryCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(FormatUtils.formatDeg(s.maxLeftDeg, true), fontSize = 31.sp, fontWeight = FontWeight.Black, color = PureWhite)
            }
            Column(Modifier.weight(1f).background(Color(0xFF301D25), RoundedCornerShape(13.dp)).padding(12.dp)) {
                Text("MAX RECHTS", color = Color(0xFFFF9867), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(FormatUtils.formatDeg(s.maxRightDeg, true), fontSize = 31.sp, fontWeight = FontWeight.Black, color = PureWhite)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricMiniBox("Distanz", String.format(java.util.Locale.GERMAN,"%.1f", s.distanceMeters * settings.speedUnit.distanceFactorFromMeters),
                PureWhite, settings.speedUnit.distanceLabel, Modifier.weight(1f))
            MetricMiniBox("Aktiv", FormatUtils.formatDuration(s.durationMs), PureWhite, modifier = Modifier.weight(1f))
            MetricMiniBox("Kurven", "${s.leftCorners}/${s.rightCorners}", PureWhite, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun SampleMetrics(s: TelemetrySample, settings: AppSettings) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            MetricMiniBox("Zeit", FormatUtils.formatDuration(s.tMs), PureWhite, modifier = Modifier.weight(1f))
            MetricMiniBox("Lean", FormatUtils.formatDeg(s.leanDeg, true), if (s.leanDeg < 0) TelemetryCyan else SportRed, modifier = Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            MetricMiniBox("Tempo", speed(s, settings), PureWhite, settings.speedUnit.label, Modifier.weight(1f))
            MetricMiniBox("G", FormatUtils.formatG(hypot(s.gLat, s.gLon)), PureWhite, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun CornerCard(number: Int, corner: CornerDetail, samples: List<TelemetrySample>, settings: AppSettings, onInspect: () -> Unit) {
    val start = samples[corner.startIndex]
    val peak = samples[corner.peakIndex]
    val end = samples[corner.endIndex]
    val color = if (corner.right) Color(0xFFFF9867) else TelemetryCyan
    TelemetryCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Kurve $number · ${if (corner.right) "Rechts" else "Links"}", fontSize = 14.sp, color = PureWhite, fontWeight = FontWeight.Bold)
                Text("${FormatUtils.formatDuration(start.tMs)} – ${FormatUtils.formatDuration(end.tMs)} · ${String.format(java.util.Locale.GERMAN, "%.1f", corner.durationMs / 1000.0)} s",
                    color = TextSecondary, fontSize = 11.sp)
            }
            Text(FormatUtils.formatDeg(abs(peak.leanDeg), true), color = color, fontSize = 29.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.height(9.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            MetricMiniBox("Eingang", speed(start, settings), PureWhite, settings.speedUnit.label, Modifier.weight(1f))
            MetricMiniBox("Scheitel*", speed(peak, settings), color, settings.speedUnit.label, Modifier.weight(1f))
            MetricMiniBox("Ausgang", speed(end, settings), PureWhite, settings.speedUnit.label, Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Ø ${FormatUtils.formatDeg(corner.meanLeanDeg, true)}  ·  Quer ${FormatUtils.formatG(corner.maxLateralG)} G",
                color = TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = onInspect) { Text("Messpunkt") }
        }
        Text("* Zeitpunkt der größten gemessenen Schräglage", color = TextMuted, fontSize = 10.sp)
    }
}

private fun speed(sample: TelemetrySample, settings: AppSettings): String =
    RideAnalysis.speedOrNull(sample)?.let { FormatUtils.formatSpeed(it, settings.speedUnit.factorFromMs) } ?: "–"

@Composable
private fun CompareRides(summaries: List<RideSummary>, settings: AppSettings) {
    var demos by remember { mutableStateOf(summaries.none { !it.isSample }) }
    val candidates = remember(summaries, demos) { summaries.filter { it.isSample == demos } }
    var ids by remember(demos) { mutableStateOf(candidates.take(2).map { it.id }.toSet()) }
    LaunchedEffect(candidates) { ids = ids.intersect(candidates.map { it.id }.toSet()) }
    val chosen = candidates.filter { it.id in ids }.take(3)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectablePill("Echte Touren", !demos, { demos = false }, Modifier.weight(1f), TelemetryCyan)
            SelectablePill("Demo", demos, { demos = true }, Modifier.weight(1f), TelemetryCyan)
        }
        TelemetryCard {
            SectionHeader("Bis zu drei Touren auswählen", "Vergleich gleicher Datentypen")
            if (candidates.isEmpty()) Text("Keine Touren in dieser Gruppe.", color = TextSecondary)
            else LazyColumn(Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                items(candidates, key = { it.id }) { s ->
                    val selected = s.id in ids
                    Row(Modifier.fillMaxWidth().clickable(enabled = selected || ids.size < 3) {
                        ids = if (selected) ids - s.id else ids + s.id
                    }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(selected, onCheckedChange = null, enabled = selected || ids.size < 3)
                        Column(Modifier.padding(start = 7.dp).weight(1f)) {
                            Text(s.name, color = PureWhite, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (s.hasAbsoluteTime) FormatUtils.formatDateTime(s.startedAtMs) else "Import ohne UTC",
                                fontSize = 10.sp, color = TextSecondary)
                        }
                    }
                }
            }
        }
        if (chosen.size < 2) Text("Wähle mindestens zwei Touren.", color = TextSecondary, fontSize = 12.sp)
        else TelemetryCard {
            SectionHeader("Vergleich", "Messwerte sind nicht mit tatsächlicher Reifenhaftung gleichzusetzen.")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Messwert", color = TextSecondary, fontSize = 11.sp, modifier = Modifier.weight(1.05f))
                chosen.forEach { Text(it.name, color = PureWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).padding(3.dp), maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            CompareRow("Distanz", chosen.map { FormatUtils.formatDistance(it.distanceMeters, settings.speedUnit.distanceFactorFromMeters, settings.speedUnit.distanceLabel) })
            CompareRow("Aktive Zeit", chosen.map { FormatUtils.formatDuration(it.durationMs) })
            CompareRow("Max L", chosen.map { FormatUtils.formatDeg(it.maxLeftDeg, true) }, TelemetryCyan)
            CompareRow("Max R", chosen.map { FormatUtils.formatDeg(it.maxRightDeg, true) }, Color(0xFFFF9867))
            CompareRow("Ø Kurve", chosen.map { FormatUtils.formatDeg(it.avgCornerLeanDeg, true) })
            CompareRow("Kurven L/R", chosen.map { "${it.leftCorners}/${it.rightCorners}" })
            CompareRow("Ø Fahrt-Tempo", chosen.map { "${FormatUtils.formatSpeed(it.avgSpeedMs, settings.speedUnit.factorFromMs)} ${settings.speedUnit.label}" })
            CompareRow("Max Quer-G", chosen.map { FormatUtils.formatG(it.maxLatG) })
        }
    }
}

@Composable
private fun CompareRow(label: String, values: List<String>, color: Color = PureWhite) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextSecondary, fontSize = 11.sp, modifier = Modifier.weight(1.05f))
        values.forEach { Text(it, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(3.dp)) }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(StrokeSubtle))
}
