package de.motolean.pro.monetization

import android.app.Activity
import androidx.compose.runtime.Composable
import de.motolean.pro.model.AppTab
import kotlinx.coroutines.flow.StateFlow

const val PRO_PRODUCT_ID = "motolean_pro_lifetime"

enum class StoreMode { OFFLINE_BETA, LOCAL_PREVIEW, PLAY_TEST }
enum class ProFeature { KAMM_CIRCLE, CORNER_DETAILS, RIDE_COMPARISON, VIDEO, ADVANCED_EXPORT }

data class Membership(
    val mode: StoreMode,
    val pro: Boolean = false,
    val pending: Boolean = false,
    val busy: Boolean = false,
    val price: String? = null,
    val purchaseAvailable: Boolean = false,
    val status: String = "",
    val adsOptedIn: Boolean = false,
    val adsReady: Boolean = false,
    val privacyOptions: Boolean = false
) {
    val unlocked: Boolean get() = pro || mode == StoreMode.OFFLINE_BETA
    fun allows(feature: ProFeature): Boolean = when (feature) {
        ProFeature.KAMM_CIRCLE, ProFeature.CORNER_DETAILS, ProFeature.RIDE_COMPARISON,
        ProFeature.VIDEO, ProFeature.ADVANCED_EXPORT -> unlocked
    }
}

/** No banners or purchase surfaces in live/ calibration screens or when any recording is open (including paused). */
fun canShowStore(tab: AppTab, recordingOpen: Boolean, foreground: Boolean): Boolean =
    foreground && !recordingOpen && (tab == AppTab.SETTINGS || tab == AppTab.STATS)

fun canShowBanner(state: Membership, tab: AppTab, recordingOpen: Boolean, foreground: Boolean): Boolean =
    canShowStore(tab, recordingOpen, foreground) && !state.unlocked && !state.pending &&
        state.adsOptedIn && state.adsReady && !state.busy

interface MonetizationController {
    val membership: StateFlow<Membership>
    fun refresh()
    fun buy(activity: Activity)
    fun restore()
    fun resetPreview() {}
    fun enableAds(activity: Activity)
    fun disableAds()
    fun privacy(activity: Activity)
    fun close()
    @Composable fun Banner()
}
