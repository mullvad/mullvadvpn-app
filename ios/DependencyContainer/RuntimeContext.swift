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

/// A condition under which `.on(_:)` swaps in a different implementation.
///
/// Usage:
///
///     extension RuntimeContext {
///         static let preview = RuntimeContext("preview") {
///             ProcessInfo.processInfo.environment["XCODE_RUNNING_FOR_PREVIEWS"] == "1"
///         }
///     }
///
/// The condition is checked whenever the recipe property is read, i.e. on every resolve.
/// Instances already cached (`singleton`, live `shared`) are not rebuilt when it changes.
/// When several `.on(...)` contexts are active, the last one in the chain wins.
public struct RuntimeContext: Sendable {
    private let condition: @Sendable () -> Bool

    public init(isActive condition: @escaping @Sendable () -> Bool) {
        self.condition = condition
    }

    public var isActive: Bool { condition() }
}
