package net.mullvad.mullvadvpn.di

import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.AssetManager
import android.content.res.Resources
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
import net.mullvad.mullvadvpn.feature.appicon.impl.obfuscation.AppObfuscationRepository
import net.mullvad.mullvadvpn.feature.applisting.api.ResolveAppListingUseCase
import net.mullvad.mullvadvpn.feature.applisting.impl.AndroidInstallSourceProvider
import net.mullvad.mullvadvpn.feature.applisting.impl.InstallSourceProvider
import net.mullvad.mullvadvpn.feature.applisting.impl.ResolveAppListingUseCaseImpl
import net.mullvad.mullvadvpn.feature.home.impl.connect.notificationbanner.InAppNotificationController
import net.mullvad.mullvadvpn.feature.location.impl.RelayListScrollConnection
import net.mullvad.mullvadvpn.feature.splittunneling.impl.applist.ApplicationsProvider
import net.mullvad.mullvadvpn.feature.splittunneling.impl.applist.SplitTunnelingUseCase
import net.mullvad.mullvadvpn.lib.common.constant.BillingTypes
import net.mullvad.mullvadvpn.lib.common.validator.IpValidator
import net.mullvad.mullvadvpn.lib.di.IS_PLAY_BUILD
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.endpoint.ApiEndpointFromIntentHolder
import net.mullvad.mullvadvpn.lib.endpoint.ApiEndpointOverride
import net.mullvad.mullvadvpn.lib.grpc.ManagementService
import net.mullvad.mullvadvpn.lib.model.BuildVersion
import net.mullvad.mullvadvpn.lib.model.PackageName
import net.mullvad.mullvadvpn.lib.repository.AccountRepository
import net.mullvad.mullvadvpn.lib.repository.ApiAccessRepository
import net.mullvad.mullvadvpn.lib.repository.AppVersionInfoRepository
import net.mullvad.mullvadvpn.lib.repository.AutoStartAndConnectOnBootRepository
import net.mullvad.mullvadvpn.lib.repository.ChangelogDataProvider
import net.mullvad.mullvadvpn.lib.repository.ChangelogRepository
import net.mullvad.mullvadvpn.lib.repository.ConnectionProxy
import net.mullvad.mullvadvpn.lib.repository.CustomListsRepository
import net.mullvad.mullvadvpn.lib.repository.CustomVpnRepository
import net.mullvad.mullvadvpn.lib.repository.DeviceRepository
import net.mullvad.mullvadvpn.lib.repository.EmptyPaymentUseCase
import net.mullvad.mullvadvpn.lib.repository.LanguageRepository
import net.mullvad.mullvadvpn.lib.repository.LocaleRepository
import net.mullvad.mullvadvpn.lib.repository.MultihopMigrationRepository
import net.mullvad.mullvadvpn.lib.repository.NewDeviceRepository
import net.mullvad.mullvadvpn.lib.repository.PaymentLogic
import net.mullvad.mullvadvpn.lib.repository.ProblemReportRepository
import net.mullvad.mullvadvpn.lib.repository.RelayListFilterRepository
import net.mullvad.mullvadvpn.lib.repository.RelayListRepository
import net.mullvad.mullvadvpn.lib.repository.RelayLocationTranslationRepository
import net.mullvad.mullvadvpn.lib.repository.RelayOverridesRepository
import net.mullvad.mullvadvpn.lib.repository.SettingsRepository
import net.mullvad.mullvadvpn.lib.repository.SplashCompleteRepository
import net.mullvad.mullvadvpn.lib.repository.SplitTunnelingRepository
import net.mullvad.mullvadvpn.lib.repository.VoucherRepository
import net.mullvad.mullvadvpn.lib.repository.WireguardConstraintsRepository
import net.mullvad.mullvadvpn.lib.usecase.ConnectionPathUseCase
import net.mullvad.mullvadvpn.lib.usecase.DeleteCustomDnsUseCase
import net.mullvad.mullvadvpn.lib.usecase.FilterChipUseCase
import net.mullvad.mullvadvpn.lib.usecase.FilteredRelayListUseCase
import net.mullvad.mullvadvpn.lib.usecase.HopSelectionUseCase
import net.mullvad.mullvadvpn.lib.usecase.InternetAvailableUseCase
import net.mullvad.mullvadvpn.lib.usecase.LastKnownLocationUseCase
import net.mullvad.mullvadvpn.lib.usecase.ModifyAndEnableMultihopUseCase
import net.mullvad.mullvadvpn.lib.usecase.ModifyMultihopUseCase
import net.mullvad.mullvadvpn.lib.usecase.MultihopGuideMigrationHintUseCase
import net.mullvad.mullvadvpn.lib.usecase.MultihopInEffectUseCase
import net.mullvad.mullvadvpn.lib.usecase.OutOfTimeUseCase
import net.mullvad.mullvadvpn.lib.usecase.ProviderToOwnershipsUseCase
import net.mullvad.mullvadvpn.lib.usecase.RecentsUseCase
import net.mullvad.mullvadvpn.lib.usecase.RelayItemCanBeSelectedUseCase
import net.mullvad.mullvadvpn.lib.usecase.SelectAndEnableMultihopUseCase
import net.mullvad.mullvadvpn.lib.usecase.SelectSinglehopUseCase
import net.mullvad.mullvadvpn.lib.usecase.SelectedLocationTitleUseCase
import net.mullvad.mullvadvpn.lib.usecase.SelectedLocationUseCase
import net.mullvad.mullvadvpn.lib.usecase.SupportEmailUseCase
import net.mullvad.mullvadvpn.lib.usecase.SystemVpnSettingsAvailableUseCase
import net.mullvad.mullvadvpn.lib.usecase.customlists.CustomListActionUseCase
import net.mullvad.mullvadvpn.lib.usecase.customlists.CustomListRelayItemsUseCase
import net.mullvad.mullvadvpn.lib.usecase.customlists.CustomListsRelayItemUseCase
import net.mullvad.mullvadvpn.lib.usecase.customlists.FilterCustomListsRelayItemUseCase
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

    @Provides
    @SingleIn(UiScope::class)
    fun provideIpValidator(): IpValidator = IpValidator()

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

    @Provides
    @Named(IS_PLAY_BUILD)
    fun provideIsPlayBuild(): Boolean = BuildConfig.FLAVOR_billing == BillingTypes.PLAY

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
        Android16UpdateWarningUseCase(
            userPreferencesRepository = userPreferencesRepository,
            managementService = managementService,
        )
            as InAppNotificationUseCase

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
    fun provideConnectionPathUseCase(
        lastKnownDisconnectedLocation: LastKnownLocationUseCase,
        connectionProxy: ConnectionProxy,
        relayListRepository: RelayListRepository,
    ): ConnectionPathUseCase =
        ConnectionPathUseCase(
            lastKnownDisconnectedLocation = lastKnownDisconnectedLocation,
            connectionProxy = connectionProxy,
            relayListRepository = relayListRepository,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideLastKnownLocationUseCase(
        connectionProxy: ConnectionProxy,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): LastKnownLocationUseCase =
        LastKnownLocationUseCase(
            connectionProxy = connectionProxy,
            dispatcher = dispatcher,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideMultihopGuideMigrationHintUseCase(
        userPreferencesRepository: UserPreferencesRepository,
        multihopMigrationRepository: MultihopMigrationRepository,
    ): MultihopGuideMigrationHintUseCase =
        MultihopGuideMigrationHintUseCase(
            userPreferencesRepository = userPreferencesRepository,
            migrationRepository = multihopMigrationRepository,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideOutOfTimeUseCase(
        connectionProxy: ConnectionProxy,
        accountRepository: AccountRepository,
    ): OutOfTimeUseCase =
        OutOfTimeUseCase(
            connectionProxy = connectionProxy,
            accountRepository = accountRepository,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideCustomListActionUseCase(
        customListsRepository: CustomListsRepository,
        relayListRepository: RelayListRepository,
    ): CustomListActionUseCase =
        CustomListActionUseCase(
            customListsRepository = customListsRepository,
            relayListRepository = relayListRepository,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideCustomListRelayItemsUseCase(
        customListsRepository: CustomListsRepository,
        relayListRepository: RelayListRepository,
    ): CustomListRelayItemsUseCase =
        CustomListRelayItemsUseCase(
            customListsRepository = customListsRepository,
            relayListRepository = relayListRepository,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideCustomListsRelayItemUseCase(
        customListsRepository: CustomListsRepository,
        relayListRepository: RelayListRepository,
        languageRepository: LanguageRepository,
        localeRepository: LocaleRepository,
    ): CustomListsRelayItemUseCase =
        CustomListsRelayItemUseCase(
            customListsRepository = customListsRepository,
            relayListRepository = relayListRepository,
            languageRepository = languageRepository,
            localeRepository = localeRepository,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideDeleteCustomDnsUseCase(
        settingsRepository: SettingsRepository,
    ): DeleteCustomDnsUseCase =
        DeleteCustomDnsUseCase(
            settingsRepository = settingsRepository,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideFilterChipUseCase(
        relayListRepository: RelayListRepository,
        relayListFilterRepository: RelayListFilterRepository,
        providerToOwnershipsUseCase: ProviderToOwnershipsUseCase,
        settingsRepository: SettingsRepository,
        multihopInEffectUseCase: MultihopInEffectUseCase,
    ): FilterChipUseCase =
        FilterChipUseCase(
            relayListRepository = relayListRepository,
            relayListFilterRepository = relayListFilterRepository,
            providerToOwnershipsUseCase = providerToOwnershipsUseCase,
            settingsRepository = settingsRepository,
            multihopInEffectUseCase = multihopInEffectUseCase,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideFilterCustomListsRelayItemUseCase(
        customListsRepository: CustomListsRepository,
        filteredRelayListUseCase: FilteredRelayListUseCase,
        languageRepository: LanguageRepository,
        localeRepository: LocaleRepository,
    ): FilterCustomListsRelayItemUseCase =
        FilterCustomListsRelayItemUseCase(
            customListsRepository = customListsRepository,
            filteredRelayListUseCase = filteredRelayListUseCase,
            languageRepository = languageRepository,
            localeRepository = localeRepository,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideFilteredRelayListUseCase(
        relayListRepository: RelayListRepository,
        settingsRepository: SettingsRepository,
        managementService: ManagementService,
    ): FilteredRelayListUseCase =
        FilteredRelayListUseCase(
            relayListRepository = relayListRepository,
            settingsRepository = settingsRepository,
            managementService = managementService,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideHopSelectionUseCase(
        customListRelayItemUseCase: CustomListsRelayItemUseCase,
        relayListRepository: RelayListRepository,
        settingsRepository: SettingsRepository,
        multihopInEffectUseCase: MultihopInEffectUseCase,
    ): HopSelectionUseCase =
        HopSelectionUseCase(
            customListRelayItemUseCase = customListRelayItemUseCase,
            relayListRepository = relayListRepository,
            settingsRepository = settingsRepository,
            multihopInEffectUseCase = multihopInEffectUseCase,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideModifyAndEnableMultihopUseCase(
        relayListRepository: RelayListRepository,
        settingsRepository: SettingsRepository,
        customListsRepository: CustomListsRepository,
        wireguardConstraintsRepository: WireguardConstraintsRepository,
    ): ModifyAndEnableMultihopUseCase =
        ModifyAndEnableMultihopUseCase(
            relayListRepository = relayListRepository,
            settingsRepository = settingsRepository,
            customListsRepository = customListsRepository,
            wireguardConstraintsRepository = wireguardConstraintsRepository,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideMultihopInEffectUseCase(
        connectionProxy: ConnectionProxy,
        wireguardConstraintsRepository: WireguardConstraintsRepository,
    ): MultihopInEffectUseCase =
        MultihopInEffectUseCase(
            connectionProxy = connectionProxy,
            wireguardConstraintsRepository = wireguardConstraintsRepository,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideProviderToOwnershipsUseCase(
        relayListRepository: RelayListRepository,
    ): ProviderToOwnershipsUseCase =
        ProviderToOwnershipsUseCase(
            relayListRepository = relayListRepository,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideRecentsUseCase(
        customListsRelayItemUseCase: FilterCustomListsRelayItemUseCase,
        filteredRelayListUseCase: FilteredRelayListUseCase,
        settingsRepository: SettingsRepository,
    ): RecentsUseCase =
        RecentsUseCase(
            customListsRelayItemUseCase = customListsRelayItemUseCase,
            filteredRelayListUseCase = filteredRelayListUseCase,
            settingsRepository = settingsRepository,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideModifyMultihopUseCase(
        relayListRepository: RelayListRepository,
        settingsRepository: SettingsRepository,
        customListsRepository: CustomListsRepository,
        wireguardConstraintsRepository: WireguardConstraintsRepository,
    ): ModifyMultihopUseCase =
        ModifyMultihopUseCase(
            relayListRepository = relayListRepository,
            settingsRepository = settingsRepository,
            customListsRepository = customListsRepository,
            wireguardConstraintsRepository = wireguardConstraintsRepository,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideRelayItemCanBeSelectedUseCase(
        filteredRelayListUseCase: FilteredRelayListUseCase,
        hopSelectionUseCase: HopSelectionUseCase,
        settingsRepository: SettingsRepository,
        relayListRepository: RelayListRepository,
    ): RelayItemCanBeSelectedUseCase =
        RelayItemCanBeSelectedUseCase(
            filteredRelayListUseCase = filteredRelayListUseCase,
            hopSelectionUseCase = hopSelectionUseCase,
            settingsRepository = settingsRepository,
            relayListRepository = relayListRepository,
        )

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

    @Provides
    @SingleIn(UiScope::class)
    fun provideSelectAndEnableMultihopUseCase(
        settingsRepository: SettingsRepository,
        relayListRepository: RelayListRepository,
    ): SelectAndEnableMultihopUseCase =
        SelectAndEnableMultihopUseCase(
            settingsRepository = settingsRepository,
            relayListRepository = relayListRepository,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideSelectSinglehopUseCase(
        relayListRepository: RelayListRepository,
    ): SelectSinglehopUseCase =
        SelectSinglehopUseCase(
            relayListRepository = relayListRepository,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideSelectedLocationTitleUseCase(
        customListsRepository: CustomListsRepository,
        relayListRepository: RelayListRepository,
    ): SelectedLocationTitleUseCase =
        SelectedLocationTitleUseCase(
            customListsRepository = customListsRepository,
            relayListRepository = relayListRepository,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideSelectedLocationUseCase(
        relayListRepository: RelayListRepository,
        wireguardConstraintsRepository: WireguardConstraintsRepository,
        multihopInEffectUseCase: MultihopInEffectUseCase,
    ): SelectedLocationUseCase =
        SelectedLocationUseCase(
            relayListRepository = relayListRepository,
            wireguardConstraintsRepository = wireguardConstraintsRepository,
            multihopInEffectUseCase = multihopInEffectUseCase,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideSplitTunnelingUseCase(
        splitTunnelingRepository: SplitTunnelingRepository,
        applicationsProvider: ApplicationsProvider,
        preferencesRepository: UserPreferencesRepository,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): SplitTunnelingUseCase =
        SplitTunnelingUseCase(
            splitTunnelingRepository = splitTunnelingRepository,
            applicationsProvider = applicationsProvider,
            preferencesRepository = preferencesRepository,
            dispatcher = dispatcher,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideSupportEmailUseCase(
        context: Context,
        problemReportRepository: ProblemReportRepository,
        buildVersion: BuildVersion,
    ): SupportEmailUseCase =
        SupportEmailUseCase(
            context = context,
            problemReportRepository = problemReportRepository,
            buildVersion = buildVersion,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideSystemVpnSettingsAvailableUseCase(
        context: Context,
    ): SystemVpnSettingsAvailableUseCase =
        SystemVpnSettingsAvailableUseCase(
            context = context,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideInternetAvailableUseCase(
        context: Context,
    ): InternetAvailableUseCase =
        InternetAvailableUseCase(
            context = context,
        )

    // Repositories

    @Provides
    @SingleIn(UiScope::class)
    fun providesMultihopMigrationRepository(
        managementService: ManagementService,
    ): MultihopMigrationRepository =
        MultihopMigrationRepository(
            managementService = managementService,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun providesNewDeviceRepository(): NewDeviceRepository = NewDeviceRepository()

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
    ): SettingsRepository =
        SettingsRepository(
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
    ): ChangelogDataProvider =
        ChangelogDataProvider(
            assets = assets,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun providesSplashCompleteRepository(): SplashCompleteRepository = SplashCompleteRepository()

    @Provides
    @SingleIn(UiScope::class)
    fun provideCustomListRepository(
        managementService: ManagementService,
        localeRepository: LocaleRepository,
        languageRepository: LanguageRepository,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): CustomListsRepository =
        CustomListsRepository(
            managementService = managementService,
            localeRepository = localeRepository,
            languageRepository = languageRepository,
            dispatcher = dispatcher,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideCustomVpnRepository(
        managementService: ManagementService,
    ): CustomVpnRepository =
        CustomVpnRepository(
            managementService = managementService,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideApiAccessRepository(
        managementService: ManagementService,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): ApiAccessRepository =
        ApiAccessRepository(
            managementService = managementService,
            dispatcher = dispatcher,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideAutoStartAndConnectOnBootRepository(
        packageManager: PackageManager,
        @Named(BOOT_COMPLETED_RECEIVER_COMPONENT_NAME) bootCompletedComponentName: ComponentName,
    ): AutoStartAndConnectOnBootRepository =
        AutoStartAndConnectOnBootRepository(
            packageManager = packageManager,
            bootCompletedComponentName = bootCompletedComponentName,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideRelayListFilterRepository(
        managementService: ManagementService,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): RelayListFilterRepository =
        RelayListFilterRepository(
            managementService = managementService,
            dispatcher = dispatcher,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideRelayOverridesRepository(
        managementService: ManagementService,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): RelayOverridesRepository =
        RelayOverridesRepository(
            managementService = managementService,
            dispatcher = dispatcher,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideSplitTunnelingRepository(
        managementService: ManagementService,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): SplitTunnelingRepository =
        SplitTunnelingRepository(
            managementService = managementService,
            dispatcher = dispatcher,
        )

    @Provides
    @SingleIn(UiScope::class)
    fun provideWireguardConstraintsRepository(
        managementService: ManagementService,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): WireguardConstraintsRepository =
        WireguardConstraintsRepository(
            managementService = managementService,
            dispatcher = dispatcher,
        )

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

    @Provides
    @SingleIn(UiScope::class)
    fun provideVoucherRepository(
        managementService: ManagementService,
        accountRepository: AccountRepository,
    ): VoucherRepository = VoucherRepository(
        managementService = managementService,
        accountRepository = accountRepository,
    )

    @Provides
    @SingleIn(UiScope::class)
    fun provideAppObfuscationRepository(
        packageManager: PackageManager,
        packageName: PackageName,
    ): AppObfuscationRepository = AppObfuscationRepository(
        packageManager = packageManager,
        self = packageName,
    )

    @Provides
    @SingleIn(UiScope::class)
    fun provideRelayListScrollConnection(): RelayListScrollConnection = RelayListScrollConnection()

    @Provides
    @SingleIn(UiScope::class)
    // TODO This should be different depending on if it is oss or play
    fun providePaymentLogic(): PaymentLogic = EmptyPaymentUseCase()
}

private const val BOOT_COMPLETED_RECEIVER_COMPONENT_NAME = "BOOT_COMPLETED_RECEIVER_COMPONENT_NAME"
