package de.motolean.pro.ui.components

import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.motolean.pro.analysis.RideAnalysis
import de.motolean.pro.analysis.VideoTelemetry
import de.motolean.pro.model.AppSettings
import de.motolean.pro.model.RideRecord
import de.motolean.pro.model.TelemetrySample
import de.motolean.pro.ui.theme.PureWhite
import de.motolean.pro.ui.theme.SportRed
import de.motolean.pro.ui.theme.TelemetryCyan
import de.motolean.pro.ui.theme.TextMuted
import de.motolean.pro.ui.theme.TextSecondary
import de.motolean.pro.ui.theme.WarnAmber
import de.motolean.pro.util.FormatUtils
import kotlinx.coroutines.delay
import android.os.SystemClock
import kotlin.math.hypot

@Composable
fun VideoTelemetryPreview(
    ride: RideRecord,
    settings: AppSettings,
    onExportSrt: (Long, Long) -> Unit
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var videoUri by remember(ride.summary.id) { mutableStateOf<Uri?>(null) }
    var view by remember { mutableStateOf<VideoView?>(null) }
    var generation by remember { mutableStateOf(0) }
    var durationMs by remember(ride.summary.id) { mutableLongStateOf(ride.samples.lastOrNull()?.tMs ?: 0L) }
    var positionMs by remember(ride.summary.id) { mutableLongStateOf(0L) }
    var offsetText by remember(ride.summary.id) { mutableStateOf("0") }
    val enteredOffset = offsetText.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in -86400.0..86400.0 }
    val offsetMs = ((enteredOffset ?: 0.0) * 1000).toLong()
    var playing by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            view?.stopPlayback()
            view = null
            playing = false
            ready = false
            error = null
            durationMs = 0L
            positionMs = 0L
            generation++
            videoUri = uri
        }
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                playing = false
                view?.pause()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            view?.stopPlayback()
        }
    }

    LaunchedEffect(playing, view, durationMs) {
        var last = SystemClock.elapsedRealtime()
        while (playing) {
            val now = SystemClock.elapsedRealtime()
            if (!dragging) {
                positionMs = if (videoUri != null) (view?.currentPosition?.toLong() ?: positionMs)
                    else (positionMs + (now - last)).coerceAtMost(durationMs)
                if (positionMs >= durationMs && durationMs > 0) playing = false
            }
            last = now
            delay(65L)
        }
    }

    val sample = if (enteredOffset != null) VideoTelemetry.sampleAtVideo(ride.samples, positionMs, offsetMs) else null
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = { picker.launch(arrayOf("video/*")) }, modifier = Modifier.weight(1f)) {
                Text(if (videoUri == null) "Video auswählen" else "Video wechseln")
            }
            if (videoUri != null) OutlinedButton(onClick = {
                playing = false
                view?.stopPlayback()
                view = null
                videoUri = null
                durationMs = ride.samples.lastOrNull()?.tMs ?: 0L
                positionMs = 0L
                ready = false
                error = null
            }) { Text("Ohne Clip") }
        }
        Box(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF080D14))) {
            val uri = videoUri
            if (uri != null) {
                androidx.compose.runtime.key(uri, generation) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                view = this
                                setOnPreparedListener { player ->
                                    durationMs = player.duration.toLong().coerceAtLeast(0L)
                                    ready = true
                                    error = null
                                    seekTo(0)
                                }
                                setOnCompletionListener { playing = false; positionMs = durationMs }
                                setOnErrorListener { _, _, _ ->
                                    error = "Video kann auf diesem Gerät nicht abgespielt werden."
                                    ready = false
                                    playing = false
                                    true
                                }
                                setVideoURI(uri)
                            }
                        }
                    )
                }
            } else {
                Canvas(Modifier.fillMaxSize()) {
                    for (i in 0..8) {
                        val y = size.height * (i / 8f)
                        drawLine(Color(0xFF1F2B3D), Offset(0f, y), Offset(size.width, y), 1f)
                    }
                    val mid = Offset(size.width / 2f, size.height * 0.38f)
                    rotate(degrees = sample?.leanDeg ?: 0f, pivot = mid) {
                        drawLine(TelemetryCyan, mid - Offset(size.width * 0.22f, 0f),
                            mid + Offset(size.width * 0.22f, 0f), 3.dp.toPx(), StrokeCap.Round)
                        drawLine(PureWhite, mid, mid - Offset(0f, 22.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
                    }
                    drawCircle(PureWhite, radius = 3.dp.toPx(), center = mid)
                }
                Text("TELEMETRIE-VORSCHAU", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopCenter).padding(10.dp))
            }
            VideoHud(sample, settings, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp))
        }
        error?.let { Text(it, color = WarnAmber, fontSize = 12.sp) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(enabled = durationMs > 0 && (videoUri == null || ready), onClick = {
                if (playing) { playing = false; view?.pause() }
                else {
                    if (positionMs >= durationMs) { positionMs = 0L; view?.seekTo(0) }
                    view?.start()
                    playing = true
                }
            }) { Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = if (playing) "Pause" else "Wiedergabe") }
            Slider(value = positionMs.toFloat().coerceIn(0f, durationMs.coerceAtLeast(1L).toFloat()),
                onValueChange = { dragging = true; positionMs = it.toLong() },
                onValueChangeFinished = { view?.seekTo(positionMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()); dragging = false },
                valueRange = 0f..durationMs.coerceAtLeast(1L).toFloat(), enabled = durationMs > 0,
                modifier = Modifier.weight(1f))
            Text("${FormatUtils.formatDuration(positionMs)} / ${FormatUtils.formatDuration(durationMs)}",
                color = TextSecondary, fontSize = 11.sp)
        }
        Text("Synchronisation", color = PureWhite, fontWeight = FontWeight.Bold)
        Text("Positiver Offset: Das Video startet später als die Tour. Stelle die passende Stelle ein und prüfe das Overlay.",
            color = TextSecondary, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            OutlinedButton(onClick = { offsetText = ((offsetMs - 1000L) / 1000.0).toString() }) { Text("−1 s") }
            OutlinedTextField(value = offsetText, onValueChange = { if (it.length <= 12) offsetText = it },
                modifier = Modifier.weight(1f), label = { Text("Offset (s)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = enteredOffset == null)
            OutlinedButton(onClick = { offsetText = ((offsetMs + 1000L) / 1000.0).toString() }) { Text("+1 s") }
        }
        Text("Ride-Zeit: ${if (positionMs + offsetMs >= 0L) FormatUtils.formatDuration(positionMs + offsetMs) else "vor Aufzeichnung"}",
            color = TextSecondary, fontSize = 12.sp)
        Button(onClick = { onExportSrt(offsetMs, durationMs) },
            enabled = enteredOffset != null && durationMs > 0 && ride.samples.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Text("Synchronisierte SRT exportieren")
        }
        Text("SRT ist eine separate Untertiteldatei für Videoeditoren. Der Originalclip bleibt unverändert; die App rendert kein neues Video.",
            color = TextSecondary, fontSize = 11.sp)
    }
}

@Composable
private fun VideoHud(sample: TelemetrySample?, settings: AppSettings, modifier: Modifier) {
    Row(modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xDD0A1019)).padding(9.dp),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("LEAN", color = TextSecondary, fontSize = 9.sp)
            Text(sample?.let(VideoTelemetry::leanLabel) ?: "–", color = if ((sample?.leanDeg ?: 0f) < 0f) TelemetryCyan else SportRed,
                fontSize = 21.sp, fontWeight = FontWeight.Bold)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(settings.speedUnit.label.uppercase(), color = TextSecondary, fontSize = 9.sp)
            Text(sample?.let(RideAnalysis::speedOrNull)?.let { FormatUtils.formatSpeed(it, settings.speedUnit.factorFromMs) } ?: "–",
                color = PureWhite, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("G", color = TextSecondary, fontSize = 9.sp)
            Text(sample?.let { FormatUtils.formatG(hypot(it.gLat, it.gLon)) } ?: "–",
                color = PureWhite, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }
    }
}
