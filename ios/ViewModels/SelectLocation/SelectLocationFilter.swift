import MullvadSettings
import MullvadTypes
import SwiftUI

public enum SelectLocationFilter: Hashable {
    case daita
    case obfuscation(WireGuardObfuscationState)
    case ipv6
    case owned
    case rented
    case provider(Int)

    public var isRemovable: Bool {
        switch self {
        case .daita, .obfuscation, .ipv6:
            false
        case .provider, .owned, .rented:
            true
        }
    }

    public var isOverriddenByAutomaticLocation: Bool {
        switch self {
        case .daita, .obfuscation, .ipv6:
            false
        case .provider, .owned, .rented:
            true
        }
    }

    public func labelText(style: LabelStyle) -> LocalizedStringKey {
        switch self {
        case .daita:
            switch style {
            case .general: "Setting: \("DAITA")"
            case .specific: "DAITA"
            }
        case .obfuscation(let obfuscationType):
            switch style {
            case .general: "Setting: \("Obfuscation")"
            case .specific: LocalizedStringKey(obfuscationType.description)
            }
        case .ipv6:
            switch style {
            case .general: "Setting: \("IPv6")"
            case .specific: "IPv6"
            }
        case .owned:
            "Owned"
        case .rented:
            "Rented"
        case .provider(let count):
            "Providers: \(count)"
        }
    }

    public var accessibilityIdentifier: AccessibilityIdentifier? {
        switch self {
        case .daita:
            .daitaFilterPill
        case .obfuscation:
            .obfuscationFilterPill
        case .ipv6:
            .ipv6FilterPill
        case .owned, .rented, .provider:
            .selectLocationFilterPill
        }
    }

    static func getActiveFilters(_ settings: LatestTunnelSettings) -> (
        [SelectLocationFilter],
        [SelectLocationFilter]
    ) {
        let isMultihop = !settings.tunnelMultihopState.isNever

        var activeEntryFilter = [SelectLocationFilter]()
        if isMultihop {
            add(relayFilter: settings.relayConstraints.entryFilter, to: &activeEntryFilter)
        }

        var activeExitFilter = [SelectLocationFilter]()
        add(relayFilter: settings.relayConstraints.exitFilter, to: &activeExitFilter)

        if settings.daita.isEnabled {
            if isMultihop {
                activeEntryFilter.append(.daita)
            } else {
                activeExitFilter.append(.daita)
            }
        }

        let obfuscationState: WireGuardObfuscationState = settings.wireGuardObfuscation.state
        let isObfuscation = obfuscationState.affectsRelaySelection
        if isObfuscation {
            if isMultihop {
                activeEntryFilter.append(.obfuscation(obfuscationState))
            } else {
                activeExitFilter.append(.obfuscation(obfuscationState))
            }
        }

        // Show IPv6 filter when IPv6 is selected AND obfuscation (shadowsocks/quic) is active
        // because regular entry IPv6 addresses don't work with these obfuscation methods
        if settings.ipVersion.isIPv6 && isObfuscation {
            if isMultihop {
                activeEntryFilter.append(.ipv6)
            } else {
                activeExitFilter.append(.ipv6)
            }
        }

        return (activeEntryFilter, activeExitFilter)
    }

    private static func add(
        relayFilter: RelayConstraint<RelayFilter>,
        to locationFilter: inout [SelectLocationFilter]
    ) {
        if let relayFilter = relayFilter.value {
            switch relayFilter.ownership {
            case .any:
                break
            case .owned:
                locationFilter.append(.owned)
            case .rented:
                locationFilter.append(.rented)
            }
            if let provider = relayFilter.providers.value {
                locationFilter.append(.provider(provider.count))
            }
        }
    }
}

extension SelectLocationFilter {
    public enum LabelStyle {
        case general
        case specific
    }
}

private extension WireGuardObfuscationState {
    /// This flag affects whether the "Setting: Obfuscation" pill is shown when selecting a location
    var affectsRelaySelection: Bool {
        switch self {
        case .shadowsocks, .quic, .lwo:
            true
        case .udpOverTcp, .automatic, .off, .on:
            false
        }
    }
}
