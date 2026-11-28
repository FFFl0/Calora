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

data class PremiumPlan(val productId: String, val title: String, val price: String, val period: String, val details: ProductDetails, val offerToken: String)

sealed interface BillingUiState {
    data object Loading : BillingUiState
    data class Ready(val plans: List<PremiumPlan>) : BillingUiState
    data class Unavailable(val reason: String) : BillingUiState
}

/**
 * Google Play Billing for the Calora Premium subscription.
 * Entitlement is cached per user in DataStore so Premium works offline,
 * and re-verified against Play on every app start.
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
        if (!connect()) {
            _state.value = BillingUiState.Unavailable("Google Play недоступен на этом устройстве")
            return
        }
        val params = QueryProductDetailsParams.newBuilder().setProductList(
            PRODUCTS.map { QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.SUBS).build() }
        ).build()
        val res = client.queryProductDetails(params)
        val plans = res.productDetailsList.orEmpty().mapNotNull { pd ->
            val offer = pd.subscriptionOfferDetails?.firstOrNull() ?: return@mapNotNull null
            val phase = offer.pricingPhases.pricingPhaseList.lastOrNull() ?: return@mapNotNull null
            PremiumPlan(
                pd.productId, if (pd.productId == YEARLY) "Год" else "Месяц", phase.formattedPrice,
                if (pd.productId == YEARLY) "в год" else "в месяц", pd, offer.offerToken,
            )
        }.sortedBy { if (it.productId == YEARLY) 0 else 1 }
        _state.value = if (plans.isEmpty()) BillingUiState.Unavailable("Подписка пока недоступна в вашем регионе или сборке") else BillingUiState.Ready(plans)

        val owned = client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build())
        if (owned.billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
            val active = owned.purchasesList.firstOrNull { it.purchaseState == Purchase.PurchaseState.PURCHASED && it.products.any { p -> p in PRODUCTS } }
            userId?.let { uid ->
                if (active != null) { acknowledge(active); settings.setPremium(uid, true, 0) }
                else if (settings.get(uid).premiumUntil == 0L) settings.setPremium(uid, false, 0)
            }
        }
    }

    fun purchase(activity: Activity, plan: PremiumPlan) {
        val flow = BillingFlowParams.newBuilder().setProductDetailsParamsList(
            listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(plan.details).setOfferToken(plan.offerToken).build())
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
