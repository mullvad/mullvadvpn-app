package net.mullvad.mullvadvpn.di

import android.app.Application
import android.content.Context
import android.content.res.Resources
import android.system.Os
import androidx.core.app.NotificationManagerCompat
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStore
import co.touchlab.kermit.Logger
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.IntoSet
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metrox.android.MetroAppComponentProviders
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import net.mullvad.mullvadvpn.BuildConfig
import net.mullvad.mullvadvpn.lib.common.constant.GRPC_SOCKET_FILE_NAME
import net.mullvad.mullvadvpn.lib.common.constant.GRPC_SOCKET_FILE_NAMED_ARGUMENT
import net.mullvad.mullvadvpn.lib.endpoint.ApiEndpointFromIntentHolder
import net.mullvad.mullvadvpn.lib.endpoint.ApiEndpointOverride
import net.mullvad.mullvadvpn.lib.grpc.ManagementService
import net.mullvad.mullvadvpn.lib.model.BuildVersion
import net.mullvad.mullvadvpn.lib.model.Notification
import net.mullvad.mullvadvpn.lib.model.NotificationChannel
import net.mullvad.mullvadvpn.lib.model.PackageName
import net.mullvad.mullvadvpn.lib.pushnotification.NotificationChannelFactory
import net.mullvad.mullvadvpn.lib.pushnotification.NotificationManager
import net.mullvad.mullvadvpn.lib.pushnotification.NotificationProvider
import net.mullvad.mullvadvpn.lib.pushnotification.ScheduleNotificationAlarmUseCase
import net.mullvad.mullvadvpn.lib.pushnotification.accountexpiry.AccountExpiryNotificationProvider
import net.mullvad.mullvadvpn.lib.pushnotification.tunnelstate.TunnelStateNotificationProvider
import net.mullvad.mullvadvpn.lib.repository.AccountRepository
import net.mullvad.mullvadvpn.lib.repository.ConnectionProxy
import net.mullvad.mullvadvpn.lib.repository.DeviceRepository
import net.mullvad.mullvadvpn.lib.repository.LocaleRepository
import net.mullvad.mullvadvpn.lib.repository.RelayLocationTranslationRepository
import net.mullvad.mullvadvpn.lib.usecase.AccountExpiryNotificationActionUseCase
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferences
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesMigration
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesSerializer

