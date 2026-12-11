package net.mullvad.mullvadvpn.di

import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.AssetManager
import android.content.res.Resources
import android.os.Build
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.GraphExtension
import dev.zacsweers.metro.IntoSet
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metrox.viewmodel.ViewModelGraph
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.flowOf
import net.mullvad.mullvadvpn.BuildConfig
import net.mullvad.mullvadvpn.feature.applisting.api.ResolveAppListingUseCase
import net.mullvad.mullvadvpn.feature.applisting.impl.AndroidInstallSourceProvider
import net.mullvad.mullvadvpn.feature.applisting.impl.InstallSourceProvider
import net.mullvad.mullvadvpn.feature.applisting.impl.ResolveAppListingUseCaseImpl
import net.mullvad.mullvadvpn.feature.home.impl.connect.notificationbanner.InAppNotificationController
import net.mullvad.mullvadvpn.feature.location.impl.RelayListScrollConnection
import net.mullvad.mullvadvpn.feature.splittunneling.impl.applist.ApplicationsProvider
import net.mullvad.mullvadvpn.lib.common.validator.IpValidator
import net.mullvad.mullvadvpn.lib.di.BOOT_COMPLETED_RECEIVER_COMPONENT_NAME
import net.mullvad.mullvadvpn.lib.di.IS_PLAY_BUILD
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.endpoint.ApiEndpointFromIntentHolder
import net.mullvad.mullvadvpn.lib.endpoint.ApiEndpointOverride
import net.mullvad.mullvadvpn.lib.grpc.ManagementService
import net.mullvad.mullvadvpn.lib.model.PackageName
import net.mullvad.mullvadvpn.lib.repository.AccountRepository
import net.mullvad.mullvadvpn.lib.repository.AppVersionInfoRepository
import net.mullvad.mullvadvpn.lib.repository.ChangelogRepository
import net.mullvad.mullvadvpn.lib.repository.ConnectionProxy
import net.mullvad.mullvadvpn.lib.repository.DeviceRepository
import net.mullvad.mullvadvpn.lib.repository.MultihopMigrationRepository
import net.mullvad.mullvadvpn.lib.repository.NewDeviceRepository
import net.mullvad.mullvadvpn.lib.repository.PaymentLogic
import net.mullvad.mullvadvpn.lib.repository.ProblemReportRepository
import net.mullvad.mullvadvpn.lib.repository.RelayListRepository
import net.mullvad.mullvadvpn.lib.repository.SettingsRepository
import net.mullvad.mullvadvpn.lib.repository.SplashCompleteRepository
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.AccountExpiryInAppNotificationUseCase
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.Android16UpdateWarningUseCase
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.InAppNotificationUseCase
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.MultihopMigrationNotificationUseCase
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.NewChangelogNotificationUseCase
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.NewDeviceNotificationUseCase
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.TunnelStateNotificationUseCase
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.VersionNotificationUseCase
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository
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
    fun provideApplicationsProvider(
        packageManager: PackageManager,
        packageName: PackageName,
    ): ApplicationsProvider = ApplicationsProvider(packageManager, packageName)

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
    @Named(BOOT_COMPLETED_RECEIVER_COMPONENT_NAME)
    fun providesComponentName(
        context: Context,
    ): ComponentName = ComponentName(context, AutoStartVpnBootCompletedReceiver::class.java)

    @Provides
    @SingleIn(UiScope::class)
    fun provideInetAddressValidator(): InetAddressValidator = InetAddressValidator.getInstance()

    @Provides @SingleIn(UiScope::class) fun provideIpValidator(): IpValidator = IpValidator()

    @Provides
    @SingleIn(UiScope::class)
    fun provideInstallSourceProvider(context: Context): InstallSourceProvider =
        AndroidInstallSourceProvider(context)

    @Provides
    @SingleIn(UiScope::class)
    fun provideInAppNotificationController(
        inAppNotificationUseCases: Set<InAppNotificationUseCase>,
        scope: CoroutineScope = MainScope(),
    ): InAppNotificationController =
        InAppNotificationController(
            inAppNotificationUseCases = inAppNotificationUseCases.toList(),
            scope = scope,
        )

    // Use cases

    @Provides
    @IntoSet
    @SingleIn(UiScope::class)
    fun provideAccountExpiryInAppNotificationUseCase(
        accountRepository: AccountRepository,
    ): InAppNotificationUseCase =
        AccountExpiryInAppNotificationUseCase(
            accountRepository = accountRepository,
        )
            as InAppNotificationUseCase

    @Provides
    @IntoSet
    @SingleIn(UiScope::class)
    fun provideAndroid16UpdateWarningUseCase(
        userPreferencesRepository: UserPreferencesRepository,
        managementService: ManagementService,
    ): InAppNotificationUseCase =
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.BAKLAVA) {
            Android16UpdateWarningUseCase(
                userPreferencesRepository = userPreferencesRepository,
                managementService = managementService,
            )
        } else {
            object : InAppNotificationUseCase {
                override fun invoke() = flowOf(null)
            }
        }

    @Provides
    @IntoSet
    @SingleIn(UiScope::class)
    fun provideMultihopMigrationNotificationUseCase(
        userPreferencesRepository: UserPreferencesRepository,
        multihopMigrationRepository: MultihopMigrationRepository,
        connectionProxy: ConnectionProxy,
    ): InAppNotificationUseCase =
        MultihopMigrationNotificationUseCase(
            userPreferencesRepository = userPreferencesRepository,
            multihopMigrationRepository = multihopMigrationRepository,
            connectionProxy = connectionProxy,
        )
            as InAppNotificationUseCase

    @Provides
    @IntoSet
    @SingleIn(UiScope::class)
    fun provideNewChangelogNotificationUseCase(
        changelogRepository: ChangelogRepository,
    ): InAppNotificationUseCase =
        NewChangelogNotificationUseCase(
            changelogRepository = changelogRepository,
        )
            as InAppNotificationUseCase

    @Provides
    @IntoSet
    @SingleIn(UiScope::class)
    fun provideNewDeviceNotificationUseCase(
        newDeviceRepository: NewDeviceRepository,
        deviceRepository: DeviceRepository,
    ): InAppNotificationUseCase =
        NewDeviceNotificationUseCase(
            newDeviceRepository = newDeviceRepository,
            deviceRepository = deviceRepository,
        )
            as InAppNotificationUseCase

    @Provides
    @IntoSet
    @SingleIn(UiScope::class)
    fun provideTunnelStateNotificationUseCase(
        connectionProxy: ConnectionProxy,
        relayListRepository: RelayListRepository,
        settingsRepository: SettingsRepository,
    ): InAppNotificationUseCase =
        TunnelStateNotificationUseCase(
            connectionProxy = connectionProxy,
            relayListRepository = relayListRepository,
            settingsRepository = settingsRepository,
        )
            as InAppNotificationUseCase

    @Provides
    @IntoSet
    @SingleIn(UiScope::class)
    fun provideVersionNotificationUseCase(
        appVersionInfoRepository: AppVersionInfoRepository,
        isVersionInfoNotificationEnabled: Boolean = BuildConfig.ENABLE_IN_APP_VERSION_NOTIFICATIONS,
    ): InAppNotificationUseCase =
        VersionNotificationUseCase(
            appVersionInfoRepository = appVersionInfoRepository,
            isVersionInfoNotificationEnabled = isVersionInfoNotificationEnabled,
        )
            as InAppNotificationUseCase

    @Provides
    @SingleIn(UiScope::class)
    fun provideResolveAppListingUseCase(
        resources: Resources,
        packageName: PackageName,
        @Named(IS_PLAY_BUILD) isPlayBuild: Boolean,
        installSourceProvider: InstallSourceProvider,
    ): ResolveAppListingUseCase =
        ResolveAppListingUseCaseImpl(
            resources = resources,
            packageName = packageName,
            isPlayBuild = isPlayBuild,
            installSourceProvider = installSourceProvider,
        )

    // Repositories
    @Provides
    @SingleIn(UiScope::class)
    fun provideProblemReportRepository(
        context: Context,
        apiEndpointOverride: ApiEndpointOverride?,
        apiEndpointFromIntentHolder: ApiEndpointFromIntentHolder,
        accountRepository: AccountRepository,
        kermitFileLogDirName: String = KERMIT_FILE_LOG_DIR_NAME,
        paymentLogic: PaymentLogic,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): ProblemReportRepository =
        ProblemReportRepository(
            context = context,
            apiEndpointOverride = apiEndpointOverride,
            apiEndpointFromIntentHolder = apiEndpointFromIntentHolder,
            accountRepository = accountRepository,
            kermitFileLogDirName = kermitFileLogDirName,
            paymentLogic = paymentLogic,
            dispatcher = dispatcher,
        )

    // Scroll connection

    @Provides
    @SingleIn(UiScope::class)
    fun provideRelayListScrollConnection(): RelayListScrollConnection = RelayListScrollConnection()
}
