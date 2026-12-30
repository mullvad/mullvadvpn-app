// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import MullvadREST
import MullvadSettings
import Network
import SwiftUI
import UIKit
import UserNotifications

@MainActor
protocol IncludeAllNetworksSettingsViewModel: ObservableObject {
    var includeAllNetworksState: IncludeAllNetworksState { get set }
    var localNetworkSharingState: LocalNetworkSharingState { get set }
    var consent: Bool { get set }

    var shouldShowEnableNotificationsAlert: Bool { get set }
    var shouldShowReconsiderNotificationsAlert: Bool { get set }
    var tunnelIsSecured: Bool { get }
}

class IncludeAllNetworksSettingsViewModelImpl: IncludeAllNetworksSettingsViewModel {
    enum Feature: String {
        case includeAllNetworks = "Force all apps"
        case localNetworkSharing = "Local network sharing"
    }

    @Published var includeAllNetworksState: IncludeAllNetworksState {
        didSet {
            guard oldValue != includeAllNetworksState else { return }
            if includeAllNetworksState == .on {
                Task {
                    if await UNUserNotificationCenter.isDisabled {
                        shouldShowReconsiderNotificationsAlert = true
                    } else if await !UNUserNotificationCenter.isAllowed {
                        shouldShowEnableNotificationsAlert = true
                    }
                }
            }
            var settings = tunnelManager.settings.includeAllNetworks
            settings.includeAllNetworksState = includeAllNetworksState

            // Disable local network sharing so it doesn't get
            // silently enabled when `includeAllNetworks` get reenabled.
            if includeAllNetworksState == .off {
                settings.localNetworkSharingState = .off
            }
            tunnelManager.updateSettings([.includeAllNetworks(settings)])
        }
    }

    @Published var localNetworkSharingState: LocalNetworkSharingState {
        didSet {
            guard oldValue != localNetworkSharingState,
                includeAllNetworksState == .on
            else { return }
            var settings = tunnelManager.settings.includeAllNetworks
            settings.localNetworkSharingState = localNetworkSharingState
            tunnelManager.updateSettings([.includeAllNetworks(settings)])
        }
    }

    @Published var consent: Bool {
        didSet {
            appPreferences.includeAllNetworksConsent = consent
        }
    }

    @Published var shouldShowEnableNotificationsAlert: Bool = false
    @Published var shouldShowReconsiderNotificationsAlert: Bool = false

    var tunnelIsSecured: Bool {
        // Tunnel is considered secured if network is down and the tunnel state
        // is "secured".
        tunnelManager.tunnelStatus.state != .error(.offline)
            && tunnelManager.tunnelStatus.state.isSecured
    }

    let tunnelManager: TunnelManager
    var appPreferences: AppPreferencesDataSource
    var observer: TunnelBlockObserver?

    init(tunnelManager: TunnelManager, appPreferences: AppPreferencesDataSource) {
        self.tunnelManager = tunnelManager
        self.appPreferences = appPreferences

        includeAllNetworksState = tunnelManager.settings.includeAllNetworks.includeAllNetworksState
        localNetworkSharingState = tunnelManager.settings.includeAllNetworks.localNetworkSharingState
        consent = appPreferences.includeAllNetworksConsent

        let observer = TunnelBlockObserver(
            didUpdateTunnelSettings: { _, newSettings in
                self.includeAllNetworksState = newSettings.includeAllNetworks.includeAllNetworksState
                self.localNetworkSharingState = newSettings.includeAllNetworks.localNetworkSharingState
            }
        )

        self.observer = observer
        tunnelManager.addObserver(observer)
    }
}

// MARK: Notifications

extension IncludeAllNetworksSettingsViewModel {
    func navigateToAppNotificationSystemSettings() {
        if let appSettings = URL(string: UIApplication.openNotificationSettingsURLString),
            UIApplication.shared.canOpenURL(appSettings)
        {
            UIApplication.shared.open(appSettings)
        }
    }

