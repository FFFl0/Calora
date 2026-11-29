package com.calora.app.billing

import android.content.Intent
import com.calora.app.BuildConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import ru.rustore.sdk.core.tasks.Task
import ru.rustore.sdk.pay.RuStorePayClient
import ru.rustore.sdk.pay.model.AcknowledgementState
import ru.rustore.sdk.pay.model.PreferredPurchaseType
import ru.rustore.sdk.pay.model.ProductId
import ru.rustore.sdk.pay.model.ProductPurchaseParams
import ru.rustore.sdk.pay.model.ProductType
import ru.rustore.sdk.pay.model.PurchaseAvailabilityResult
import ru.rustore.sdk.pay.model.RuStorePaymentException
import ru.rustore.sdk.pay.model.SdkTheme
import ru.rustore.sdk.pay.model.SubscriptionPurchase
import ru.rustore.sdk.pay.model.SubscriptionPurchaseStatus
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * RuStore Pay SDK: the Premium subscription for users who can't pay through Google Play
 * (Russian cards, SBP, SberPay). Same product IDs as Google Play.
 * Inactive until RUSTORE_CONSOLE_APP_ID is set at build time.
 */
object RuStorePay {
    val configured: Boolean get() = BuildConfig.RUSTORE_CONSOLE_APP_ID.isNotBlank()

    private val client get() = RuStorePayClient.instance

    class Plan(val productId: String, val price: String)

    /** Returns the store's plans, or a reason they aren't available. */
    suspend fun plans(ids: List<String>): Result<List<Plan>> = runCatching {
        check(configured) { "RuStore не настроен в этой сборке" }
        when (val a = client.getPurchaseInteractor().getPurchaseAvailability().await()) {
            is PurchaseAvailabilityResult.Unavailable -> throw IllegalStateException(a.cause.message ?: "Оплата через RuStore недоступна")
            else -> Unit
        }
        client.getProductInteractor().getProducts(ids.map { ProductId(it) }).await()
            .filter { it.type == ProductType.SUBSCRIPTION }
            .map { Plan(it.productId.value, it.amountLabel.value) }
    }

    /** True if the user has an active RuStore subscription to one of [ids]; null if unknown. */
    suspend fun hasActive(ids: List<String>): Boolean? {
        if (!configured) return null
        return runCatching {
            val subs = client.getPurchaseInteractor().getPurchases(ProductType.SUBSCRIPTION, null, null).await()
                .filterIsInstance<SubscriptionPurchase>()
                .filter { it.productId.value in ids && it.status == SubscriptionPurchaseStatus.ACTIVE }
            subs.filter { it.acknowledgementState == AcknowledgementState.PENDING }.forEach {
                runCatching { client.getPurchaseInteractor().updateAcknowledgementState(it.purchaseId, AcknowledgementState.ACKNOWLEDGED, null).await() }
            }
            subs.isNotEmpty()
        }.getOrNull()
    }

    sealed interface Outcome { data object Paid : Outcome; data object Cancelled : Outcome; data class Failed(val message: String) : Outcome }

    suspend fun purchase(productId: String): Outcome = try {
        client.getPurchaseInteractor()
            .purchase(ProductPurchaseParams(ProductId(productId)), PreferredPurchaseType.ONE_STEP, SdkTheme.LIGHT, null)
            .await()
        Outcome.Paid
    } catch (e: RuStorePaymentException.ProductPurchaseCancelled) {
        Outcome.Cancelled
    } catch (e: Throwable) {
        Outcome.Failed(e.message ?: "Оплата через RuStore не прошла")
    }

    /** Returns the payment sheet after the user comes back from a bank app. */
    fun proceedIntent(intent: Intent?) {
        if (configured) runCatching { client.getIntentInteractor().proceedIntent(intent, SdkTheme.LIGHT) }
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { if (cont.isActive) cont.resume(it) }
        addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
    }
}
