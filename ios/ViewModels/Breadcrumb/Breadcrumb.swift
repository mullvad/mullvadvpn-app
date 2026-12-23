// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import SwiftUI
import UIKit

public enum Breadcrumb: Hashable, Sendable {
    case warning(SettingsNavigationRoute)
    case error(SettingsNavigationRoute)

    var navigationRoute: SettingsNavigationRoute {
        switch self {
        case .warning(let route), .error(let route):
            route
        }
    }

    public var icon: UIImage {
        switch self {
        case .warning:
            .stateIssue
        case .error:
            .stateOffline
        }
    }

    public var image: Image {
        switch self {
        case .warning:
            .mullvadIconStateIssue
        case .error:
            .mullvadIconStateOffline
        }
    }

    public var settingsImage: Image {
        switch self {
        case .warning:
            .mullvadIconSettingsWarning
        case .error:
            .mullvadIconSettingsError
        }
    }
}

extension Set where Element == Breadcrumb {
    public var mostSevere: Breadcrumb? {
        first { if case .error = $0 { true } else { false } }
            ?? first { if case .warning = $0 { true } else { false } }
    }
}
