// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import UIKit

extension CGSize {
    // Function to deduct insets from CGSize
    public func deducting(insets: NSDirectionalEdgeInsets) -> CGSize {
        let newWidth = width - (insets.leading + insets.trailing)
        let newHeight = height - (insets.top + insets.bottom)
        return CGSize(width: newWidth, height: newHeight)
    }
}
