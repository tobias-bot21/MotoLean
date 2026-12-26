package de.motolean.pro.monetization

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Offline closed beta: full access, no Billing or Ads SDK on the classpath. */
class StoreController(context: Context, safe: () -> Boolean) : MonetizationController {
    override val membership = MutableStateFlow(Membership(StoreMode.OFFLINE_BETA,
        status = "Alle Funktionen sind in der Offline-Beta frei. Keine Werbung oder Käufe.")).asStateFlow()
    override fun refresh() {}
    override fun buy(activity: Activity) {}
    override fun restore() {}
    override fun enableAds(activity: Activity) {}
    override fun disableAds() {}
    override fun privacy(activity: Activity) {}
    override fun close() {}
    @Composable override fun Banner() {}
}
