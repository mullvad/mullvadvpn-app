// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import BackgroundTasks
import DependencyContainer
import MullvadLogging
import MullvadMockData
import MullvadREST
import MullvadRustRuntime
import MullvadSettings
import MullvadTypes
import Operations
import UIKit
import UserNotifications

@main
class AppDelegate: UIResponder, UIApplicationDelegate, UNUserNotificationCenterDelegate, @unchecked Sendable {
    nonisolated(unsafe) private var logger: Logger!

    #if targetEnvironment(simulator)
        private var simulatorTunnelProviderHost: SimulatorTunnelProviderHost?
    #endif

    private let operationQueue = AsyncOperationQueue.makeSerial()

    private var tunnelStore: TunnelStore?
    private var addressCacheUpdateScheduler: AddressCacheUpdateScheduler!
    private var settingsObserver: TunnelBlockObserver!
    private var migrationManager: MigrationManager!
    private var shadowsocksLoader: ShadowsocksLoader!
    private var shadowsocksCacheCleaner: ShadowsocksCacheCleaner!
    private var appResetManager: AppResetManager!
    private var migratedSettingsUpdater: MigratedSettingsUpdater!
    private var notificationSettingsUpdater: NotificationSettingsUpdater!
    private let containerURL = ApplicationConfiguration.containerURL

    private var launchArguments: LaunchArguments {
        Container.main.launchArguments()
    }
    private var tunnelManager: TunnelManager {
        Container.main.tunnelManager()
    }
    private var proxyFactory: ProxyFactoryProtocol {
        Container.main.proxyFactory()
    }
    private var apiProxy: APIQuerying {
        Container.main.apiProxy()
    }
    private var accountsProxy: RESTAccountHandling {
        Container.main.accountsProxy()
    }
    private var devicesProxy: DeviceHandling {
        Container.main.devicesProxy()
    }
    private var relayCacheTracker: any RelayCacheTrackerProtocol {
        Container.main.relayCacheTracker()
    }
    private var storePaymentManager: StorePaymentManager {
        Container.main.storePaymentManager()
    }
    private var settingsManager: SettingsManager {
        Container.main.settingsManager()
    }
    private var accessMethodRepository: any AccessMethodRepositoryProtocol {
        Container.main.accessMethodRepository()
    }
    private var appPreferences: AppPreferences {
        Container.main.appPreferences()
    }
    private var ipOverrideRepository: IPOverrideRepositoryProtocol {
        Container.main.ipOverrideRepository()
    }
    private var relaySelector: any RelaySelectorProtocol {
        Container.main.relaySelector()
    }
    private var apiContext: ApiContextProtocol {
        Container.main.apiContext()
    }
    private var breadcrumbsProvider: BreadcrumbsProvider {
        Container.main.breadcrumbsProvider()
    }
    private var inAppLogObserver: InAppLogBlockObserver {
        Container.main.inAppLogObserver()
    }
    private var notificationSettingsListener: any NotificationSettingsPropagation {
        Container.main.notificationSettingsListener()
    }
    private var migratedSettingsListener: any MigratedSettingsPropagation {
        Container.main.migratedSettingsListener()
    }
    private var logRedactor: LogRedacting {
        Container.main.logRedactor()
    }

    /// A checkpoint for the `UIWindowSceneDelegate` to safely run.
    public var doneStarting = false

