package net.mullvad.mullvadvpn.di

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import net.mullvad.mullvadvpn.lib.payment.PaymentProvider

@ContributesTo(AppScope::class)
@BindingContainer
object OssPaymentBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun providePaymentProvider(): PaymentProvider = PaymentProvider(null)
}
