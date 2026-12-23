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
import ViewModels

public struct DoneToolbarItem: ToolbarContent {
    public var accessibilityIdentifier: AccessibilityIdentifier? = nil
    public var isDisabled: Bool = false
    public let onDone: () -> Void

    public init(
        accessibilityIdentifier: AccessibilityIdentifier? = nil,
        isDisabled: Bool = false,
        onDone: @escaping () -> Void
    ) {
        self.accessibilityIdentifier = accessibilityIdentifier
        self.isDisabled = isDisabled
        self.onDone = onDone
    }

    public var body: some ToolbarContent {
        ToolbarItem(placement: .confirmationAction) {
            Button(action: onDone) {
                Image(.iconTick)
                    .renderingMode(.template)
            }
            .disabled(isDisabled)
            .buttonStyle(DisabledButtonStyle())
            .accessibilityIdentifier(accessibilityIdentifier)
            .accessibilityLabel(Text("Done"))
            .accessibilityHint(Text("Completes the current action"))
        }
        .hideLiquidGlassEffect()
    }
}
