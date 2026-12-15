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
import MullvadSettings
import MullvadTypes

public struct SinglehopPicker: RelayPicking {
    public let logger = Logger(label: "SinglehopPicker")
    public let relays: REST.ServerRelaysResponse
    public let tunnelSettings: LatestTunnelSettings
    public let connectionAttemptCount: UInt

    public init(
        relays: REST.ServerRelaysResponse,
        tunnelSettings: LatestTunnelSettings,
        connectionAttemptCount: UInt,
    ) {
        self.relays = relays
        self.tunnelSettings = tunnelSettings
        self.connectionAttemptCount = connectionAttemptCount
    }

    public func pick() throws -> SelectedRelays {
        do {
            let exitConstraint = tunnelSettings.relayConstraints.exitLocations
            let exitFilter = tunnelSettings.relayConstraints.exitFilter
            let daitaIsEnabled = tunnelSettings.daita.isEnabled

            // Guarantee that the exit relay supports selected obfuscation.
            let obfuscationBypass = UnsupportedObfuscationProvider(
                relays: relays,
                bypassSettings: ObfuscationBypassSettings(
                    relayConstraint: exitConstraint,
                    filterConstraint: exitFilter,
                    daitaEnabled: daitaIsEnabled,
                    obfuscationState: tunnelSettings.wireGuardObfuscation.state,
                    ipVersion: tunnelSettings.ipVersion
                )
            )

            let obfuscation = try RelayObfuscator(
                relays: relays,
                tunnelSettings: tunnelSettings,
                connectionAttemptCount: connectionAttemptCount,
                obfuscationBypass: obfuscationBypass
            ).obfuscate()

            let exitCandidates = try RelaySelector.WireGuard.findCandidates(
                by: exitConstraint,
                in: relays,
                filterConstraint: exitFilter,
                daitaEnabled: daitaIsEnabled,
                obfuscation: obfuscation,
                ipVersion: tunnelSettings.ipVersion
            )

            let match = try findBestMatch(from: exitCandidates, obfuscation: obfuscation)

            return SelectedRelays(
                entry: nil,
                exit: match,
                retryAttempt: connectionAttemptCount
            )
        } catch let error as NoRelaysSatisfyingConstraintsError where shouldTriggerMultihop(reason: error.reason) {
            return try MultihopPicker(
                relays: relays,
                tunnelSettings: tunnelSettings,
                connectionAttemptCount: connectionAttemptCount
            ).pick()
        }
    }

    private func shouldTriggerMultihop(reason: NoRelaysSatisfyingConstraintsReason) -> Bool {
        guard tunnelSettings.automaticMultihopIsEnabled else { return false }

        return switch reason {
        case .noDaitaRelaysFound, .noObfuscatedRelaysFound, .noIPv6RelayFound:
            true
        case .filterConstraintNotMatching, .invalidPort, .entryEqualsExit,
            .multihopInvalidFlow, .noActiveRelaysFound, .relayConstraintNotMatching, .invalidObfuscationPort:
            false
        }
    }
}
