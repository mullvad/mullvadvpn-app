package net.mullvad.mullvadvpn.lib.billing

import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.PurchasesUpdatedListener
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import net.mullvad.mullvadvpn.lib.billing.model.BillingException
import net.mullvad.mullvadvpn.lib.billing.model.PurchaseEvent
import net.mullvad.mullvadvpn.lib.billing.model.PurchaseEventListener

class BillingClientConnection(
    context: Context,
    purchaseEventListener: PurchaseEventListener,
    // We use a single thread so that we are not doing multiple parallel connections
    private val connectionStateDispatcher: CoroutineDispatcher =
        Dispatchers.Default.limitedParallelism(1),
) {
    private val client: BillingClient =
        BillingClient.newBuilder(context)
            .setListener(purchaseEventListener.toPurchaseUpdateListener())
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder().enableOneTimeProducts().build(),
            )
            .build()

    private val connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)

    @Suppress("ThrowsCount")
    suspend fun getClient(): BillingClient {
        return withTimeoutOrNull(CONNECTION_TIMEOUT) {
            withContext(connectionStateDispatcher) {
                when (client.connectionState) {
                    BillingClient.ConnectionState.DISCONNECTED -> {
                        connectionState.value = ConnectionState.Connecting
                        startConnection()
                    }

                    BillingClient.ConnectionState.CLOSED -> {
                        connectionState.value = ConnectionState.Closed
                    }

                    BillingClient.ConnectionState.CONNECTING -> {
                        // Nothing to do just wait for the other connection to finish
                    }

                    BillingClient.ConnectionState.CONNECTED -> {
                        // We are already connected
                        // Update the connectionState flow if it has a stale state
                        connectionState.value = ConnectionState.Connected
                    }
                }
            }

            // Wait for the state to not be connecting
            when (val state = connectionState.first { it !is ConnectionState.Connecting }) {
                ConnectionState.Connected -> client
                ConnectionState.Disconnected ->
                    throw BillingException(
                        responseCode = BillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
                        message = "Billing client is disconnected",
                    )

                is ConnectionState.Error -> throw state.exception
                ConnectionState.Closed ->
                    throw BillingException(
                        responseCode = BillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
                        message = "Billing client is closed",
                    )

                ConnectionState.Connecting -> error("Unexpected state: $state")
            }
        }
            ?: throw BillingException(
                responseCode = BillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
                message = "Timeout waiting for billing client to connect",
            )
    }

    fun closeConnection() {
        connectionState.update {
            ConnectionState.Closed
        }
        client.endConnection()
    }

    private fun startConnection() {
        client.startConnection(
            object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        connectionState.value = ConnectionState.Connected
                    } else {
                        connectionState.value =
                            ConnectionState.Error(
                                BillingException(
                                    responseCode = billingResult.responseCode,
                                    message = billingResult.debugMessage,
                                ),
                            )
                    }
                }

                override fun onBillingServiceDisconnected() {
                    connectionState.value = ConnectionState.Disconnected
                }
            },
        )
    }

    private fun PurchaseEventListener.toPurchaseUpdateListener(): PurchasesUpdatedListener =
        PurchasesUpdatedListener { result, purchases ->
            when (result.responseCode) {
                BillingClient.BillingResponseCode.OK -> {
                    this.purchaseUpdated(PurchaseEvent.Completed(purchases?.toList().orEmpty()))
                }

                BillingClient.BillingResponseCode.USER_CANCELED -> {
                    this.purchaseUpdated(PurchaseEvent.UserCanceled)
                }

                else -> {
                    this.purchaseUpdated(
                        PurchaseEvent.Error(
                            BillingException(
                                responseCode = result.responseCode,
                                message = result.debugMessage,
                            ),
                        ),
                    )
                }
            }
        }

    companion object {
        private val CONNECTION_TIMEOUT = 10.seconds
    }
}

fun interface BillingClientConnectionFactory {
    fun create(listener: PurchaseEventListener): BillingClientConnection
}

private sealed interface ConnectionState {
    data object Disconnected : ConnectionState

    data object Connecting : ConnectionState

    data object Connected : ConnectionState

    data object Closed : ConnectionState

    data class Error(val exception: BillingException) : ConnectionState
}
