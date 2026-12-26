package de.motolean.pro.monetization

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.Composable
import de.motolean.pro.ui.components.TelemetryCard
import androidx.compose.material3.Text
import de.motolean.pro.ui.theme.TextSecondary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Debug-only, deliberately no SDK, network, payment or real ad request. */
class StoreController(context: Context, private val safe: () -> Boolean) : MonetizationController {
    private val prefs = context.getSharedPreferences("debug_pro_preview", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(Membership(StoreMode.LOCAL_PREVIEW,
        pro = prefs.getBoolean("unlocked", false), price = "4,99 €", purchaseAvailable = true,
        status = "Lokale Vorschau – kein echtes Geld.", adsReady = true))
    override val membership = state.asStateFlow()
    override fun refresh() { state.value = state.value.copy(pro = prefs.getBoolean("unlocked", false)) }
    override fun buy(activity: Activity) {
        if (!safe()) return
        prefs.edit().putBoolean("unlocked", true).apply()
        state.value = state.value.copy(pro = true, status = "Test-Pro aktiviert. Es wurde nichts berechnet.")
    }
    override fun restore() {
        if (!safe()) return
        refresh()
        state.value = state.value.copy(status = if (state.value.pro) "Testkauf wiederhergestellt." else "Kein lokaler Testkauf vorhanden.")
    }
    override fun resetPreview() {
        if (!safe()) return
        prefs.edit().remove("unlocked").apply()
        state.value = state.value.copy(pro = false, status = "Testkauf zurückgesetzt.")
    }
    override fun enableAds(activity: Activity) {
        if (safe()) state.value = state.value.copy(adsOptedIn = true)
    }
    override fun disableAds() { state.value = state.value.copy(adsOptedIn = false) }
    override fun privacy(activity: Activity) {}
    override fun close() {}
    @Composable override fun Banner() {
        TelemetryCard {
            Text("Werbung · lokale Testfläche", color = TextSecondary)
            Text("Keine Anzeige geladen. Keine Datenübertragung.", color = TextSecondary)
        }
    }
}