    func requestNotificationPermissions(completion: ((Bool, Error?) -> Void)?) {
        let authorizationOptions: UNAuthorizationOptions = [.alert, .sound, .badge]
        nonisolated(unsafe) let completion = completion

        UNUserNotificationCenter.current().requestAuthorization(options: authorizationOptions) { granted, error in
            DispatchQueue.main.async {
                completion?(granted, error)
            }
        }
    }

    func checkNotificationPermissions(completion: @escaping (UNAuthorizationStatus) -> Void) {
        nonisolated(unsafe) let completion = completion

        UNUserNotificationCenter.current().getNotificationSettings { notificationSettings in
            let status = notificationSettings.authorizationStatus
            DispatchQueue.main.async {
                completion(status)
            }
        }
    }
}

// MARK: Alerts

extension IncludeAllNetworksSettingsViewModel {
    func getEnableNotificationsAlert(completion: @escaping () -> Void) -> MullvadAlert {
        let message =
            NSLocalizedString(
                "We can send you a notification when an update is available so that you can disable "
                    + "this feature or disconnect before updating. This can be changed at any time "
                    + "in system settings.",
                comment: ""
            )

        return MullvadAlert(
            type: .warning,
            messages: [LocalizedStringKey(message)],
            actions: [
                MullvadAlert.Action(
                    type: .primary,
                    title: "Enable notifications",
                    handler: { [weak self] in
                        self?.requestNotificationPermissions(completion: nil)
                        self?.shouldShowEnableNotificationsAlert = false
                        completion()
                    }
                ),
                MullvadAlert.Action(
                    type: .secondary,
                    title: "Got it!",
                    identifier: .includeAllNetworksNotificationsAlertDismissButton,
                    handler: { [weak self] in
                        self?.shouldShowEnableNotificationsAlert = false
                        completion()
                    }
                ),
            ]
        )
    }

    func getReconsiderNotificationsAlert(completion: @escaping () -> Void) -> MullvadAlert {
        let message = [
            (NSLocalizedString(
                "You currently have notifications disabled. This means that we cannot send you a "
                    + "notification when an update is available so that you can disable this "
                    + "feature or disconnect before updating.", comment: "")),
            (NSLocalizedString(
                "Please enable notifications to ensure that you do not lose network connectivity. "
                    + "Would you like to continue anyways?", comment: "")),
        ].joinedParagraphs()

        return MullvadAlert(
            type: .warning,
            messages: [LocalizedStringKey(message)],
            actions: [
                MullvadAlert.Action(
                    type: .primary,
                    title: "Open system settings",
                    handler: { [weak self] in
                        self?.navigateToAppNotificationSystemSettings()
                        self?.shouldShowReconsiderNotificationsAlert = false
                        completion()
                    }
                ),
                MullvadAlert.Action(
                    type: .destructiveSecondary,
                    title: "Yes, continue",
                    identifier: .includeAllNetworksNotificationsAlertDismissButton,
                    handler: { [weak self] in
                        self?.shouldShowReconsiderNotificationsAlert = false
                        completion()
                    }
                ),
            ]
        )
    }

