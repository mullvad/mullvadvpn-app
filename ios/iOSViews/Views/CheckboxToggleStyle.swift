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

public struct CheckboxToggleStyle: ToggleStyle {
    public init(
        accessibilityId: AccessibilityIdentifier?
    ) {
        self.accessibilityId = accessibilityId
    }

    public let accessibilityId: AccessibilityIdentifier?

    public func makeBody(configuration: Configuration) -> some View {
        Button(
            action: {
                configuration.isOn.toggle()
            },
            label: {
                HStack {
                    configuration.isOn
                        ? Image.mullvadIconCheckboxSelected
                        : Image.mullvadIconCheckboxUnselected
                }
            }
        )
        .buttonStyle(PlainButtonStyle())
    }
}
