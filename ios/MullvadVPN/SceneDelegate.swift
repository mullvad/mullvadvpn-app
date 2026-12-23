// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import DependencyContainer
import MullvadLogging
import MullvadREST
import MullvadSettings
import MullvadTypes
import Operations
import UIKit

class SceneDelegate: UIResponder, UIWindowSceneDelegate, @preconcurrency SettingsMigrationUIHandler {
    private let logger = Logger(label: "SceneDelegate")

    var window: UIWindow?
    var logWindow: UIWindow?
    private var privacyOverlayWindow: UIWindow?
    private var isSceneConfigured = false

    private var appCoordinator: ApplicationCoordinator?

    private var tunnelObserver: TunnelObserver?

    var appDelegate: AppDelegate {
        UIApplication.shared.delegate as! AppDelegate
    }

    private var accessMethodRepository: AccessMethodRepositoryProtocol {
        Container.main.accessMethodRepository()
    }

    /// The `tunnelManager` is guaranteed to have a value when this is called
    private var tunnelManager: TunnelManager {
        Container.main.tunnelManager()
    }

    private var settingsManager: SettingsManager {
        Container.main.settingsManager()
    }

    // MARK: - Private

    // Default cooldown interval between device data requests.
    private let deviceDataDefaultWaitInterval = Duration.minutes(1)
    // Interval in days when account is considered to be close to expiry.
    private let accountCloseToExpiryDays = 4
    private var deviceUpdateThrottle: ActionThrottle?

    private func addTunnelObserver() {
        let tunnelObserver = TunnelBlockObserver(
            didLoadConfiguration: { [weak self] _ in
                self?.configureScene()
            },
            didUpdateDeviceState: { [weak self] _, deviceState, _ in
                self?.deviceStateDidChange(deviceState)
            }
        )

        self.tunnelObserver = tunnelObserver
        tunnelManager.addObserver(tunnelObserver)
    }

    private func configureScene() {
        guard !isSceneConfigured else { return }

        isSceneConfigured = true
        disableAnimationsIfNeeded()

        deviceUpdateThrottle = ActionThrottle(
            waitInterval: deviceDataDefaultWaitInterval,
            action: { [tunnelManager] in
                try? await tunnelManager.updateDeviceData()
            })

        refreshLoginMetadata(forceUpdate: true)

        appCoordinator = ApplicationCoordinator(
            tunnelManager: Container.main.tunnelManager(),
            storePaymentManager: Container.main.storePaymentManager(),
            relayCacheTracker: Container.main.relayCacheTracker(),
            apiProxy: Container.main.apiProxy(),
            devicesProxy: Container.main.devicesProxy(),
            accountsProxy: Container.main.accountsProxy(),
            outgoingConnectionService: OutgoingConnectionService(
                outgoingConnectionProxy: OutgoingConnectionProxy(
                    apiContext: Container.main.apiContext()
                )
            ),
            appPreferences: Container.main.appPreferences(),
            accessMethodRepository: Container.main.accessMethodRepository(),
            ipOverrideRepository: Container.main.ipOverrideRepository(),
            relaySelectorWrapper: Container.main.relaySelector(),
            breadcrumbsProvider: Container.main.breadcrumbsProvider(),
            settingsManager: Container.main.settingsManager(),
            logRedactor: Container.main.logRedactor(),
            migratedSettingsListener: Container.main.migratedSettingsListener(),
            inAppLogObserver: Container.main.inAppLogObserver()
        )

        appCoordinator?.onShowSettings = { [weak self] in
            // Refresh account data and device each time user opens settings
            self?.refreshLoginMetadata(forceUpdate: true)
        }

        appCoordinator?.onNewNotificationSettings = { notificationSettings in
            Container.main.notificationSettingsListener().onNewSettings?(
                notificationSettings
            )
            NotificationManager.shared.updateNotifications()
        }

        appCoordinator?.onShowAccount = { [weak self] in
            // Refresh account data and device each time user opens account controller
            self?.refreshLoginMetadata(forceUpdate: true)
        }

        window?.rootViewController = appCoordinator?.rootViewController
        appCoordinator?.start()

        #if NEVER_IN_PRODUCTION
            setUpLogOverlay()
        #endif
    }

    private func disableAnimationsIfNeeded() {
        guard Container.main.launchArguments().areAnimationsDisabled else {
            return
        }
        [privacyOverlayWindow, window]
            .compactMap { $0 }
            .forEach { $0.layer.speed = 100 }
    }

    private func setShowsPrivacyOverlay(_ showOverlay: Bool) {
        if showOverlay {
            privacyOverlayWindow?.isHidden = false
            privacyOverlayWindow?.makeKeyAndVisible()
        } else {
            privacyOverlayWindow?.isHidden = true
            window?.makeKeyAndVisible()
        }
    }

