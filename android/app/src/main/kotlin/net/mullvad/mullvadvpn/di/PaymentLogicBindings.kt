package net.mullvad.mullvadvpn.di

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import net.mullvad.mullvadvpn.lib.payment.PaymentProvider
import net.mullvad.mullvadvpn.lib.repository.EmptyPaymentUseCase
import net.mullvad.mullvadvpn.lib.repository.PaymentLogic
import net.mullvad.mullvadvpn.lib.repository.PlayPaymentLogic

@ContributesTo(AppScope::class)
@BindingContainer
object PaymentLogicBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun providePaymentLogic(paymentProvider: PaymentProvider): PaymentLogic =
        paymentProvider.paymentRepository?.let { PlayPaymentLogic(it) } ?: EmptyPaymentUseCase()
}
