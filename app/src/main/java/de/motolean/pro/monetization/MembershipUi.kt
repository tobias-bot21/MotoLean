package de.motolean.pro.monetization

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.motolean.pro.ui.components.TelemetryCard
import de.motolean.pro.ui.theme.TelemetryCyan
import de.motolean.pro.ui.theme.TextSecondary

@Composable
fun MembershipCard(state: Membership, safe: Boolean, onUpgrade: () -> Unit, onRestore: () -> Unit,
                   onReset: () -> Unit, onEnableAds: () -> Unit, onDisableAds: () -> Unit, onPrivacy: () -> Unit) {
    TelemetryCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(when {
                state.mode == StoreMode.OFFLINE_BETA -> "MotoLean · Offline-Beta"
                state.pro -> "MotoLean Pro"
                else -> "MotoLean Free"
            }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (state.mode != StoreMode.OFFLINE_BETA) {
                Text(if (state.pro) "Alle Pro-Funktionen freigeschaltet · werbefrei"
                    else "Live-Messung, GPS, Aufzeichnung, Tourübersicht und Rohdatenexport bleiben frei.", color = TextSecondary)
                if (!state.pro) Button(onClick = onUpgrade, enabled = safe && !state.busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.mode == StoreMode.LOCAL_PREVIEW) "Pro testen · 4,99 € (Simulation)"
                        else "MotoLean Pro ansehen")
                }
                OutlinedButton(onClick = onRestore, enabled = safe && !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Kauf wiederherstellen") }
                if (state.mode == StoreMode.LOCAL_PREVIEW && state.pro)
                    TextButton(onClick = onReset, enabled = safe) { Text("Testkauf zurücksetzen") }
                if (!state.pro || state.adsOptedIn) {
                    if (state.adsOptedIn) OutlinedButton(onClick = onDisableAds) { Text("Testwerbung ausschalten") }
                    else OutlinedButton(onClick = onEnableAds, enabled = safe && !state.busy) { Text("Testwerbung im Stand aktivieren") }
                }
                if (state.privacyOptions) TextButton(onClick = onPrivacy, enabled = safe) { Text("Werbe-Datenschutzoptionen") }
                if (!safe) Text("Käufe und Werbung sind bei laufender oder pausierter Tour gesperrt.", color = TextSecondary)
            }
            if (state.status.isNotBlank()) Text(state.status, color = TextSecondary)
        }
    }
}

@Composable
fun ProDialog(state: Membership, safe: Boolean, onDismiss: () -> Unit, onBuy: () -> Unit, onRestore: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("MotoLean Pro", color = TelemetryCyan, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(state.price?.let { "$it · einmalig, kein Abo" } ?: "Einmaliger Pro-Kauf geplant · kein Abo")
                Text("• Werbefrei\n• Kamm-Kreis (G-Kraft-Diagramm)\n• Einzelkurven und Tourvergleich\n• Video-Telemetrie und SRT\n• Overlay-CSV")
                Text("Aufzeichnungen, Standard-CSV, GPX und JSON bleiben frei.", color = TextSecondary)
                if (state.mode == StoreMode.LOCAL_PREVIEW) Text("Nur lokale Simulation. Keine Zahlung.", color = TextSecondary)
                if (state.pending) Text("Zahlung ausstehend – noch nicht freigeschaltet.", color = TextSecondary)
                if (state.status.isNotBlank()) Text(state.status, color = TextSecondary)
                TextButton(onClick = onRestore, enabled = safe && !state.busy) { Text("Kauf wiederherstellen") }
            }
        },
        confirmButton = {
            Button(onClick = onBuy, enabled = safe && !state.busy && !state.pending && !state.unlocked && state.purchaseAvailable) {
                Text(if (state.mode == StoreMode.LOCAL_PREVIEW) "Testkauf simulieren" else state.price?.let { "Einmalig $it" } ?: "Nicht verfügbar")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Schließen") } }
    )
}

@Composable
fun LockedProFeature(title: String, onUpgrade: () -> Unit, enabled: Boolean) {
    TelemetryCard {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Mit MotoLean Pro freischalten. Deine aufgezeichneten Daten bleiben erhalten.", color = TextSecondary)
        OutlinedButton(onClick = onUpgrade, enabled = enabled, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Pro ansehen") }
    }
}
