// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only
import UserNotifications

extension UNUserNotificationCenter {
    public static var isAllowed: Bool {
        get async {
            let authorizationStatus = await UNUserNotificationCenter.authorizationStatus
            return authorizationStatus == .authorized
        }
    }

    public static var isDisabled: Bool {
        get async {
            let authorizationStatus = await UNUserNotificationCenter.authorizationStatus
            return authorizationStatus == .denied
        }
    }

    static var authorizationStatus: UNAuthorizationStatus {
        get async {
            let settings = await UNUserNotificationCenter.current().notificationSettings()
            return settings.authorizationStatus
        }
    }
}
