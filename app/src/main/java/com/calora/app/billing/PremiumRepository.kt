package com.calora.app.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.calora.app.data.prefs.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

enum class PayStore(val title: String) { GOOGLE_PLAY("Google Play"), RUSTORE("RuStore") }

data class PremiumPlan(
    val productId: String, val title: String, val price: String, val period: String,
    val store: PayStore,
    /** Google Play only. */
    val details: ProductDetails? = null, val offerToken: String? = null,
)

sealed interface BillingUiState {
    data object Loading : BillingUiState
    data class Ready(val plans: List<PremiumPlan>) : BillingUiState
    data class Unavailable(val reason: String) : BillingUiState
}

/**
 * The Calora Premium subscription through Google Play Billing and, for users who
 * can't pay there (Russian cards, SBP), RuStore Pay.
 * Entitlement is cached per user in DataStore so Premium works offline,
 * and re-verified against both stores on every app start.
 */
class PremiumRepository(
    context: Context,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
) {
    private var userId: String? = null
    private val _state = MutableStateFlow<BillingUiState>(BillingUiState.Loading)
    val state = _state.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    private val client: BillingClient = BillingClient.newBuilder(context)
        .setListener { result, purchases -> onPurchases(result, purchases) }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    fun bind(userId: String) {
        this.userId = userId
        scope.launch { refresh() }
    }

    fun consumeMessage() { _message.value = null }

    private suspend fun connect(): Boolean {
        if (client.isReady) return true
        return suspendCancellableCoroutine { cont ->
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(r: BillingResult) {
                    if (cont.isActive) cont.resume(r.responseCode == BillingClient.BillingResponseCode.OK)
                }
                override fun onBillingServiceDisconnected() {
                    if (cont.isActive) cont.resume(false)
                }
            })
        }
    }

    suspend fun refresh() {
        val plans = mutableListOf<PremiumPlan>()
        val reasons = mutableListOf<String>()
        var googleActive: Boolean? = null

        if (connect()) {
            val params = QueryProductDetailsParams.newBuilder().setProductList(
                PRODUCTS.map { QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.SUBS).build() }
            ).build()
            val res = client.queryProductDetails(params)
            res.productDetailsList.orEmpty().mapNotNullTo(plans) { pd ->
                val offer = pd.subscriptionOfferDetails?.firstOrNull() ?: return@mapNotNullTo null
                val phase = offer.pricingPhases.pricingPhaseList.lastOrNull() ?: return@mapNotNullTo null
                plan(pd.productId, phase.formattedPrice, PayStore.GOOGLE_PLAY, pd, offer.offerToken)
            }
            val owned = client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build())
            if (owned.billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val active = owned.purchasesList.firstOrNull { it.purchaseState == Purchase.PurchaseState.PURCHASED && it.products.any { p -> p in PRODUCTS } }
                active?.let { acknowledge(it) }
                googleActive = active != null
            }
        } else reasons += "Google Play недоступен на этом устройстве"

        if (RuStorePay.configured) {
            RuStorePay.plans(PRODUCTS)
                .onSuccess { list -> list.mapTo(plans) { plan(it.productId, it.price, PayStore.RUSTORE) } }
                .onFailure { reasons += "RuStore: " + (it.message ?: "оплата недоступна") }
        }
        val ruActive = RuStorePay.hasActive(PRODUCTS)

        plans.sortWith(compareBy({ it.store.ordinal }, { if (it.productId == YEARLY) 0 else 1 }))
        _state.value = if (plans.isEmpty()) BillingUiState.Unavailable(reasons.firstOrNull() ?: "Подписка пока недоступна в вашем регионе или сборке")
        else BillingUiState.Ready(plans)

        userId?.let { uid ->
            if (googleActive == true || ruActive == true) settings.setPremium(uid, true, 0)
            // Only revoke when a store actually answered and the user has no test access.
            else if ((googleActive == false || ruActive == false) && settings.get(uid).premiumUntil == 0L) settings.setPremium(uid, false, 0)
        }
    }

    private fun plan(id: String, price: String, store: PayStore, pd: ProductDetails? = null, token: String? = null) = PremiumPlan(
        id, if (id == YEARLY) "Год" else "Месяц", price, if (id == YEARLY) "в год" else "в месяц", store, pd, token,
    )

    fun purchase(activity: Activity, plan: PremiumPlan) {
        if (plan.store == PayStore.RUSTORE) {
            scope.launch {
                when (val r = RuStorePay.purchase(plan.productId)) {
                    RuStorePay.Outcome.Paid -> { userId?.let { settings.setPremium(it, true, 0) }; _message.value = "Premium активирован. Спасибо!"; refresh() }
                    RuStorePay.Outcome.Cancelled -> Unit
                    is RuStorePay.Outcome.Failed -> _message.value = r.message
                }
            }
            return
        }
        val details = plan.details ?: return
        val token = plan.offerToken ?: return
        val flow = BillingFlowParams.newBuilder().setProductDetailsParamsList(
            listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).setOfferToken(token).build())
        ).build()
        val r = client.launchBillingFlow(activity, flow)
        if (r.responseCode != BillingClient.BillingResponseCode.OK) _message.value = "Не удалось открыть оплату (${r.responseCode})"
    }

    private fun onPurchases(result: BillingResult, purchases: List<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> scope.launch {
                purchases.orEmpty().filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }.forEach { p ->
                    acknowledge(p)
                    userId?.let { settings.setPremium(it, true, 0) }
                    _message.value = "Premium активирован. Спасибо!"
                }
                if (purchases.orEmpty().any { it.purchaseState == Purchase.PurchaseState.PENDING })
                    _message.value = "Платёж обрабатывается — Premium включится после подтверждения"
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> Unit
            else -> _message.value = "Оплата не прошла (${result.responseCode})"
        }
    }

    private suspend fun acknowledge(p: Purchase) {
        if (!p.isAcknowledged) client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build())
    }

    /**
     * Debug builds only: lets QA exercise Premium features without a Play account.
     * Stored with an expiry so it can never silently persist.
     */
    suspend fun setDeveloperAccess(on: Boolean) {
        val uid = userId ?: return
        settings.setPremium(uid, on, if (on) System.currentTimeMillis() + 7L * 24 * 3600 * 1000 else 0)
    }

    companion object {
        const val MONTHLY = "calora_premium_monthly"
        const val YEARLY = "calora_premium_yearly"
        val PRODUCTS = listOf(MONTHLY, YEARLY)
    }
}