    func getLanSharingInfoAlert(completion: @escaping () -> Void) -> MullvadAlert {
        let messageInfo = [
            (NSLocalizedString(
                "This feature allows access to other devices on the local network, "
                    + "such as for sharing, printing, streaming, etc.", comment: "")),
            (NSLocalizedString(
                "It does this by allowing network communication outside the tunnel "
                    + "to local multicast and broadcast ranges as well as to and from "
                    + "these private IP ranges:", comment: "")),
        ].joinedParagraphs()

        let ipList = [
            " ∙ 10.0.0.0/8",
            " ∙ 172.16.0.0/12",
            " ∙ 192.168.0.0/16",
            " ∙ 169.254.0.0/16",
            " ∙ fe80::/10",
            " ∙ fc00::/7",
        ].joinedParagraphs(lineBreaks: 1)

        let messageAttention = NSLocalizedString(
            "Attention: toggling “Local network sharing” requires restarting the VPN "
                + "connection.", comment: "")

        return MullvadAlert(
            type: .info,
            messages: [
                LocalizedStringKey(messageInfo),
                LocalizedStringKey(ipList),
                LocalizedStringKey(""),
                LocalizedStringKey(messageAttention),
            ],
            actions: [
                .init(
                    type: .primary,
                    title: "Got it!",
                    identifier: .includeAllNetworksNotificationsAlertDismissButton,
                    handler: {
                        completion()
                    }
                )
            ]
        )
    }

    func getEnableFeatureAlert(
        feature: IncludeAllNetworksSettingsViewModelImpl.Feature,
        enabled: Bool,
        completion: @escaping () -> Void
    ) -> MullvadAlert? {
        let setValue: (Bool) -> Void = { [weak self] enabled in
            switch feature {
            case .includeAllNetworks:
                self?.includeAllNetworksState.isEnabled = enabled
            case .localNetworkSharing:
                self?.localNetworkSharingState.isEnabled = enabled
            }
        }

        guard tunnelIsSecured else {
            setValue(enabled)
            return nil
        }

        var message: [String] = {
            let firstMessage =
                if enabled {
                    String(
                        format:
                            NSLocalizedString(
                                "Enabling “%@“ requires restarting the VPN connection, which will disconnect "
                                    + "you and briefly expose your traffic. To prevent this, manually enable "
                                    + "Airplane Mode and turn off Wi-Fi before continuing.", comment: ""),
                        NSLocalizedString(feature.rawValue, comment: "")
                    )
                } else {
                    String(
                        format:
                            NSLocalizedString(
                                "Disabling “%@“ requires restarting the VPN connection, which will disconnect "
                                    + "you and briefly expose your traffic. To prevent this, manually enable "
                                    + "Airplane Mode and turn off Wi-Fi before continuing.", comment: ""),
                        NSLocalizedString(feature.rawValue, comment: "")
                    )
                }
            return [
                firstMessage,
                NSLocalizedString("Would you like to continue?", comment: ""),
            ]
        }()
        if !enabled && feature == .includeAllNetworks {
            message.insert(
                String(
                    format: NSLocalizedString("This will also disable “%@“.", comment: ""),
                    NSLocalizedString("Local Network Sharing", comment: ""),
                ),
                at: 1
            )
        }

        return MullvadAlert(
            type: .warning,
            messages: [LocalizedStringKey(message.joinedParagraphs())],
            actions: [
                MullvadAlert.Action(
                    type: .destructivePrimary,
                    title: "Yes, continue",
                    identifier: .includeAllNetworksNotificationsAlertDismissButton,
                    handler: {
                        setValue(enabled)
                        completion()
                    }
                ),
                MullvadAlert.Action(
                    type: .primary,
                    title: "Cancel",
                    handler: {
                        completion()
                    }
                ),
            ]
        )
    }
}

// MARK: Mock

class MockIncludeAllNetworksTunnelSettingsViewModel: IncludeAllNetworksSettingsViewModel {
    var includeAllNetworksState: IncludeAllNetworksState
    var localNetworkSharingState: LocalNetworkSharingState
    var consent: Bool

    var shouldShowEnableNotificationsAlert = false
    var shouldShowReconsiderNotificationsAlert = false
    var tunnelIsSecured = false

    init(
        settings: IncludeAllNetworksSettings = IncludeAllNetworksSettings(),
        appPreferences: AppPreferencesDataSource = AppPreferences()
    ) {
        includeAllNetworksState = settings.includeAllNetworksState
        localNetworkSharingState = settings.localNetworkSharingState
        consent = appPreferences.includeAllNetworksConsent
    }
}
