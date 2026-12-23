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
import PacketTunnelCore
import Services
import SwiftUI

public protocol ChipFeature: Identifiable {
    var id: FeatureType { get }
    var isEnabled: Bool { get }
    var name: String { get }
    var icon: Image? { get }
}

extension ChipFeature {
    public var icon: Image? { nil }
}

public enum FeatureType {
    case daita
    case multihop
    case quantumResistance
    case obfuscation
    case dns
    case ipOverrides
    case includeAllNetworks
    case localNetworkSharing
    case ipVersion
    #if NEVER_IN_PRODUCTION
        case wireGuard
    #endif

    /// Accessibility identifier of the chip representing this feature, where one is needed
    /// to tell the chip apart from its label.
    public var accessibilityId: AccessibilityIdentifier? {
        switch self {
        case .obfuscation:
            .obfuscationFeatureIndicator
        #if NEVER_IN_PRODUCTION
            case .wireGuard:
                nil
        #endif
        case .daita, .multihop, .quantumResistance, .dns, .ipOverrides, .includeAllNetworks, .localNetworkSharing,
            .ipVersion:
            nil
        }
    }
}

public struct DaitaFeature: ChipFeature {
    public let id: FeatureType = .daita
    let state: TunnelState
    let settings: LatestTunnelSettings

    public var isEnabled: Bool {
        state.isDaita ?? false
    }

    public var name: String {
        NSLocalizedString("DAITA", comment: "")
    }
}

public struct QuantumResistanceFeature: ChipFeature {
    public let id: FeatureType = .quantumResistance
    let state: TunnelState

    public var isEnabled: Bool {
        state.isPostQuantum ?? false
    }

    public var name: String {
        NSLocalizedString("Quantum resistance", comment: "")
    }
}

public struct MultihopFeature: ChipFeature {
    public let id: FeatureType = .multihop
    let state: TunnelState
    let settings: LatestTunnelSettings

    public var isEnabled: Bool {
        state.isMultihop
    }

    public var name: String {
        NSLocalizedString("Multihop", comment: "")
    }

    public var icon: Image? {
        settings.tunnelMultihopState.isWhenNeeded ? .mullvadIconMultihopWhenNeeded : nil
    }
}

public struct ObfuscationFeature: ChipFeature {
    public let id: FeatureType = .obfuscation
    let settings: LatestTunnelSettings
    let state: ObservedState

    /// The obfuscation method in use, or `nil` while it is still undetermined.
    ///
    /// The setting names the method up front unless it is `.automatic`, in which case the relay
    /// selector picks one per connection attempt and we have to wait for the tunnel to report it.
    private var method: WireGuardObfuscationState? {
        guard case .automatic = settings.wireGuardObfuscation.state else {
            return settings.wireGuardObfuscation.state
        }
        return state.connectionState.map { connectionState -> WireGuardObfuscationState in
            switch connectionState.obfuscationMethod {
            case .off:
                .off
            case .udpOverTcp:
                .udpOverTcp
            case .shadowsocks:
                .shadowsocks
            case .quic:
                .quic
            case .lwo:
                .lwo
            }
        }
    }

    public var isEnabled: Bool {
        method?.isEnabled ?? false
    }

    public var name: String {
        switch method {
        case .udpOverTcp, .on:
            NSLocalizedString("UDP-over-TCP", comment: "")
        case .shadowsocks:
            NSLocalizedString("Shadowsocks", comment: "")
        case .quic:
            NSLocalizedString("QUIC", comment: "")
        case .lwo:
            NSLocalizedString("LWO", comment: "")
        case .automatic, .off, nil:
            ""
        }
    }
}

public struct DNSFeature: ChipFeature {
    public let id: FeatureType = .dns
    let settings: LatestTunnelSettings

    public var isEnabled: Bool {
        settings.dnsSettings.enableCustomDNS || !settings.dnsSettings.blockingOptions.isEmpty
    }

    public var name: String {
        if !settings.dnsSettings.blockingOptions.isEmpty {
            NSLocalizedString("DNS content blockers", comment: "")
        } else {
            NSLocalizedString("Custom DNS", comment: "")
        }
    }
}

public struct IPOverrideFeature: ChipFeature {
    public let id: FeatureType = .ipOverrides
    let state: TunnelState

    public var isEnabled: Bool {
        guard let selectedRelays = state.relays else {
            return false
        }
        return (selectedRelays.entry?.isIPOverridden ?? false) || selectedRelays.exit.isIPOverridden
    }

    public var name: String {
        NSLocalizedString("Server IP override", comment: "")
    }
}

public struct IncludeAllNetworksFeature: ChipFeature {
    public let id: FeatureType = .includeAllNetworks
    let settings: LatestTunnelSettings

    public var isEnabled: Bool {
        let settings = IncludeAllNetworksSettings(
            includeAllNetworksState: settings.includeAllNetworks.includeAllNetworksState,
            localNetworkSharingState: settings.includeAllNetworks.localNetworkSharingState
        )

        return settings.includeAllNetworksIsEnabled
    }

    public var name: String {
        NSLocalizedString("Force all apps", comment: "")
    }
}

public struct LocalNetworkSharingFeature: ChipFeature {
    public let id: FeatureType = .localNetworkSharing
    let settings: LatestTunnelSettings

    public var isEnabled: Bool {
        let settings = IncludeAllNetworksSettings(
            includeAllNetworksState: settings.includeAllNetworks.includeAllNetworksState,
            localNetworkSharingState: settings.includeAllNetworks.localNetworkSharingState
        )

        return settings.localNetworkSharingIsEnabled
    }

    public var name: String {
        NSLocalizedString("Local network sharing", comment: "")
    }
}

public struct IPVersionFeature: ChipFeature {
    public let id: FeatureType = .ipVersion
    let state: TunnelState

    public var isEnabled: Bool {
        // Show IPv6 indicator when the ingress endpoint is using IPv6
        guard let endpoint = state.relays?.ingress.endpoint else { return false }
        if case .ipv6 = endpoint.socketAddress {
            return true
        }
        return false
    }

    public var name: String {
        NSLocalizedString("IPv6", comment: "")
    }
}

#if NEVER_IN_PRODUCTION
    public struct WireGuardFeature: ChipFeature {
        public let id: FeatureType = .wireGuard

        public var isEnabled: Bool {
            PacketTunnelDebugSettings.useWireGuard
        }

        public let name = "WireGuard"
    }
#endif
