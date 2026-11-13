package net.mullvad.mullvadvpn.di

import net.mullvad.mullvadvpn.lib.billing.BillingPaymentRepository
import net.mullvad.mullvadvpn.lib.billing.BillingRepository
import net.mullvad.mullvadvpn.lib.billing.PlayPurchaseRepository
import net.mullvad.mullvadvpn.lib.payment.PaymentProvider
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.scope.dsl.activityRetainedScope
import org.koin.dsl.module
import org.koin.dsl.onClose

val paymentModule = module {
    activityRetainedScope {
        scoped { BillingRepository(androidContext()) } onClose
            {
                it?.closeConnection()
            }
        scoped {
            PaymentProvider(
                BillingPaymentRepository(
                    billingRepository = get(),
                    playPurchaseRepository = get(),
                    userPreferenceRepository = get(),
                ),
            )
        }
        scoped { PlayPurchaseRepository(get()) }
    }
}
