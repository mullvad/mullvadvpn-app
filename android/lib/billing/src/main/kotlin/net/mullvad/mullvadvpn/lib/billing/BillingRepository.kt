package net.mullvad.mullvadvpn.lib.billing

import android.app.Activity
import co.touchlab.kermit.Logger
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.ProductDetailsResult
import com.android.billingclient.api.PurchasesResult
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryProductDetailsParams.Product
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import net.mullvad.mullvadvpn.lib.billing.model.BillingException
import net.mullvad.mullvadvpn.lib.billing.model.PurchaseEvent
import net.mullvad.mullvadvpn.lib.billing.model.PurchaseEventListener
import net.mullvad.mullvadvpn.lib.model.PlayExternalObfuscatedAccountId

class BillingRepository(
    clientConnectionFactory: BillingClientConnectionFactory,
) {
    private val purchaseUpdateListener: PurchaseEventListener = PurchaseEventListener { event ->
        when (event) {
            is PurchaseEvent.Completed -> {
                _purchaseEvents.tryEmit(event)
            }

            is PurchaseEvent.UserCanceled -> {
                _purchaseEvents.tryEmit(event)
            }

            is PurchaseEvent.Error -> {
                _purchaseEvents.tryEmit(event)
            }
        }
    }

    private val billingClientConnection = clientConnectionFactory.create(purchaseUpdateListener)

    private val _purchaseEvents = MutableSharedFlow<PurchaseEvent>(extraBufferCapacity = 1)
    val purchaseEvents = _purchaseEvents.asSharedFlow()

    suspend fun queryProducts(productIds: List<String>): ProductDetailsResult {
        return queryProductDetails(productIds)
    }

    suspend fun startPurchaseFlow(
        productDetails: ProductDetails,
        obfuscatedId: PlayExternalObfuscatedAccountId,
        activityProvider: () -> Activity,
    ): BillingResult {
        return try {
            if (obfuscatedId.value.isEmpty()) {
                Logger.e("Obfuscated id is empty")
                return BillingResult.newBuilder().setResponseCode(BillingResponseCode.ERROR).build()
            }

            val productDetailsParamsList =
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(productDetails)
                        .build(),
                )

            val billingFlowParams =
                BillingFlowParams.newBuilder()
                    .setProductDetailsParamsList(productDetailsParamsList)
                    .setObfuscatedAccountId(obfuscatedId.value)
                    .build()

            val activity = activityProvider()
            // Launch the billing flow
            billingClientConnection.getClient().launchBillingFlow(activity, billingFlowParams)
        } catch (t: BillingException) {
            t.toBillingResult()
        }
    }

    suspend fun queryPurchases(): PurchasesResult {
        return try {
            val queryPurchaseHistoryParams: QueryPurchasesParams =
                QueryPurchasesParams.newBuilder()
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build()

            billingClientConnection.getClient().queryPurchasesAsync(queryPurchaseHistoryParams)
        } catch (t: BillingException) {
            t.toPurchasesResult()
        }
    }

    fun closeConnection() {
        billingClientConnection.closeConnection()
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun queryProductDetails(productIds: List<String>): ProductDetailsResult {
        return try {
            val productList = productIds.map { productId ->
                Product.newBuilder()
                    .setProductId(productId)
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build()
            }
            val params = QueryProductDetailsParams.newBuilder()
            params.setProductList(productList)

            billingClientConnection.getClient().queryProductDetails(params.build())
        } catch (billingException: BillingException) {
            ProductDetailsResult(billingException.toBillingResult(), null)
        } catch (_: Throwable) {
            ProductDetailsResult(
                BillingResult.newBuilder().setResponseCode(BillingResponseCode.ERROR).build(),
                null,
            )
        }
    }
}
