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
import SwiftUI

public enum NavigationState {
    case loggedIn
    case loggedOut
}

public enum FullScreenCover: Identifiable {
    public var id: Self { self }
    case settings
    case account
}

@Observable
public final class Navigation {
    public var state: NavigationState = .loggedOut
    public var fullScreenCover: FullScreenCover?

    public init() {}

    public func logIn() {
        state = .loggedIn
    }

    public func logOut() {
        dismissFullScreenCover()
        state = .loggedOut
    }

    public func openAccount() {
        fullScreenCover = .account
    }

    public func openSettings() {
        fullScreenCover = .settings
    }

    public func dismissFullScreenCover() {
        fullScreenCover = nil
    }
}
