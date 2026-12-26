package de.motolean.pro.monetization

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.android.billingclient.api.*
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import de.motolean.pro.BuildConfig
import de.motolean.pro.ui.theme.TextSecondary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * Play TEST variant. The CI build has purchasing disabled and uses Google's sample
 * advertising IDs. No production ad ID or private signing material is accepted here.
 */
class StoreController(context: Context, private val safe: () -> Boolean) : MonetizationController {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val cache = app.getSharedPreferences("verified_play_entitlement", Context.MODE_PRIVATE)
    private var closed = false
    private var connecting = false
    private var querying = false
    private var queryAgain = false
    private var product: ProductDetails? = null
    private var offer: ProductDetails.OneTimePurchaseOfferDetails? = null
    private var adAttempt = 0
    private var initializingAds = false
    private var adsInitialized = false
    private val consent by lazy { UserMessagingPlatform.getConsentInformation(app) }
    private val state = MutableStateFlow(Membership(StoreMode.PLAY_TEST,
        pro = BuildConfig.ENABLE_BILLING_TESTS && cachedPurchaseValid(),
        status = if (BuildConfig.ENABLE_BILLING_TESTS) "Google-Play-Testkauf" else "Käufe in diesem Testbuild deaktiviert."))
    override val membership = state.asStateFlow()