@DependencyGraph(AppScope::class)
interface AppGraph : MetroAppComponentProviders {
    val notificationChannelFactory: NotificationChannelFactory
    val notificationManager: NotificationManager
    val connectionProxy: ConnectionProxy
    val applicationScope: ApplicationScope
    val accountExpiryNotificationActionUseCase: AccountExpiryNotificationActionUseCase
    val scheduleNotificationAlarmUseCase: ScheduleNotificationAlarmUseCase
    val accountExpiryNotificationProvider: AccountExpiryNotificationProvider

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(@Provides application: Application): AppGraph
    }

    @Provides fun provideContext(application: Application): Context = application

    @Provides fun provideResources(application: Application): Resources = application.resources

    @Provides
    fun provideApplicationScope(): ApplicationScope = ApplicationScope.createDoNotCallUseDiInstead()

    @Provides
    fun providePackageName(application: Application): PackageName =
        PackageName(application.packageName)

    @Provides
    fun provideBuildVersion(): BuildVersion =
        BuildVersion(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)

    @Provides
    @SingleIn(AppScope::class)
    @Named(GRPC_SOCKET_FILE_NAMED_ARGUMENT)
    fun provideGrpcSocketFile(application: Application): File =
        File(application.noBackupFilesDir, GRPC_SOCKET_FILE_NAME)

    @Provides
    @SingleIn(AppScope::class)
    fun provideUserPreferencesStore(
        application: Application,
    ): DataStore<UserPreferences> = application.userPreferencesStore

    @Provides
    @SingleIn(AppScope::class)
    fun provideNotificationManagerCompat(application: Application): NotificationManagerCompat =
        NotificationManagerCompat.from(application)

    @Provides
    @SingleIn(AppScope::class)
    @IntoSet
    fun provideTunnelUpdatesNotificationChannel(): NotificationChannel =
        NotificationChannel.TunnelUpdates

    @Provides
    @SingleIn(AppScope::class)
    @IntoSet
    fun provideAccountUpdatesNotificationChannel(): NotificationChannel =
        NotificationChannel.AccountUpdates

    @Provides
    @SingleIn(AppScope::class)
    fun provideAccountExpiryNotificationProvider(): AccountExpiryNotificationProvider =
        AccountExpiryNotificationProvider(
            channelId = NotificationChannel.AccountUpdates.id,
        )

    @Provides
    @IntoSet
    @SingleIn(AppScope::class)
    @Suppress("UNCHECKED_CAST")
    fun provideAccountExpiryNotificationProviderAsNotificationProvider(
        accountExpiryNotificationProvider: AccountExpiryNotificationProvider,
    ): NotificationProvider<Notification> =
        accountExpiryNotificationProvider as NotificationProvider<Notification>

    @Provides
    @SingleIn(AppScope::class)
    fun provideTunnelStateNotificationProvider(
        context: Context,
        connectionProxy: ConnectionProxy,
        deviceRepository: DeviceRepository,
        preferences: UserPreferencesRepository,
        scope: CoroutineScope = MainScope(),
    ): TunnelStateNotificationProvider =
        TunnelStateNotificationProvider(
            channelId = NotificationChannel.TunnelUpdates.id,
            context = context,
            connectionProxy = connectionProxy,
            deviceRepository = deviceRepository,
            preferences = preferences,
            scope = scope,
        )

    @Provides
    @IntoSet
    @SingleIn(AppScope::class)
    @Suppress("UNCHECKED_CAST")
    fun provideTunnelStateNotificationProviderAsNotificationProvider(
        tunnelStateNotificationProvider: TunnelStateNotificationProvider,
    ): NotificationProvider<Notification> =
        tunnelStateNotificationProvider as NotificationProvider<Notification>

    @Provides
    fun provideScheduleNotificationAlarmUseCase(
        context: Context,
        userPreferencesRepository: UserPreferencesRepository,
    ): ScheduleNotificationAlarmUseCase =
        ScheduleNotificationAlarmUseCase(
            applicationContext = context.applicationContext,
            userPreferencesRepository = userPreferencesRepository,
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideAccountExpiryNotificationActionUseCase(
        accountRepository: AccountRepository,
        managementService: ManagementService,
    ): AccountExpiryNotificationActionUseCase =
        AccountExpiryNotificationActionUseCase(
            accountRepository = accountRepository,
            managementService = managementService,
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideConnectionProxy(
        context: Context,
        managementService: ManagementService,
        translationRepository: RelayLocationTranslationRepository,
    ): ConnectionProxy =
        ConnectionProxy(
            context = context,
            managementService = managementService,
            translationRepository = translationRepository,
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideManagementService(
        @Named(GRPC_SOCKET_FILE_NAMED_ARGUMENT) rpcSocketFile: File,
        extensiveLogging: Boolean = BuildConfig.DEBUG,
        scope: CoroutineScope = MainScope(),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): ManagementService =
        ManagementService(
            rpcSocketFile = rpcSocketFile,
            extensiveLogging = extensiveLogging,
            scope = scope,
            ioDispatcher = ioDispatcher,
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideNotificationManager(
        notificationManagerCompat: NotificationManagerCompat,
        notificationProviders: Set<NotificationProvider<Notification>>,
        context: Context,
    ): NotificationManager =
        NotificationManager(
            notificationManagerCompat = notificationManagerCompat,
            notificationProviders = notificationProviders.toList(),
            context = context,
            scope = MainScope(),
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideNotificationChannelFactory(
        notificationManagerCompat: NotificationManagerCompat,
        resources: Resources,
        channels: Set<NotificationChannel>,
    ): NotificationChannelFactory =
        NotificationChannelFactory(
            notificationManagerCompat = notificationManagerCompat,
            resources = resources,
            channels = channels.toList(),
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideUserPreferenceRepository(
        userPreferencesStore: DataStore<UserPreferences>,
        buildVersion: BuildVersion,
    ): UserPreferencesRepository =
        UserPreferencesRepository(
            userPreferencesStore = userPreferencesStore,
            buildVersion = buildVersion,
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideAccountRepository(
        managementService: ManagementService,
        deviceRepository: DeviceRepository,
        preferencesRepository: UserPreferencesRepository,
    ): AccountRepository =
        AccountRepository(
            managementService = managementService,
            deviceRepository = deviceRepository,
            preferencesRepository = preferencesRepository,
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideRelayLocationTranslationRepository(
        context: Context,
        localeRepository: LocaleRepository,
        externalScope: CoroutineScope = MainScope(),
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): RelayLocationTranslationRepository =
        RelayLocationTranslationRepository(
            context = context,
            localeRepository = localeRepository,
            externalScope = externalScope,
            dispatcher = dispatcher,
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideDeviceRepository(
        managementService: ManagementService,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): DeviceRepository =
        DeviceRepository(
            managementService = managementService,
            dispatcher = dispatcher,
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideLocaleRepository(
        resources: Resources,
    ): LocaleRepository =
        LocaleRepository(
            resources = resources,
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideApiEndpointFromIntentHolder(): ApiEndpointFromIntentHolder =
        ApiEndpointFromIntentHolder()

    @Provides
    @SingleIn(AppScope::class)
    fun provideApiEndpointOverride(): ApiEndpointOverride? =
        if(BuildConfig.FLAVOR_infrastructure != "prod") {
            // If we override the endpoint we should also set the
            // Override the MULLVAD_CONNCHECK_HOST used by the daemon.
            if (BuildConfig.AM_I_URL.isNotEmpty()) {
                Os.setenv("MULLVAD_CONNCHECK_HOST", BuildConfig.AM_I_URL, true)
            }

            ApiEndpointOverride(
                hostname = BuildConfig.API_ENDPOINT,
                address = BuildConfig.API_IP,
                sigsumTrustedPubkeys = BuildConfig.SIGSUM_TRUSTED_PUBKEYS,
            )
        } else {
            null
        }
}

private val Context.userPreferencesStore: DataStore<UserPreferences> by
    dataStore(
        fileName = APP_PREFERENCES_NAME,
        serializer = UserPreferencesSerializer,
        produceMigrations = { UserPreferencesMigration.migrations(it, APP_PREFERENCES_NAME) },
        corruptionHandler =
            ReplaceFileCorruptionHandler {
                // HACK: https://issuetracker.google.com/issues/346197747
                // Due to known issue in DataStore the settings file sometimes get corrupted, to
                // avoid users getting stuck in a crash loop we reset the settings file.
                Logger.e(throwable = it) {
                    "Corruption of DataStore file occurred, restoring preferences file"
                }
                UserPreferences.getDefaultInstance()
            },
    )
