package net.mullvad.mullvadvpn.di

import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.AssetManager
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.GraphExtension
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metrox.viewmodel.ViewModelGraph
import net.mullvad.mullvadvpn.feature.home.impl.connect.notificationbanner.InAppNotificationController
import net.mullvad.mullvadvpn.feature.location.impl.RelayListScrollConnection
import net.mullvad.mullvadvpn.lib.common.validator.IpValidator
import net.mullvad.mullvadvpn.lib.di.BootCompletedReceiverComponentName
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.endpoint.ApiEndpointFromIntentHolder
import net.mullvad.mullvadvpn.lib.grpc.ManagementService
import net.mullvad.mullvadvpn.lib.repository.SplashCompleteRepository
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.InAppNotificationUseCase
import net.mullvad.mullvadvpn.receiver.AutoStartVpnBootCompletedReceiver
import org.apache.commons.validator.routines.InetAddressValidator

@GraphExtension(UiScope::class)
@Suppress("TooManyFunctions")
interface UiGraph : ViewModelGraph {
    val apiEndpointFromIntentHolder: ApiEndpointFromIntentHolder
    val managementService: ManagementService
    val splashCompleteRepository: SplashCompleteRepository
    val inAppNotificationController: InAppNotificationController

    @ContributesTo(AppScope::class)
    @GraphExtension.Factory
    interface Factory {
        fun createUiGraph(): UiGraph
    }

    // General resources

    @Provides
    @SingleIn(UiScope::class)
    fun providesAssetManager(
        context: Context,
    ): AssetManager = context.assets

    @Provides
    @SingleIn(UiScope::class)
    fun providesContentResolver(
        context: Context,
    ): ContentResolver = context.contentResolver

    @Provides
    @SingleIn(UiScope::class)
    fun providesPackageManager(
        context: Context,
    ): PackageManager = context.packageManager

    @Provides
    @SingleIn(UiScope::class)
    @BootCompletedReceiverComponentName
    fun providesComponentName(
        context: Context,
    ): ComponentName = ComponentName(context, AutoStartVpnBootCompletedReceiver::class.java)

    @Provides
    @SingleIn(UiScope::class)
    fun provideInetAddressValidator(): InetAddressValidator = InetAddressValidator.getInstance()

    @Provides @SingleIn(UiScope::class) fun provideIpValidator(): IpValidator = IpValidator()

    @Provides
    @SingleIn(UiScope::class)
    fun provideInAppNotificationController(
        inAppNotificationUseCases: Set<InAppNotificationUseCase>,
        scope: ApplicationScope,
    ): InAppNotificationController =
        InAppNotificationController(
            inAppNotificationUseCases = inAppNotificationUseCases.toList(),
            scope = scope,
        )

    // Scroll connection

    @Provides
    @SingleIn(UiScope::class)
    fun provideRelayListScrollConnection(): RelayListScrollConnection = RelayListScrollConnection()
}
