// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import MullvadSettings
import MullvadTypes

public protocol ObfuscationProviding {
    func bypassUnsupportedObfuscation(_: RelayObfuscation) -> RelayObfuscation
}

public struct ObfuscationMethodSelector {
    public static var obfuscationOrder: [WireGuardObfuscationState] {
        [
            .off,
            .shadowsocks,
            .quic,
            .udpOverTcp,
            .lwo,
        ]
    }

    /// This retry logic used is explained at the following link:
    /// https://github.com/mullvad/mullvadvpn-app/blob/main/docs/relay-selector.md#default-constraints-for-tunnel-endpoints
    ///
    /// - Note: This method should never return `.automatic`.
    public static func obfuscationMethodBy(
        connectionAttemptCount: UInt,
        tunnelSettings: LatestTunnelSettings
    ) -> WireGuardObfuscationState {
        if tunnelSettings.wireGuardObfuscation.state == .automatic {
            let attemptIndex = Int(connectionAttemptCount) % obfuscationOrder.count
            return obfuscationOrder[attemptIndex]
        }
        return tunnelSettings.wireGuardObfuscation.state
    }
}

public struct ObfuscationBypassSettings {
    let relayConstraint: RelayConstraint<UserSelectedRelays>
    let filterConstraint: RelayConstraint<RelayFilter>
    let daitaEnabled: Bool
    let obfuscationState: WireGuardObfuscationState
    let ipVersion: IPVersion

    public init(
        relayConstraint: RelayConstraint<UserSelectedRelays>,
        filterConstraint: RelayConstraint<RelayFilter>,
        daitaEnabled: Bool,
        obfuscationState: WireGuardObfuscationState,
        ipVersion: IPVersion
    ) {
        self.relayConstraint = relayConstraint
        self.filterConstraint = filterConstraint
        self.daitaEnabled = daitaEnabled
        self.obfuscationState = obfuscationState
        self.ipVersion = ipVersion
    }
}

public struct UnsupportedObfuscationProvider: ObfuscationProviding {
    let relays: REST.ServerRelaysResponse
    let bypassSettings: ObfuscationBypassSettings

    public func bypassUnsupportedObfuscation(_ obfuscation: RelayObfuscation) -> RelayObfuscation {
        // Only ensure relay availability if obfuscation methods are automatically rotating. For manually
        // selected obfuscation method, no relays should lead to blocked state.
        guard bypassSettings.obfuscationState == .automatic else {
            return obfuscation
        }

        let fallbackObfuscation = RelayObfuscation(
            relays: relays,
            port: [.only(80), .only(443)].randomElement()!,
            method: .udpOverTcp
        )

        // Finding relay candidates means that the obfuscation method is viable,
        // otherwise return a backup one.
        return
            if let candidates = try? RelaySelector.WireGuard.findCandidates(
                by: bypassSettings.relayConstraint,
                in: relays,
                filterConstraint: bypassSettings.filterConstraint,
                daitaEnabled: bypassSettings.daitaEnabled,
                obfuscation: obfuscation,
                ipVersion: bypassSettings.ipVersion
            ), !candidates.isEmpty
        {
            obfuscation
        } else {
            fallbackObfuscation
        }
    }
}

public struct IdentityObfuscationProvider: ObfuscationProviding {
    public init() {}
    public func bypassUnsupportedObfuscation(_ obfuscation: RelayObfuscation) -> RelayObfuscation {
        obfuscation
    }
}
