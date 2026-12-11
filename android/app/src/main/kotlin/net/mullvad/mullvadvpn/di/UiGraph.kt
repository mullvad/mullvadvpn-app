package net.mullvad.mullvadvpn.di

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.AssetManager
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
import net.mullvad.mullvadvpn.BuildConfig
import net.mullvad.mullvadvpn.feature.home.impl.connect.notificationbanner.InAppNotificationController
import net.mullvad.mullvadvpn.feature.splittunneling.impl.applist.ApplicationsProvider
import net.mullvad.mullvadvpn.lib.common.constant.BillingTypes
import net.mullvad.mullvadvpn.lib.di.IS_PLAY_BUILD
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.endpoint.ApiEndpointFromIntentHolder
import net.mullvad.mullvadvpn.lib.grpc.ManagementService
import net.mullvad.mullvadvpn.lib.model.BuildVersion
import net.mullvad.mullvadvpn.lib.model.PackageName
import net.mullvad.mullvadvpn.lib.repository.AccountRepository
import net.mullvad.mullvadvpn.lib.repository.AppVersionInfoRepository
import net.mullvad.mullvadvpn.lib.repository.ChangelogDataProvider
import net.mullvad.mullvadvpn.lib.repository.ChangelogRepository
import net.mullvad.mullvadvpn.lib.repository.ConnectionProxy
import net.mullvad.mullvadvpn.lib.repository.DeviceRepository
import net.mullvad.mullvadvpn.lib.repository.LanguageRepository
import net.mullvad.mullvadvpn.lib.repository.MultihopMigrationRepository
import net.mullvad.mullvadvpn.lib.repository.NewDeviceRepository
import net.mullvad.mullvadvpn.lib.repository.RelayListRepository
import net.mullvad.mullvadvpn.lib.repository.RelayLocationTranslationRepository
import net.mullvad.mullvadvpn.lib.repository.SettingsRepository
import net.mullvad.mullvadvpn.lib.repository.SplashCompleteRepository
import net.mullvad.mullvadvpn.lib.usecase.ConnectionPathUseCase
import net.mullvad.mullvadvpn.lib.usecase.LastKnownLocationUseCase
import net.mullvad.mullvadvpn.lib.usecase.MultihopGuideMigrationHintUseCase
import net.mullvad.mullvadvpn.lib.usecase.OutOfTimeUseCase
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.AccountExpiryInAppNotificationUseCase
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.Android16UpdateWarningUseCase
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.InAppNotificationUseCase
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.MultihopMigrationNotificationUseCase
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.NewChangelogNotificationUseCase
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.NewDeviceNotificationUseCase
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.TunnelStateNotificationUseCase
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.VersionNotificationUseCase
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository

