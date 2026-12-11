package net.mullvad.mullvadvpn.di

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import net.mullvad.mullvadvpn.lib.billing.BillingPaymentRepository
import net.mullvad.mullvadvpn.lib.billing.BillingRepository
import net.mullvad.mullvadvpn.lib.billing.PlayPurchaseRepository
import net.mullvad.mullvadvpn.lib.grpc.ManagementService
import net.mullvad.mullvadvpn.lib.payment.PaymentProvider
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository

@ContributesTo(AppScope::class)
@BindingContainer
object BillingBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun provideBillingRepository(context: Context): BillingRepository = BillingRepository(context)

    @Provides
    @SingleIn(AppScope::class)
    fun providePlayPurchaseRepository(
        managementService: ManagementService,
    ): PlayPurchaseRepository = PlayPurchaseRepository(managementService)

    @Provides
    @SingleIn(AppScope::class)
    fun providePaymentProvider(
        billingRepository: BillingRepository,
        playPurchaseRepository: PlayPurchaseRepository,
        userPreferencesRepository: UserPreferencesRepository,
    ): PaymentProvider =
        PaymentProvider(
            BillingPaymentRepository(
                billingRepository = billingRepository,
                playPurchaseRepository = playPurchaseRepository,
                userPreferenceRepository = userPreferencesRepository,
            ),
        )
}
