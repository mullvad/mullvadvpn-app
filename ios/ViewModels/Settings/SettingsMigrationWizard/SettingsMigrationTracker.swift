// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import MullvadLogging
import MullvadREST
import MullvadSettings
import MullvadTypes

public struct SettingsRule<Output: Sendable, ActionKind: Sendable>: Sendable {
    public let name: String
    let condition: @Sendable (LatestTunnelSettings) -> Bool

    let transform:
        @Sendable (
            inout LatestTunnelSettings
        ) -> MigrationResult<Output, ActionKind>
}

public enum SettingsUpdate: Sendable {
    case none
    case automatic
    case directOnlyRemoved
    case uniqueFilter
    case updatedMultiHop
}

public struct Change: @unchecked Sendable {
    public let path: SettingsUpdate
    public var before: Any? = nil
    public var after: Any? = nil

    public init(path: SettingsUpdate, before: Any? = nil, after: Any? = nil) {
        self.path = path
        self.before = before
        self.after = after
    }
}

public struct SuggestedAction<ActionKind: Sendable>: Sendable {
    public let kind: ActionKind
    public let action: (@Sendable (inout LatestTunnelSettings) -> Void)?
}

public struct MigrationResult<Output: Sendable, ActionKind: Sendable>: Sendable {
    public let changes: [Change]
    public var action: SuggestedAction<ActionKind>? = nil
}

enum MigrationError: Error {
    case noMatchingRule
}

public struct SettingsMigrationTracker<Output: Sendable, ActionKind: Sendable>: Sendable {
    let logger = Logger(label: "SettingsMigrationTracker")
    let rules: [SettingsRule<Output, ActionKind>]
    public func run(
        input: inout LatestTunnelSettings
    ) throws -> MigrationResult<Output, ActionKind> {

        for rule in rules {
            if rule.condition(input) {
                logger.debug("\(rule.name) is matching")
                return rule.transform(&input)
            }
        }

        throw MigrationError.noMatchingRule
    }
}
