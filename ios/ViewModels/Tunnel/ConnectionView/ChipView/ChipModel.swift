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

public struct ChipModel: Identifiable {
    public var id: FeatureType
    public let name: String
    public var icon: Image? = nil

    public init(id: FeatureType, name: String, icon: Image? = nil) {
        self.id = id
        self.name = name
        self.icon = icon
    }
}
