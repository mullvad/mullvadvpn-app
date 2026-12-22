package net.mullvad.mullvadvpn.di

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import net.mullvad.mullvadvpn.lib.payment.PaymentRepository

@ContributesTo(AppScope::class)
@BindingContainer
object OssPaymentBindings {
    @Suppress("FunctionOnlyReturningConstant")
    @Provides
    fun providePaymentRepository(): PaymentRepository? = null
}