@GraphExtension(UiScope::class)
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
    fun provideInAppNotificationController(
        inAppNotificationUseCases: Set<InAppNotificationUseCase>,
        scope: CoroutineScope = MainScope(),
    ): InAppNotificationController = InAppNotificationController(
        inAppNotificationUseCases = inAppNotificationUseCases.toList(),
        scope = scope,
    )

    @Provides
    @Named(IS_PLAY_BUILD)
    fun provideIsPlayBuild(): Boolean = BuildConfig.FLAVOR_billing == BillingTypes.PLAY

    @Provides
    @IntoSet
    @SingleIn(UiScope::class)
    fun provideAccountExpiryInAppNotificationUseCase(
        accountRepository: AccountRepository,
    ): InAppNotificationUseCase =
        AccountExpiryInAppNotificationUseCase(
            accountRepository = accountRepository,
        ) as InAppNotificationUseCase

    @Provides
    @IntoSet
    @SingleIn(UiScope::class)
    fun provideAndroid16UpdateWarningUseCase(
        userPreferencesRepository: UserPreferencesRepository,
        managementService: ManagementService,
    ): InAppNotificationUseCase =
        Android16UpdateWarningUseCase(
            userPreferencesRepository = userPreferencesRepository,
            managementService = managementService,
        ) as InAppNotificationUseCase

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
        ) as InAppNotificationUseCase

    @Provides
    @IntoSet
    @SingleIn(UiScope::class)
    fun provideNewChangelogNotificationUseCase(
        changelogRepository: ChangelogRepository,
    ): InAppNotificationUseCase =
        NewChangelogNotificationUseCase(
            changelogRepository = changelogRepository,
        ) as InAppNotificationUseCase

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
        ) as InAppNotificationUseCase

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
        ) as InAppNotificationUseCase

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
        ) as InAppNotificationUseCase

    @Provides
    @SingleIn(UiScope::class)
    fun provideConnectionPathUseCase(
        lastKnownDisconnectedLocation: LastKnownLocationUseCase,
        connectionProxy: ConnectionProxy,
        relayListRepository: RelayListRepository,
    ): ConnectionPathUseCase = ConnectionPathUseCase(
        lastKnownDisconnectedLocation = lastKnownDisconnectedLocation,
        connectionProxy = connectionProxy,
        relayListRepository = relayListRepository,
    )

    @Provides
    @SingleIn(UiScope::class)
    fun provideLastKnownLocationUseCase(
        connectionProxy: ConnectionProxy,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): LastKnownLocationUseCase = LastKnownLocationUseCase(
        connectionProxy = connectionProxy,
        dispatcher = dispatcher,
    )

    @Provides
    @SingleIn(UiScope::class)
    fun provideMultihopGuideMigrationHintUseCase(
        userPreferencesRepository: UserPreferencesRepository,
        multihopMigrationRepository: MultihopMigrationRepository,
    ): MultihopGuideMigrationHintUseCase = MultihopGuideMigrationHintUseCase(
        userPreferencesRepository = userPreferencesRepository,
        migrationRepository = multihopMigrationRepository,
    )

    @Provides
    @SingleIn(UiScope::class)
    fun provideOutOfTimeUseCase(
        connectionProxy: ConnectionProxy,
        accountRepository: AccountRepository,
    ): OutOfTimeUseCase = OutOfTimeUseCase(
        connectionProxy = connectionProxy,
        accountRepository = accountRepository,
    )

    @Provides
    @SingleIn(UiScope::class)
    fun providesMultihopMigrationRepository(managementService: ManagementService): MultihopMigrationRepository =
        MultihopMigrationRepository(
            managementService = managementService,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun providesNewDeviceRepository(): NewDeviceRepository =
        NewDeviceRepository()

    @Provides
    @SingleIn(UiScope::class)
    fun providesChangelogRepository(
        dataProvider: ChangelogDataProvider,
        userPreferencesRepository: UserPreferencesRepository,
        buildVersion: BuildVersion,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): ChangelogRepository =
        ChangelogRepository(
            dataProvider = dataProvider,
            userPreferencesRepository = userPreferencesRepository,
            buildVersion = buildVersion,
            dispatcher = dispatcher,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun providesRelayListRepository(
        managementService: ManagementService,
        languageRepository: LanguageRepository,
        translationRepository: RelayLocationTranslationRepository,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): RelayListRepository =
        RelayListRepository(
            managementService = managementService,
            languageRepository = languageRepository,
            translationRepository = translationRepository,
            dispatcher = dispatcher,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun providesSettingsRepository(
        managementService: ManagementService,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): SettingsRepository = SettingsRepository(
        managementService = managementService,
        dispatcher = dispatcher,
    )

    @Provides
    @SingleIn(UiScope::class)
    fun providesAppVersionInfoRepository(
        buildVersion: BuildVersion,
        managementService: ManagementService,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): AppVersionInfoRepository =
        AppVersionInfoRepository(
            buildVersion = buildVersion,
            managementService = managementService,
            dispatcher = dispatcher,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun providesLanguageRepository(
        context: Context,
    ): LanguageRepository = LanguageRepository(context = context)

    @Provides
    @SingleIn(UiScope::class)
    fun providesChangelogDataProvider(
        assets: AssetManager,
    ): ChangelogDataProvider = ChangelogDataProvider(
        assets = assets,
    )

    @Provides
    @SingleIn(UiScope::class)
    fun providesSplashCompleteRepository(): SplashCompleteRepository = SplashCompleteRepository()
}
