// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import Foundation
import MullvadSettings

public struct RootDeviceInfoViewModel {
    public let configuration: RootConfiguration
    public init(isPresentingAccountExpiryBanner: Bool, deviceState: DeviceState) {
        configuration = RootConfiguration(
            deviceName: deviceState.deviceData?.capitalizedName,
            expiry: (isPresentingAccountExpiryBanner || (deviceState.accountData?.isExpired ?? true))
                ? nil
                : deviceState.accountData?.expiry,
            showsAccountButton: deviceState.isLoggedIn
        )
    }
}

public struct RootConfiguration {
    var deviceName: String?
    var expiry: Date?
    public var showsAccountButton: Bool

    public init(deviceName: String? = nil, expiry: Date? = nil, showsAccountButton: Bool) {
        self.deviceName = deviceName
        self.expiry = expiry
        self.showsAccountButton = showsAccountButton
    }
}
