package net.mullvad.mullvadvpn.di

import net.mullvad.mullvadvpn.lib.payment.PaymentProvider
import org.koin.androidx.scope.dsl.activityRetainedScope
import org.koin.dsl.module

val paymentModule = module { activityRetainedScope { scoped { PaymentProvider(null) } } }