    // MARK: - Application lifecycle

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
    ) -> Bool {
        Task {
            await finishLaunchingApplication(application, didFinishLaunchingWithOptions: launchOptions)
            doneStarting = true
        }
        /// Poor man's spinlock that doesn't lock.
        /// Drain the main run loop to drive the above Task until it ran to completion.
        /// This method **must** run to completion before `UIWindowSceneDelegate.scene(_:willConnectTo:options:)` can execute.
        repeat {
            RunLoop.main.run(until: Date())
        } while doneStarting == false

        return true
    }

    private func finishLaunchingApplication(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
    ) async {
        // set UIApplication to be able to access it from outside the main actor
        UIApplicationContainer.start()
        application.accessibilityLanguage = Locale.current.language.languageCode?.identifier

        if let overriddenLaunchArguments = try? ProcessInfo.processInfo.decode(LaunchArguments.self) {
            Container.main.launchArguments.override { overriddenLaunchArguments }
        }

        let resetManager = AppResetManager(launchArguments: launchArguments, settingsManager: settingsManager)
        await resetManager.start()

        migrationManager = MigrationManager(cacheDirectory: containerURL, settingsManager: settingsManager)
        configureLogging()

        // Can be removed in 2027.1, see `FileCacheMaintenance`.
        Task.detached(priority: .utility) { [containerURL, logger] in
            let removedOrphanCount = FileCacheMaintenance.removeStaleCacheFiles(in: containerURL)
            if removedOrphanCount > 0 {
                logger?.warning("Removed \(removedOrphanCount) orphaned file cache temporary file(s).")
            }
        }

        let ipOverrideWrapper = IPOverrideWrapper(
            relayCache: RelayCache(cacheDirectory: containerURL),
            ipOverrideRepository: ipOverrideRepository
        )

        let tunnelSettingsListener = TunnelSettingsListener()
        let tunnelSettingsUpdater = SettingsUpdater(listener: tunnelSettingsListener)

        notificationSettingsUpdater = NotificationSettingsUpdater(listener: notificationSettingsListener)
        migratedSettingsUpdater = MigratedSettingsUpdater(listener: migratedSettingsListener)

        let shadowsocksCache = ShadowsocksConfigurationCache(cacheDirectory: containerURL)
        let shadowsocksRelaySelector = ShadowsocksRelaySelector(
            relayCache: ipOverrideWrapper
        )

        let tunnelSettings = (try? settingsManager.readSettings()) ?? LatestTunnelSettings()

        shadowsocksLoader = ShadowsocksLoader(
            cache: shadowsocksCache,
            relaySelector: shadowsocksRelaySelector,
            tunnelSettings: tunnelSettings,
            settingsUpdater: tunnelSettingsUpdater
        )

        shadowsocksCacheCleaner = ShadowsocksCacheCleaner(cache: shadowsocksCache)

        let backgroundTaskProvider = BackgroundTaskProvider(
            backgroundTimeRemaining: application.backgroundTimeRemaining,
            application: application
        )

        let store = TunnelStore(application: backgroundTaskProvider)
        tunnelStore = store

        settingsObserver = TunnelBlockObserver(
            didLoadConfiguration: { tunnelManager in
                // Redact legacy numbers that do not match the account number regex.
                Container
                    .main.logRedactor().addCustomString(
                        tunnelManager.deviceState.accountData?.number ?? ""
                    )
            },
            didUpdateTunnelSettings: { _, settings in
                tunnelSettingsListener.onNewSettings?(settings)
            })
        Container.main.tunnelManager().addObserver(settingsObserver)

        #if NEVER_IN_PRODUCTION
            await tunnelManager.setOnInAppLogHandler { [weak self] entries in
                DispatchQueue.main.async {
                    entries.forEach { self?.inAppLogObserver.didAddLogEntry($0) }
                }
            }
        #endif

        let apiRequestFactory = MullvadApiRequestFactory(
            apiContext: apiContext,
            encoder: REST.Coding.makeJSONEncoder()
        )
        let apiTransportProvider = APITransportProvider(requestFactory: apiRequestFactory)

        setUpSimulatorHost(
            apiTransportProvider: apiTransportProvider,
            relaySelector: relaySelector
        )

        addressCacheUpdateScheduler = AddressCacheUpdateScheduler(
            backgroundTaskProvider: backgroundTaskProvider,
            apiProxy: apiProxy,
            apiContext: apiContext
        )

        registerBackgroundTasks()
        setupNotifications(
            tunnelSettings: tunnelSettings,
            tunnelSettingsUpdater: tunnelSettingsUpdater,
            manager: tunnelManager
        )
        addApplicationNotifications(application: application)

        await startInitialization(
            application: application,
            manager: tunnelManager
        )

        // Pre-warm @Observable infrastructure for LocationNode to avoid first-render lag
        // in SelectLocationView. SwiftUI's observation system has initialization overhead
        // that is cached after first use.
        DispatchQueue.global(qos: .userInitiated).async {
            _ = LocationNode(name: "", code: "")
        }
    }

    func makeApiTransportMonitor(store: TunnelStore) -> APITransportMonitor {
        let apiRequestFactory = MullvadApiRequestFactory(
            apiContext: Container.main.apiContext(),
            encoder: REST.Coding.makeJSONEncoder()
        )
        return APITransportMonitor(
            tunnelManager: Container.main.tunnelManager(),
            tunnelStore: store,
            requestFactory: apiRequestFactory
        )
    }

    private func setUpSimulatorHost(
        apiTransportProvider: APITransportProvider,
        relaySelector: RelaySelectorProtocol
    ) {
        #if targetEnvironment(simulator)
            // Configure mock tunnel provider on simulator
            simulatorTunnelProviderHost = SimulatorTunnelProviderHost(
                relaySelector: relaySelector,
                apiTransportProvider: apiTransportProvider,
                settingsManager: settingsManager
            )
            SimulatorTunnelProvider.shared.delegate = simulatorTunnelProviderHost
        #endif
    }

    // MARK: - UISceneSession lifecycle

    func application(
        _ application: UIApplication,
        configurationForConnecting connectingSceneSession: UISceneSession,
        options: UIScene.ConnectionOptions
    ) -> UISceneConfiguration {
        let sceneConfiguration = UISceneConfiguration(
            name: "Default Configuration",
            sessionRole: connectingSceneSession.role
        )
        sceneConfiguration.delegateClass = SceneDelegate.self

        return sceneConfiguration
    }

    func application(
        _ application: UIApplication,
        didDiscardSceneSessions sceneSessions: Set<UISceneSession>
    ) {}

    // MARK: - Notifications

    @objc private func didBecomeActive(_ notification: Notification) {
        Task {
            await tunnelManager.startPeriodicPrivateKeyRotation()
        }
        relayCacheTracker.startPeriodicUpdates()
        addressCacheUpdateScheduler.startPeriodicUpdates()
    }

    @objc private func willResignActive(_ notification: Notification) {
        withExtendedBackgroundTime { [weak self] in
            await self?.tunnelManager.stopPeriodicPrivateKeyRotation()
        }
        relayCacheTracker.stopPeriodicUpdates()
        addressCacheUpdateScheduler.stopPeriodicUpdates()
    }

    @objc private func didEnterBackground(_ notification: Notification) {
        withExtendedBackgroundTime { [weak self] in
            await self?.scheduleBackgroundTasks()
        }
    }

    private func withExtendedBackgroundTime(completion: @escaping () async -> Void) {
        let id = UIApplication.shared.beginBackgroundTask()
        Task {
            defer {
                UIApplication.shared.endBackgroundTask(id)
            }
            await completion()
        }
    }

    // MARK: - Background tasks

    private func registerBackgroundTasks() {
        registerAppRefreshTask()
        registerAddressCacheUpdateTask()
        registerKeyRotationTask()
    }

    private func registerAppRefreshTask() {
        let isRegistered = BGTaskScheduler.shared.register(
            forTaskWithIdentifier: BackgroundTask.appRefresh.identifier,
            using: .main
        ) { [self] task in
            let handle = relayCacheTracker.updateRelays { result in
                task.setTaskCompleted(success: result.isSuccess)
            }

            task.expirationHandler = { @Sendable in
                handle.cancel()
            }

            scheduleAppRefreshTask()
        }

        if isRegistered {
            logger.debug("Registered app refresh task.")
        } else {
            logger.error("Failed to register app refresh task.")
        }
    }

    private func registerKeyRotationTask() {
        let isRegistered = BGTaskScheduler.shared.register(
            forTaskWithIdentifier: BackgroundTask.privateKeyRotation.identifier,
            using: .main
        ) { task in
            Task { [weak self = self] in
                let handle = await self?.tunnelManager.rotatePrivateKey { error in
                    await self?.scheduleKeyRotationTask()
                    task.setTaskCompleted(success: error == nil)
                }

                task.expirationHandler = { @Sendable in
                    handle?.cancel()
                }
            }
        }

        if isRegistered {
            logger.debug("Registered private key rotation task.")
        } else {
            logger.error("Failed to register private key rotation task.")
        }
    }

    private func registerAddressCacheUpdateTask() {
        let isRegistered = BGTaskScheduler.shared.register(
            forTaskWithIdentifier: BackgroundTask.addressCacheUpdate.identifier,
            using: .main
        ) { [self] task in
            addressCacheUpdateScheduler.updateEndpoints { [self] result in
                scheduleAddressCacheUpdateTask()
                task.setTaskCompleted(success: result.isSuccess)
            }
        }

        if isRegistered {
            logger.debug("Registered address cache update task.")
        } else {
            logger.error("Failed to register address cache update task.")
        }
    }

    private func scheduleBackgroundTasks() async {
        scheduleAppRefreshTask()
        await scheduleKeyRotationTask()
        scheduleAddressCacheUpdateTask()
    }

    private func scheduleAppRefreshTask() {
        do {
            let date = relayCacheTracker.getNextUpdateDate()

            let request = BGAppRefreshTaskRequest(identifier: BackgroundTask.appRefresh.identifier)
            request.earliestBeginDate = date

            logger.debug("Schedule app refresh task at \(date.logFormatted).")

            try BGTaskScheduler.shared.submit(request)
        } catch {
            logger.error(error: error, message: "Could not schedule app refresh task.")
        }
    }

    private func scheduleKeyRotationTask() async {
        guard let date = await tunnelManager.getNextKeyRotationDate() else { return }
        do {
            let request = BGProcessingTaskRequest(identifier: BackgroundTask.privateKeyRotation.identifier)
            request.requiresNetworkConnectivity = true
            request.earliestBeginDate = date

            logger.debug("Schedule key rotation task at \(date.logFormatted).")

            try BGTaskScheduler.shared.submit(request)
        } catch {
            logger.error(error: error, message: "Could not schedule private key rotation task.")
        }
    }

    private func scheduleAddressCacheUpdateTask() {
        do {
            let date = addressCacheUpdateScheduler.nextScheduleDate()

            let request = BGProcessingTaskRequest(identifier: BackgroundTask.addressCacheUpdate.identifier)
            request.requiresNetworkConnectivity = true
            request.earliestBeginDate = date

            logger.debug("Schedule address cache update task at \(date.logFormatted).")

            try BGTaskScheduler.shared.submit(request)
        } catch {
            logger.error(error: error, message: "Could not schedule address cache update task.")
        }
    }

    // MARK: - Private

    private func configureLogging() {
        let header = "MullvadVPN version \(Bundle.main.productVersion)"
        let loggerBuilder = LoggerBuilder.shared

        loggerBuilder.addFileOutput(
            fileURL: ApplicationConfiguration.newLogFileURL(for: .mainApp, in: ApplicationConfiguration.containerURL),
            header: header
        )
        #if NEVER_IN_PRODUCTION
            loggerBuilder.addOSLogOutput(subsystem: ApplicationTarget.mainApp.bundleIdentifier)
            loggerBuilder.addInAppLogOutput(
                process: .app,
                observer: inAppLogObserver
            )
        #endif
        loggerBuilder.install(logRedactor)

        // Initialize Rust logging to forward to Swift Logger
        RustLogging.initialize(logger: Logger(label: "Rust"))

        logger = Logger(label: "AppDelegate")
    }

    private func addApplicationNotifications(application: UIApplication) {
        let notificationCenter = NotificationCenter.default

        notificationCenter.addObserver(
            self,
            selector: #selector(didBecomeActive(_:)),
            name: UIApplication.didBecomeActiveNotification,
            object: application
        )
        notificationCenter.addObserver(
            self,
            selector: #selector(willResignActive(_:)),
            name: UIApplication.willResignActiveNotification,
            object: application
        )
        notificationCenter.addObserver(
            self,
            selector: #selector(didEnterBackground(_:)),
            name: UIApplication.didEnterBackgroundNotification,
            object: application
        )
    }

    private func setupNotifications(
        tunnelSettings: LatestTunnelSettings,
        tunnelSettingsUpdater: SettingsUpdater,
        manager: TunnelManager
    ) {
        let appVersionService = AppVersionService(
            urlSession: URLSession.shared,
            appPreferences: appPreferences,
            mainAppBundleIdentifier: ApplicationTarget.mainApp.bundleIdentifier
        )

        NotificationManager.shared.notificationProviders = [
            SettingsMigrationInAppNotificationProvider(
                tunnelManager: manager,
                migratedSettingsUpdater: migratedSettingsUpdater),
            LatestChangesNotificationProvider(appPreferences: appPreferences),
            TunnelStatusNotificationProvider(tunnelManager: manager),
            AccountExpirySystemNotificationProvider(
                isNotificationEnabled: appPreferences.notificationSettings.isAccountNotificationEnabled,
                notificationSettingsUpdater: notificationSettingsUpdater, tunnelManager: manager),
            AccountExpiryInAppNotificationProvider(tunnelManager: manager),
            NewDeviceNotificationProvider(tunnelManager: manager),
            NewAppVersionInAppNotificationProvider(
                tunnelManager: manager,
                appVersionService: appVersionService
            ),
            InvalidShadowsocksCipherInAppNotificationProvider(breadcrumbsProvider: breadcrumbsProvider),
        ]
        UNUserNotificationCenter.current().delegate = self
    }

    // MARK: Initialisation tasks, which are (mostly) performed asynchronously

    private func startInitialization(application: UIApplication, manager: TunnelManager) async {
        // the new structured code: things here run first, before we run the legacy operations.
        // in the fullness of time, this section will grow and the latter will shrink to nothing
        doWipeSettingsIfNeeded()
        async let loadTunnelStore: () = doLoadTunnelStore()
        async let getDefaultLocation: () = doGetDefaultLocation(manager: manager)
        _ = await [loadTunnelStore, getDefaultLocation]
        await doMigrateSettings(application: application, manager: manager)
        await doResolveDeprecatedSettings(manager: manager)
        await doInitTunnelManager(manager: manager)
    }

    private func doLoadTunnelStore() async {
        do {
            guard let tunnelStore else { throw POSIXError(.ENOSR) }
            try await tunnelStore.loadPersistentTunnels()
        } catch {
            logger.error(
                error: error,
                message: "Failed to load persistent tunnels."
            )
        }
    }

    private func doMigrateSettings(application: UIApplication, manager: TunnelManager) async {
        // Uses NSFileCoordinator to maintain a lock shared between the app and extension
        // it consumes any error states produced in the process
        await withCheckedContinuation { continuation in
            migrationManager.migrateSettings(store: self.settingsManager.store) { [weak self] result in
                guard let self else { return }

                switch result {
                case .success:
                    // Tell the tunnel to re-read tunnel configuration after migration.
                    logger.debug("Successful settings migration")
                    manager.reconnectTunnel(selectNewRelay: true)
                    continuation.resume()

                case .nothing:
                    logger.debug("Attempted settings migration, but found nothing to do")
                    continuation.resume()

                case let .failure(error):
                    logger.error("Failed settings migration: \(error)")

                    Task { @MainActor in
                        let migrationUIHandler =
                            application.connectedScenes
                            .first { $0 is SettingsMigrationUIHandler } as? SettingsMigrationUIHandler

                        if let migrationUIHandler {
                            migrationUIHandler.showMigrationError(error)
                        }

                        continuation.resume()
                    }
                }
            }
        }
    }

    private func doInitTunnelManager(manager: TunnelManager) async {
        // This operation is always treated as successful no matter what the configuration load yields.
        // If the tunnel settings or device state can't be read, we simply pretend they are not there
        // and leave user in logged out state. VPN config will be removed as well.
        await manager.loadConfiguration()
        self.logger.debug("Finished initialization.")
        NotificationManager.shared.updateNotifications()
    }

    /// 1. If the app has never been launched, preload with default settings.
    /// - or -
    /// 1. Has the app been launched at least once after install? (`FirstTimeLaunch.hasFinished`)
    /// 2. Has the app - at some point in time - been updated from a version compatible with wiping settings?
    /// (`SettingsManager.getShouldWipeSettings()`)
    /// If (1) is `false` and (2) is `true`, we know that the app has been freshly installed/reinstalled and is
    /// compatible, thus triggering a settings wipe.
    private func doWipeSettingsIfNeeded() {
        defer {
            settingsManager.setShouldWipeSettings()
        }
        guard !self.appPreferences.hasDoneFirstTimeLaunch else { return }

        if !settingsManager.getShouldWipeSettings() {
            // the app has never been launched
            try? settingsManager.writeSettings(LatestTunnelSettings())
        } else {
            // the app has been launched after a reinstall
            if let deviceState = try? settingsManager.readDeviceState(),
                let accountData = deviceState.accountData,
                let deviceData = deviceState.deviceData
            {
                // this part is asynchronous, but we don't await the result
                _ = self.devicesProxy.deleteDevice(
                    accountNumber: accountData.number,
                    identifier: deviceData.identifier,
                    retryStrategy: .noRetry
                ) { _ in
                    // Do nothing.
                }
            }

            settingsManager.resetStore(policy: .all)
            try? settingsManager.writeSettings(LatestTunnelSettings())

            // Default access methods need to be repopulated again after settings wipe.
            self.accessMethodRepository.addDefaultsMethods()
            // At app startup, the relay cache tracker will get populated with a list of overridden IPs.
            // The overridden IPs will get wiped, therefore, the cache needs to be pruned as well.
            try? self.relayCacheTracker.refreshCachedRelays()
        }
    }

    private func doGetDefaultLocation(manager: TunnelManager) async {
        guard !self.appPreferences.hasDoneFirstTimeLaunch else {
            return
        }
        self.appPreferences.hasDoneFirstTimeLaunch = true
        _ = try? await relayCacheTracker.updateRelays()
        guard let cachedRelays = try? relayCacheTracker.getCachedRelays() else { return }
        let locationService = DefaultLocationService(
            relayCache: cachedRelays, apiContext: apiContext)
        let locationIdentifier = try? await locationService.fetchCurrentLocationIdentifier()
        let userSelectedRelays: UserSelectedRelays =
            if let country = locationIdentifier?.country {
                UserSelectedRelays(locations: [.country(country)])
            } else {
                .default
            }

        let constraint = RelayConstraint.only(userSelectedRelays)

        if !self.appPreferences.hasDoneFirstTimeLogin {
            await manager.updateSettings([
                .relayConstraints(RelayConstraints(entryLocations: constraint, exitLocations: constraint))
            ])
        }
    }

    private func doResolveDeprecatedSettings(manager: TunnelManager) async {
        let resetVisibility: @Sendable () -> Void = {
            Container.main.appPreferences().migratedSettingsState = MigratedSettingsState(
                preMigrationSettings: nil,
                lastInstalledVersion: Bundle.main.productVersion,
                lastMigratedVersion: MigratedVersion.current.rawValue,
                hasCompletedMigrationWizard: true,
                shouldShowMigratedSettingsMenuItem: false)
            Container.main.migratedSettingsListener().onMigratedSettingsHandler?(.noChanges)
        }

        let settingsResolver = DeprecatedSettingsResolver(
            cacheDirectory: containerURL,
            settingsManager: settingsManager,
            relaySelector: relaySelector,
            currentVersion: MigratedVersion(
                rawValue: appPreferences.migratedSettingsState.lastMigratedVersion)
                ?? MigratedVersion.current)

        let isAppUpdated =
            Bundle.main.productVersion != self.appPreferences.migratedSettingsState.lastInstalledVersion

        // Reset the migrated settings menu visibility after an app update.
        // The menu item should only remain visible within the same app version.
        appPreferences.migratedSettingsState.shouldShowMigratedSettingsMenuItem =
            isAppUpdated
            ? false : self.appPreferences.migratedSettingsState.shouldShowMigratedSettingsMenuItem
        appPreferences.migratedSettingsState.hasCompletedMigrationWizard =
            isAppUpdated ? true : self.appPreferences.migratedSettingsState.hasCompletedMigrationWizard

        let result = await settingsResolver.resolve(store: self.settingsManager.store)
        switch result {
        case let .migrated(old, new, changes):
            // Tell the tunnel to re-read tunnel configuration after migration.
            logger.debug("Successful resolving deprecated settings from UI Process")
            appPreferences.migratedSettingsState = MigratedSettingsState(
                preMigrationSettings: old,
                lastInstalledVersion: Bundle.main.productVersion,
                lastMigratedVersion: MigratedVersion.current.rawValue,
                hasCompletedMigrationWizard: changes.isEmpty,
                shouldShowMigratedSettingsMenuItem: !changes.isEmpty)
            migratedSettingsListener.onMigratedSettingsHandler?(changes.isEmpty ? .noChanges : .migrated)
            await manager.updateSettings([.all(new)])

        case .nothing:
            logger.debug(
                "Attempted resolving deprecated settings from UI Process, but It's already up to date, so nothing to do"
            )
            migratedSettingsListener.onMigratedSettingsHandler?(.noChanges)

        case let .failure(error):
            logger.error("Failed resolving deprecated settings from UI Process: \(error)")

            Task { @MainActor in
                resetVisibility()
            }
        }
    }

    // MARK: - UNUserNotificationCenterDelegate

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        nonisolated(unsafe) let nonisolatedResponse = response
        nonisolated(unsafe) let nonisolatedCompletionHandler = completionHandler

        let blockOperation = AsyncBlockOperation(dispatchQueue: .main) {
            NotificationManager.shared.handleSystemNotificationResponse(nonisolatedResponse)

            nonisolatedCompletionHandler()
        }

        operationQueue.addOperation(blockOperation)
    }

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.list, .banner, .sound])
    }
}
