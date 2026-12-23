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

public struct MultihopPicker: RelayPicking {
    public let logger = Logger(label: "MultihopPicker")
    public let relays: REST.ServerRelaysResponse
    public let tunnelSettings: LatestTunnelSettings
    public let connectionAttemptCount: UInt

    public init(relays: REST.ServerRelaysResponse, tunnelSettings: LatestTunnelSettings, connectionAttemptCount: UInt) {
        self.relays = relays
        self.tunnelSettings = tunnelSettings
        self.connectionAttemptCount = connectionAttemptCount
    }

    public func pick() throws -> SelectedRelays {
        let constraints = tunnelSettings.relayConstraints
        let entryConstraint = tunnelSettings.automaticMultihopIsEnabled ? .any : constraints.entryLocations
        let entryFilter = tunnelSettings.automaticMultihopIsEnabled ? .any : constraints.entryFilter
        let daitaIsEnabled = tunnelSettings.daita.isEnabled

        // Guarantee that the entry relay supports selected obfuscation.
        let obfuscationBypass = UnsupportedObfuscationProvider(
            relays: relays,
            bypassSettings: ObfuscationBypassSettings(
                relayConstraint: entryConstraint,
                filterConstraint: entryFilter,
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

        let entryCandidates = try RelaySelector.WireGuard.findCandidates(
            by: entryConstraint,
            in: relays,
            filterConstraint: entryFilter,
            daitaEnabled: daitaIsEnabled,
            obfuscation: obfuscation,
            ipVersion: tunnelSettings.ipVersion
        )

        let exitCandidates = try RelaySelector.WireGuard.findCandidates(
            by: constraints.exitLocations,
            in: relays,
            filterConstraint: constraints.exitFilter,
            daitaEnabled: false,
            obfuscation: nil,
            ipVersion: .automatic(.preferIPv4)
        )

        /*
         Relay selection is prioritised in the following order:
         1. Both entry and exit constraints match only a single relay. Both relays are selected.
         2. Entry constraint matches only a single relay and the other multiple relays. The single relay
            is selected and excluded from the list of multiple relays.
         3. Exit constraint matches multiple relays and the other a single relay. The single relay
            is selected and excluded from the list of multiple relays.
         4. Both entry and exit constraints match multiple relays. Exit relay is picked first and then
            excluded from the list of entry relays.
         */
        let decisionFlow = OneToOne(
            next: OneToMany(
                next: ManyToOne(
                    next: ManyToMany(
                        next: nil,
                        relayPicker: self
                    ),
                    relayPicker: self
                ),
                relayPicker: self
            ),
            relayPicker: self
        )

        return try decisionFlow.pick(
            entryCandidates: entryCandidates,
            exitCandidates: exitCandidates,
            obfuscation: obfuscation,
            selectNearbyLocation: tunnelSettings.automaticMultihopIsEnabled
        )
    }

    func exclude(
        relay: SelectedRelay,
        from candidates: [RelayWithLocation<REST.ServerRelay>],
        closeTo location: Location? = nil,
        obfuscation: RelayObfuscation?,
        forceV4Address: Bool = false,
    ) throws -> SelectedRelay {
        let filteredCandidates = candidates.filter { relayWithLocation in
            relayWithLocation.relay.hostname != relay.hostname
        }

        return try findBestMatch(
            from: filteredCandidates,
            closeTo: location,
            obfuscation: obfuscation,
            forceV4Address: forceV4Address,
        )
    }
}
