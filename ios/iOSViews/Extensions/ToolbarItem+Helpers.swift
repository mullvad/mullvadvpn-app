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

extension ToolbarContent {
    public func hideLiquidGlassEffect() -> HiddenLiquidGlassToolbarContent<Self> {
        HiddenLiquidGlassToolbarContent(content: self)
    }
}

/// Wraps toolbar content so that the `if #available` branch below stays inside this module.
/// Returning the result builder's opaque type directly from a public function makes optimized
/// client modules reference SwiftUI's unexported `buildLimitedAvailability` opaque type
/// descriptor, which fails to link.
public struct HiddenLiquidGlassToolbarContent<Content: ToolbarContent>: ToolbarContent {
    let content: Content

    public var body: some ToolbarContent {
        if #available(iOS 26.0, *) {
            content.sharedBackgroundVisibility(.hidden)
        } else {
            content
        }
    }
}
