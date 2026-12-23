// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import MullvadTypes
import SwiftUI

@Observable public final class HeaderBarViewModel {
    public var rootConfiguration: RootConfiguration
    public var headerBarPresentation: HeaderBarPresentation
    public var breadcrumb: Breadcrumb?
    public var showDeviceInfo: Bool = true
    public var safeAreaTop: CGFloat = 0

    public var onAccountTap: (() -> Void)?
    public var onSettingsTap: (() -> Void)?
    public var onHeightChange: ((CGFloat) -> Void)?

    public init(
        rootConfiguration: RootConfiguration,
        headerBarPresentation: HeaderBarPresentation,
        breadcrumb: Breadcrumb? = nil
    ) {
        self.rootConfiguration = rootConfiguration
        self.headerBarPresentation = headerBarPresentation
        self.breadcrumb = breadcrumb
    }

    public var backgroundColor: Color {
        headerBarPresentation.style.backgroundColor()
    }

    public var showAccountButton: Bool {
        rootConfiguration.showsAccountButton
    }

    public var deviceName: String {
        if let deviceName = rootConfiguration.deviceName {
            String(format: NSLocalizedString("Device name: %@", comment: ""), deviceName)
        } else {
            ""
        }
    }

    public var timeLeft: String {
        if let expiry = rootConfiguration.expiry {
            String(
                format: NSLocalizedString("Time left: %@", comment: ""),
                CustomDateComponentsFormatting.localizedString(
                    from: Date(),
                    to: expiry,
                    unitsStyle: .full
                ) ?? ""
            )
        } else {
            ""
        }
    }
}