    private func deviceStateDidChange(_ deviceState: DeviceState) {
        switch deviceState {
        case .loggedOut, .revoked:
            resetLoginMetadataThrottling()

        case .loggedIn:
            break
        }
    }

    /**
     Refresh login metadata (account and device data) potentially throttling refresh requests based on recency of
     the last issued request.

     Account data is always refreshed when either settings or account are presented on screen, otherwise only when close
     to or past expiry.

     Both account and device data are refreshed regardless of other conditions when `forceUpdate` is `true`.
     */
    private func refreshLoginMetadata(forceUpdate: Bool) {
        let isPresentingSettings = appCoordinator?.isPresentingSettings ?? false
        let isPresentingAccount = appCoordinator?.isPresentingAccount ?? false
        let isCloseToExpiry =
            (tunnelManager.deviceState.accountData?.daysUntilExpiry).map { $0 < accountCloseToExpiryDays } ?? false

        let shouldUpdateDeviceData = tunnelManager.deviceState.isLoggedIn
        let shouldUpdateAccountData =
            tunnelManager.deviceState.accountData != nil
            && (forceUpdate || isPresentingSettings || isPresentingAccount || isCloseToExpiry)
        if shouldUpdateAccountData {
            Task {
                try? await tunnelManager.updateAccountData()
            }
        }
        if shouldUpdateDeviceData {
            Task {
                await deviceUpdateThrottle?.requestAction(force: forceUpdate)
            }
        }
    }

    /**
     Reset throttling for login metadata making a subsequent refresh request execute unthrottled.
     */
    private func resetLoginMetadataThrottling() {
        Task {
            await deviceUpdateThrottle?.reset()
        }
    }

    // MARK: - UIWindowSceneDelegate

    func scene(
        _ scene: UIScene,
        willConnectTo session: UISceneSession,
        options connectionOptions: UIScene.ConnectionOptions
    ) {
        /// The body of this function cannot execute before
        /// `UIApplicationDelegate.application(_:didFinishLaunchingWithOptions:)` ran to completion
        /// because it force unwraps properties of the `UIApplicationDelegate`
        /// This cannot race because it's only ever read and modified from within the UI execution context.
        repeat {
            RunLoop.main.run(until: Date())
        } while appDelegate.doneStarting == false

        guard let windowScene = scene as? UIWindowScene else { return }
        let launchViewController = LaunchViewController()

        window = UIWindow(windowScene: windowScene)
        window?.rootViewController = launchViewController

        privacyOverlayWindow = UIWindow(windowScene: windowScene)
        privacyOverlayWindow?.rootViewController = launchViewController
        privacyOverlayWindow?.windowLevel = .alert + 1

        // Forces all navigation bar titles to be white. This is needed since SwiftUI does not provide a way to change the title color.
        UINavigationBar.appearance().titleTextAttributes = [.foregroundColor: UIColor.primaryTextColor]
        UINavigationBar.appearance().largeTitleTextAttributes = UINavigationBar.appearance().titleTextAttributes

        window?.makeKeyAndVisible()
        addTunnelObserver()

        configureScene()
        // The store payment manager will issue network requests
        // Move those in a task to avoid the scene configuration being dependant on successful networking
        Task {
            await Container.main.storePaymentManager().start()
        }
    }

    func sceneDidDisconnect(_ scene: UIScene) {}

    func sceneDidBecomeActive(_ scene: UIScene) {
        if isSceneConfigured {
            refreshLoginMetadata(forceUpdate: false)
        }

        setShowsPrivacyOverlay(false)
    }

    func sceneWillResignActive(_ scene: UIScene) {
        setShowsPrivacyOverlay(true)
    }

    func sceneWillEnterForeground(_ scene: UIScene) {}

    func sceneDidEnterBackground(_ scene: UIScene) {}

    // MARK: - SettingsMigrationUIHandler

    func showMigrationError(_ error: Error) {
        guard let appCoordinator else {
            return
        }

        let presentation = AlertPresentation(
            id: "settings-migration-error-alert",
            title: NSLocalizedString("Settings migration error", comment: ""),
            message: Self.migrationErrorReason(error),
            buttons: [
                AlertAction(
                    title: NSLocalizedString("Got it!", comment: ""),
                    style: .default
                )
            ]
        )

        let presenter = AlertPresenter(context: appCoordinator)
        presenter.showAlert(presentation: presentation, animated: true)
    }

    private static func migrationErrorReason(_ error: Error) -> String {
        if error is UnsupportedSettingsVersionError {
            return NSLocalizedString(
                """
                The version of settings stored on device is unrecognized.\
                Settings will be reset to defaults and the device will be logged out.
                """,
                comment: ""
            )
        } else {
            return NSLocalizedString(
                """
                Internal error occurred. Settings will be reset to defaults and device logged out.
                """,
                comment: ""
            )
        }
    }
}
