package de.nullhundert.app

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams

/** Nullhundert Pro: ob es freigeschaltet ist und der Kauf über Google Play. Ein eigener Server ist nicht nötig. */
object Pro {

    /** Einmalkauf und Monatsabo, wie sie in der Play Console heißen müssen */
    const val ONCE = "de.nullhundert.app.pro"
    const val MONTHLY = "de.nullhundert.app.pro.monat"

    /** Die Test-APK aus GitHub hat Pro immer. */
    val tester = BuildConfig.DEBUG

    private lateinit var prefs: SharedPreferences
    private lateinit var client: BillingClient
    private val details = mutableMapOf<String, ProductDetails>()

    /** Gültige Käufe. Ohne Netz gilt der letzte bekannte Stand. */
    var owned by mutableStateOf(emptySet<String>())
        private set

    /** Ein Tester sieht sich die App ohne Pro an. */
    var plain by mutableStateOf(false)
        private set

    /** Preise aus dem Play Store je Produkt, null, solange sie laden, leer ohne Angebot. */
    var prices by mutableStateOf<Map<String, String>?>(null)
        private set

    /** Der Kauf wartet noch auf Zahlung oder Freigabe. */
    var pending by mutableStateOf(false)
        private set

    val on get() = owned.isNotEmpty() || (tester && !plain)

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("pro", Context.MODE_PRIVATE)
        owned = prefs.getStringSet("owned", null).orEmpty().toSet()
        plain = prefs.getBoolean("plain", false)
        client = BillingClient.newBuilder(context.applicationContext)
            .setListener { result, purchases ->
                if (result.responseCode == BillingResponseCode.OK) purchases?.forEach(::take)
                refresh()
            }
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build()
        refresh()
    }

    /**
     * Ob das Tutorial zu PRO jetzt von selbst kommt: einmal nach dem Freischalten, bei einer neuen Installation mit PRO nach dem ersten Tutorial.
     * Gemerkt wird unter guide: open = war ohne PRO, done = erledigt. Wer PRO schon vor dem Update hatte, sieht es nur über die Einstellungen.
     */
    fun guideDue(firstStart: Boolean): Boolean {
        val known = prefs.getString("guide", null)
        if (known == "done" || (!on && known != null)) return false
        prefs.edit().putString("guide", if (on) "done" else "open").apply()
        return on && (known != null || firstStart)
    }

    fun showPlain(on: Boolean) {
        plain = on
        prefs.edit().putBoolean("plain", on).apply()
        Runs.proChanged()
    }

    private fun connected(action: () -> Unit) {
        if (client.isReady) return action()
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingResponseCode.OK) action() else {
                    Log.i("Nullhundert", "Play Store nicht erreichbar: ${result.debugMessage}")
                    if (prices == null) prices = emptyMap()
                }
            }

            override fun onBillingServiceDisconnected() = Unit
        })
    }

    /** Fragt Google Play nach den gültigen Käufen. done bekommt, ob einer da ist. */
    fun refresh(done: (Boolean) -> Unit = {}) = connected {
        val found = mutableSetOf<String>()
        var waits = false
        var open = 2
        var failed = false
        for (type in listOf(ProductType.INAPP, ProductType.SUBS)) {
            client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(type).build()) { result, purchases ->
                // Die Antworten kommen auf einem anderen Thread
                Runs.onMain {
                    if (result.responseCode == BillingResponseCode.OK) purchases.forEach {
                        take(it)
                        if (it.purchaseState == Purchase.PurchaseState.PURCHASED) found += it.products
                        if (it.purchaseState == Purchase.PurchaseState.PENDING) waits = true
                    } else failed = true
                    if (--open == 0) {
                        pending = waits
                        if (!failed) keep(found.filter { it == ONCE || it == MONTHLY }.toSet())
                        done(owned.isNotEmpty())
                    }
                }
            }
        }
    }

    private fun keep(next: Set<String>) {
        if (next == owned) return
        owned = next
        prefs.edit().putStringSet("owned", next).apply()
        Runs.proChanged()
    }

    /** Ohne Bestätigung erstattet Google den Kauf nach drei Tagen. */
    private fun take(purchase: Purchase) {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED || purchase.isAcknowledged) return
        client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()) {
            if (it.responseCode != BillingResponseCode.OK) Log.w("Nullhundert", "Kauf nicht bestätigt: ${it.debugMessage}")
        }
    }

    /** Angebot des Abos: das Basisabo ohne Sonderpreis */
    private fun ProductDetails.basePlan() = subscriptionOfferDetails?.let { all -> all.find { it.offerId == null } ?: all.firstOrNull() }

    fun loadPrices() = connected {
        val found = mutableMapOf<String, String>()
        var open = 2
        for ((id, type) in listOf(ONCE to ProductType.INAPP, MONTHLY to ProductType.SUBS)) {
            val product = QueryProductDetailsParams.Product.newBuilder().setProductId(id).setProductType(type).build()
            client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()) { _, answer ->
                Runs.onMain {
                    for (item in answer.productDetailsList) {
                        val price = if (type == ProductType.INAPP) item.oneTimePurchaseOfferDetails?.formattedPrice
                        else item.basePlan()?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice
                        if (price != null) {
                            details[id] = item
                            found[id] = price
                        }
                    }
                    if (--open == 0) prices = found
                }
            }
        }
    }

    /** Der Play Store antwortet nicht. Kommen die Preise doch noch, stehen sie dann da. */
    fun stopWaiting() {
        if (prices == null) prices = emptyMap()
    }

    /** Öffnet das Kaufblatt von Google. Das Ergebnis kommt über den Listener. */
    fun buy(activity: Activity, id: String) {
        val item = details[id] ?: return
        val product = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(item)
        val token = if (id == MONTHLY) item.basePlan()?.offerToken else item.oneTimePurchaseOfferDetails?.offerToken
        if (token != null) product.setOfferToken(token)
        client.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(product.build())).build())
    }
}
