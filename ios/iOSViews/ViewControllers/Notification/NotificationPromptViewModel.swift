// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import MullvadLogging
import SwiftUI
import UserNotifications
import ViewModels

@MainActor
public protocol NotificationPromptViewModelProtocol: ObservableObject {
    var rows: [NotificationPromptViewRowType] { get }
    var isNotificationsDisabled: Bool { get }
    var isNotificationsAllowed: Bool { get }
    var isSkipped: Bool { get }
    func checkNotificationPermission()
}

public enum NotificationPromptViewRowType: Identifiable {
    case header(image: Image, text: LocalizedStringKey)
    case message(LocalizedStringKey, font: Font)
    case action(
        text: LocalizedStringKey,
        style: MullvadButton.Style,
        accessibilityIdentifier: AccessibilityIdentifier,
        action: () -> Void)
    case emptyView

    public var id: UUID {
        UUID()
    }
}

@MainActor
public final class NotificationPromptViewModel: NotificationPromptViewModelProtocol {
    public init() {}

    @Published public var isNotificationsDisabled: Bool = false
    @Published public var isNotificationsAllowed: Bool = false
    @Published public var isSkipped: Bool = false
    private var logger = Logger(label: "NotificationPromptViewModel")

    public var rows: [NotificationPromptViewRowType] {
        [
            .emptyView,
            .header(image: .mullvadIconInfo, text: "Set up notifications"),
            .message(
                "Stay informed about your VPN connection and any actions needed to ensure it works correctly.",
                font: .mullvadSmall),
            .message("We will never send you any ads or tips.", font: .body),
            .emptyView,
            isNotificationsDisabled
                ? NotificationPromptViewRowType.message(
                    "Notifications for Mullvad VPN are disabled on this device. Please change your system settings for Mullvad VPN if you wish to enable them again. These settings can be changed at any time.",
                    font: .mullvadTiny)
                : NotificationPromptViewRowType.message(
                    "These settings can be changed at any time", font: .mullvadTiny),
            .action(
                text: isNotificationsDisabled ? "Open system settings" : "Enable notifications",
                style: .success,
                accessibilityIdentifier: .notificationPromptEnableButton,
                action: { [weak self] in
                    guard let self else { return }
                    if isNotificationsDisabled {
                        if let url = URL(string: UIApplication.openNotificationSettingsURLString) {
                            if UIApplication.shared.canOpenURL(url) {
                                UIApplication.shared.open(url)
                            }
                        }
                    } else {
                        requestNotificationPermission { isGranted in
                            self.isNotificationsAllowed = isGranted
                        }
                    }
                }),
            .action(
                text: "Skip",
                style: .primary,
                accessibilityIdentifier: .notificationPromptSkipButton,
                action: { [weak self] in
                    self?.isSkipped = true
                }),
        ]
    }

    public func checkNotificationPermission() {
        Task { @MainActor in
            self.isNotificationsAllowed = await UNUserNotificationCenter.isAllowed
            self.isNotificationsDisabled = await UNUserNotificationCenter.isDisabled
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

}
