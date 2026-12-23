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

public struct StaticButtonStyle: ButtonStyle {
    public init() {}

    public func makeBody(configuration: Configuration) -> some View {
        configuration.label
    }
}

public struct InactiveButtonStyle: ButtonStyle {
    public init() {}

    public let isInactive: Bool = true

    public func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .opacity(isInactive ? 0.4 : (configuration.isPressed ? 0.7 : 1.0))
    }
}

public struct DisabledButtonStyle: ButtonStyle {
    public init() {}

    @Environment(\.isEnabled) private var isEnabled

    public func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .foregroundStyle(Color.mullvadTextPrimary)
            .opacity(isEnabled ? 1.0 : 0.4)
    }
}
