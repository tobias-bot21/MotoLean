package de.motolean.pro.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

internal enum class LegalPage(val label: String, val asset: String? = null) {
    MENU("Rechtliches"),
    IMPRINT("Impressum", "impressum_de.txt"),
    PRIVACY("Datenschutzerklärung", "privacy_de.txt"),
    TERMS("Nutzungshinweise", "terms_de.txt")
}

@Composable
internal fun LegalDialog(
    page: LegalPage,
    onSelect: (LegalPage) -> Unit,
    onDismiss: () -> Unit,
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    val support = remember(context) {
        context.assets.open("support_email.txt").bufferedReader(Charsets.UTF_8).use { it.readText().trim() }
    }
    key(page) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(page.label) },
            text = {
                Column(
                    Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (page == LegalPage.MENU) {
                        Text("TOVEX Studios · MotoLean", style = MaterialTheme.typography.titleMedium)
                        LegalPage.entries.filter { it.asset != null }.forEach { document ->
                            OutlinedButton(onClick = { onSelect(document) }, modifier = Modifier.fillMaxWidth()) {
                                Text(document.label)
                            }
                        }
                        SelectionContainer { Text(support, style = MaterialTheme.typography.bodyMedium) }
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", support, null))
                                runCatching { context.startActivity(intent) }
                                    .onFailure { onShowToast("Keine E-Mail-App verfügbar. Die Adresse kann kopiert werden.") }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Support per E-Mail")
                        }
                    } else {
                        val document = remember(page, context) {
                            runCatching {
                                context.assets.open(requireNotNull(page.asset)).bufferedReader(Charsets.UTF_8)
                                    .use { it.readText() }
                            }.getOrElse { "Dokument konnte nicht geladen werden. Kontakt: $support" }
                        }
                        SelectionContainer { Text(document, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
            dismissButton = if (page != LegalPage.MENU) {
                { TextButton(onClick = { onSelect(LegalPage.MENU) }) { Text("Zurück") } }
            } else null
        )
    }
}