    private fun dispatch(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (!closed) block()
        } else main.post { if (!closed) block() }
    }

    private val billing: BillingClient? = if (!BuildConfig.ENABLE_BILLING_TESTS) null else
        BillingClient.newBuilder(app)
            .setListener { result, purchases -> dispatch {
                state.value = state.value.copy(busy = false)
                when (result.responseCode) {
                    BillingClient.BillingResponseCode.OK -> {
                        purchases?.let { processPurchases(it, authoritative = false) }
                        queryOwnership()
                    }
                    BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> queryOwnership()
                    BillingClient.BillingResponseCode.USER_CANCELED -> status("Kauf abgebrochen.")
                    else -> status("Kauf nicht abgeschlossen. Bitte erneut versuchen.")
                }
            } }
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build()

    private fun status(message: String) { state.value = state.value.copy(status = message) }

    override fun refresh() {
        val client = billing ?: return
        if (closed) return
        if (client.isReady) {
            queryOwnership()
            queryProduct()
        } else if (!connecting) {
            connecting = true
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) = dispatch {
                    connecting = false
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                        queryOwnership()
                        queryProduct()
                    } else status("Google Play nicht verfügbar. Bestehende bestätigte Käufe bleiben lokal nutzbar.")
                }
                override fun onBillingServiceDisconnected() = dispatch {
                    connecting = false
                    product = null
                    offer = null
                    state.value = state.value.copy(purchaseAvailable = false, busy = false)
                }
            })
        }
    }

    private fun queryProduct() {
        val client = billing ?: return
        product = null
        offer = null
        state.value = state.value.copy(price = null, purchaseAvailable = false)
        val query = QueryProductDetailsParams.newBuilder().setProductList(listOf(
            QueryProductDetailsParams.Product.newBuilder().setProductId(PRO_PRODUCT_ID)
                .setProductType(BillingClient.ProductType.INAPP).build()
        )).build()
        client.queryProductDetailsAsync(query) { result, details -> dispatch {
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                product = details.productDetailsList.firstOrNull { it.productId == PRO_PRODUCT_ID }
                // Console must have a single backwards-compatible permanent BUY option, no rent/preorder.
                offer = product?.oneTimePurchaseOfferDetails?.takeIf { it.rentalDetails == null && it.preorderDetails == null }
                state.value = state.value.copy(price = offer?.formattedPrice, purchaseAvailable = offer != null)
                if (offer == null && !state.value.pro) status("Pro ist für dieses Testkonto noch nicht verfügbar.")
            } else status("Preis konnte nicht vom Play Store geladen werden.")
        } }
    }

    override fun buy(activity: Activity) {
        if (!safe() || state.value.busy || state.value.unlocked || state.value.pending) return
        val client = billing ?: return
        val item = product ?: return
        val selected = offer ?: return
        if (!client.isReady) { refresh(); return }
        val builder = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(item)
        selected.offerToken?.takeIf { it.isNotBlank() }?.let { builder.setOfferToken(it) }
        val flow = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(builder.build())).build()
        state.value = state.value.copy(busy = true)
        val result = client.launchBillingFlow(activity, flow)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            state.value = state.value.copy(busy = false)
            if (result.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) queryOwnership()
            else status("Google Play konnte den Kaufdialog nicht öffnen.")
        }
    }

    override fun restore() {
        if (!safe()) return
        if (billing == null) { status("Wiederherstellung erst im konfigurierten Play-Test verfügbar."); return }
        status("Käufe werden bei Google Play abgefragt …")
        refresh()
    }

    private fun queryOwnership() {
        val client = billing ?: return
        if (!client.isReady) return
        if (querying) { queryAgain = true; return }
        querying = true
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()) { result, purchases ->
            dispatch {
                querying = false
                state.value = state.value.copy(busy = acknowledging.isNotEmpty())
                if (result.responseCode == BillingClient.BillingResponseCode.OK) processPurchases(purchases, authoritative = true)
                else status("Käufe konnten nicht geprüft werden. Der letzte bestätigte Offline-Status bleibt erhalten.")
                if (queryAgain) { queryAgain = false; queryOwnership() }
            }
        }
    }

    private fun verified(purchase: Purchase): Boolean = runCatching {
        if (purchase.packageName != app.packageName || PRO_PRODUCT_ID !in purchase.products ||
            purchase.purchaseState != Purchase.PurchaseState.PURCHASED || purchase.purchaseToken.isBlank()) return false
        val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.decode(BuildConfig.PLAY_LICENSE_KEY, Base64.DEFAULT)))
        val verifier = Signature.getInstance("SHA1withRSA")
        verifier.initVerify(key)
        verifier.update(purchase.originalJson.toByteArray(Charsets.UTF_8))
        verifier.verify(Base64.decode(purchase.signature, Base64.DEFAULT))
    }.getOrDefault(false)

    private fun cachedPurchaseValid(): Boolean = runCatching {
        val json = cache.getString("json", null) ?: return false
        val signature = cache.getString("signature", null) ?: return false
        Purchase(json, signature).let { it.isAcknowledged && verified(it) }
    }.getOrDefault(false)

    private fun grant(purchase: Purchase) {
        cache.edit().putString("json", purchase.originalJson).putString("signature", purchase.signature).apply()
        state.value = state.value.copy(pro = true, pending = false, busy = false, adsReady = false,
            status = "Pro-Kauf bestätigt.")
    }

    private val acknowledging = mutableSetOf<String>()
    private fun processPurchases(purchases: List<Purchase>, authoritative: Boolean) {
        val relevant = purchases.filter { PRO_PRODUCT_ID in it.products && it.packageName == app.packageName }
        val purchased = relevant.firstOrNull(::verified)
        if (purchased != null) {
            if (purchased.isAcknowledged) grant(purchased)
            else if (acknowledging.add(purchased.purchaseToken)) {
                state.value = state.value.copy(busy = true, status = "Kauf wird bestätigt …")
                val params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchased.purchaseToken).build()
                billing?.acknowledgePurchase(params) { result -> dispatch {
                    acknowledging.remove(purchased.purchaseToken)
                    state.value = state.value.copy(busy = false)
                    // Re-query authoritative Play ownership; do not unlock on an ack response alone.
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) queryOwnership()
                    else status("Bestätigung ausstehend. Bitte Kauf wiederherstellen, sobald du online bist.")
                } }
            }
        } else {
            val pending = relevant.any { it.purchaseState == Purchase.PurchaseState.PENDING }
            if (authoritative) {
                cache.edit().clear().apply()
                state.value = state.value.copy(pro = false, pending = pending, busy = false,
                    status = if (pending) "Zahlung ausstehend." else "Kein bestätigter Pro-Kauf gefunden.")
            } else if (pending) state.value = state.value.copy(pending = true, status = "Zahlung ausstehend.")
        }
    }

    override fun enableAds(activity: Activity) {
        if (!safe() || state.value.unlocked || closed) return
        val attempt = ++adAttempt
        state.value = state.value.copy(adsOptedIn = true, adsReady = false, status = "Werbe-Datenschutz wird geprüft …")
        consent.requestConsentInfoUpdate(activity, ConsentRequestParameters.Builder().build(), {
            dispatch {
                if (attempt != adAttempt || !safe() || activity.isFinishing || activity.isDestroyed) return@dispatch
                state.value = state.value.copy(privacyOptions = consent.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED)
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
                    dispatch {
                        if (attempt != adAttempt) return@dispatch
                        checkConsent(attempt, error == null)
                    }
                }
            }
        }, { dispatch {
            if (attempt == adAttempt) {
                state.value = state.value.copy(adsReady = false, status = "Testwerbung nicht verfügbar: Einwilligung konnte nicht geprüft werden.")
            }
        } })
    }

    private fun checkConsent(attempt: Int, succeeded: Boolean) {
        val required = consent.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        state.value = state.value.copy(privacyOptions = required)
        if (!succeeded || !consent.canRequestAds() || !safe() || state.value.unlocked || !state.value.adsOptedIn) {
            state.value = state.value.copy(adsReady = false, status = "Keine Werbung ohne gültige Freigabe und sichere Ansicht.")
            return
        }
        if (adsInitialized) {
            state.value = state.value.copy(adsReady = true, status = "Nur Google-Testanzeigen.")
        } else if (!initializingAds) {
            initializingAds = true
            MobileAds.initialize(app) { dispatch {
                initializingAds = false
                adsInitialized = true
                if (attempt == adAttempt && safe() && state.value.adsOptedIn && !state.value.unlocked && consent.canRequestAds()) {
                    state.value = state.value.copy(adsReady = true, status = "Nur Google-Testanzeigen.")
                }
            } }
        }
    }

    override fun disableAds() {
        adAttempt++
        state.value = state.value.copy(adsOptedIn = false, adsReady = false)
    }

    override fun privacy(activity: Activity) {
        if (!safe() || !state.value.privacyOptions) return
        val attempt = ++adAttempt
        state.value = state.value.copy(adsReady = false)
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
            dispatch { if (attempt == adAttempt) checkConsent(attempt, error == null) }
        }
    }

    override fun close() {
        closed = true
        billing?.endConnection()
        main.removeCallbacksAndMessages(null)
    }

    @Composable override fun Banner() {
        val context = LocalContext.current
        val view = remember(context) {
            AdView(context).apply {
                setAdSize(AdSize.BANNER)
                adUnitId = "ca-app-pub-3940256099942544/6300978111" // Official FIXED banner test ID
                // No rider data, coordinates, ride IDs, targeting keywords or user IDs are attached.
                if (safe()) loadAd(AdRequest.Builder().build())
            }
        }
        DisposableEffect(view) { onDispose { view.destroy() } }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text("Werbung · Google-Testanzeige", color = TextSecondary)
            Box(Modifier.fillMaxWidth().height(50.dp), contentAlignment = Alignment.Center) {
                AndroidView(factory = { view })
            }
        }
    }
}
