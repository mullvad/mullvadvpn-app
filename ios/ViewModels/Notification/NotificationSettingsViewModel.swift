// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import Combine
import MullvadLogging
import MullvadSettings
import SwiftUI
import UserNotifications

@MainActor
public protocol NotificationSettingsViewModelProtocol: ObservableObject {
    var isNotificationsAllowed: Bool { get set }
    var isNotificationsDisabled: Bool { get set }
    var settings: NotificationSettings { get set }

    func binding(for key: NotificationKeys) -> Binding<Bool>
    func checkNotificationPermission()
    func openAppSettings()
    func enableNotifications()
}

public final class NotificationSettingsViewModel: NotificationSettingsViewModelProtocol {
    @Published public var isNotificationsAllowed: Bool = false
    @Published public var isNotificationsDisabled: Bool = false
    @Published public var settings: NotificationSettings = NotificationSettings()
    private var logger = Logger(label: "NotificationSettingsViewModel")

    public init(settings: NotificationSettings) {
        self.settings = settings
    }

    public func checkNotificationPermission() {
        Task { @MainActor in
            self.isNotificationsAllowed = await UNUserNotificationCenter.isAllowed
            self.isNotificationsDisabled = await UNUserNotificationCenter.isDisabled
        }
    }

    public func enableNotifications() {
        if isNotificationsDisabled {
            openAppSettings()
        } else {
            requestNotificationPermission { isGranted in
                self.isNotificationsAllowed = isGranted
            }
        }
    }

    private func requestNotificationPermission(completion: @MainActor @Sendable @escaping (Bool) -> Void) {
        let options: UNAuthorizationOptions = [.alert, .sound, .badge]

        UNUserNotificationCenter
            .current()
            .requestAuthorization(options: options) { granted, error in
                Task { @MainActor in
                    if let error = error as NSError? {
                        self.logger.error(
                            error: error,
                            message: "Failed to obtain user notifications authorizations"
                        )
                        completion(false)
                    } else {
                        completion(true)
                    }

                }
            }
    }

    public func openAppSettings() {
        if let url = URL(string: UIApplication.openNotificationSettingsURLString) {
            if UIApplication.shared.canOpenURL(url) {
                UIApplication.shared.open(url)
            }
        }
    }

    public func binding(for key: NotificationKeys) -> Binding<Bool> {
        Binding(
            get: { self.settings[key] && self.isNotificationsAllowed },
            set: { self.settings[key] = $0 && self.isNotificationsAllowed }
        )
    }
}
