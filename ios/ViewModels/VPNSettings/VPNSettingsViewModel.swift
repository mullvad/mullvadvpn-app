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
import UIKit

@Observable
public class ObservableVPNSettings: @unchecked Sendable {
    public var tunnelSettings: LatestTunnelSettings

    public init(tunnelSettings: LatestTunnelSettings = LatestTunnelSettings()) {
        self.tunnelSettings = tunnelSettings
    }
}

public enum CustomDNSPrecondition {
    /// Custom DNS can be enabled
    case satisfied

    /// Custom DNS cannot be enabled as it would conflict with other settings.
    case conflictsWithOtherSettings

    /// No valid DNS server entries.
    case emptyDNSDomains

    /// Returns localized description explaining how to enable Custom DNS.
    public func localizedDescription(isEditing: Bool) -> String? {
        attributedLocalizedDescription(
            isEditing: isEditing,
            preferredFont: UIFont.systemFont(ofSize: UIFont.systemFontSize)
        )?.string
    }

    /// Returns attributed localized description explaining how to enable Custom DNS.
    public func attributedLocalizedDescription(
        isEditing: Bool,
        preferredFont: UIFont
    ) -> NSAttributedString? {
        switch self {
        case .satisfied:
            return nil

        case .emptyDNSDomains:
            if isEditing {
                return NSAttributedString(
                    string: NSLocalizedString(
                        "To enable this setting, add at least one server.",
                        comment: ""
                    ),
                    attributes: [.font: preferredFont]
                )
            } else {
                return NSAttributedString(
                    markdownString: NSLocalizedString(
                        "Tap **Edit** to add at least one DNS server.",
                        comment: ""
                    ),
                    options: MarkdownStylingOptions(font: preferredFont)
                )
            }

        case .conflictsWithOtherSettings:
            return NSAttributedString(
                string: String(
                    format: NSLocalizedString(
                        "Disable all \"%@\" above to activate this setting.",
                        comment: ""
                    ), NSLocalizedString("DNS content blockers", comment: "")),
                attributes: [.font: preferredFont]
            )
        }
    }
}

public struct DNSServerEntry: Equatable, Hashable {
    public var identifier = UUID()
    public var address: String

    public init(identifier: UUID = UUID(), address: String) {
        self.identifier = identifier
        self.address = address
    }
}

public struct VPNSettingsViewModel: Equatable {
    public private(set) var blockAll: Bool
    public private(set) var blockAdvertising: Bool
    public private(set) var blockTracking: Bool
    public private(set) var blockMalware: Bool
    public private(set) var blockAdultContent: Bool
    public private(set) var blockGambling: Bool
    public private(set) var blockSocialMedia: Bool
    private(set) var enableCustomDNS: Bool
    private(set) var wireGuardPort: UInt16?
    public var customDNSDomains: [DNSServerEntry]
    public var availableWireGuardPortRanges: [[UInt16]] = []
    var obfuscationSettingsAreValid: ((WireGuardObfuscationSettings) -> Bool)?

    private(set) var obfuscationState: WireGuardObfuscationState
    private(set) var obfuscationUpdOverTcpPort: WireGuardObfuscationUdpOverTcpPort
    private(set) var obfuscationShadowsocksPort: WireGuardObfuscationShadowsocksPort
    private(set) var obfuscationLwoPort: WireGuardObfuscationLwoPort

    private(set) var quantumResistance: TunnelQuantumResistance
    private(set) var multihopState: MultihopState
    private(set) var ipVersion: IPVersion
    private(set) var includeAllNetworks: IncludeAllNetworksSettings

    static let defaultWireGuardPorts: [UInt16] = [51820, 53]

    private var contentBlockers: [Bool] {
        [
            blockAdvertising,
            blockTracking,
            blockMalware,
            blockAdultContent,
            blockGambling,
            blockSocialMedia,
        ]
    }

    public var enabledBlockersCount: Int {
        contentBlockers.filter { $0 }.count
    }

    public var allBlockersEnabled: Bool {
        enabledBlockersCount == contentBlockers.count
    }

    public mutating func setBlockAll(_ newValue: Bool) {
        blockAll = newValue
        blockAdvertising = newValue
        blockTracking = newValue
        blockMalware = newValue
        blockAdultContent = newValue
        blockGambling = newValue
        blockSocialMedia = newValue
        enableCustomDNS = false
    }

    public mutating func setBlockAdvertising(_ newValue: Bool) {
        blockAdvertising = newValue
        blockAll = allBlockersEnabled
        enableCustomDNS = false
    }

    public mutating func setBlockTracking(_ newValue: Bool) {
        blockTracking = newValue
        blockAll = allBlockersEnabled
        enableCustomDNS = false
    }

    public mutating func setBlockMalware(_ newValue: Bool) {
        blockMalware = newValue
        blockAll = allBlockersEnabled
        enableCustomDNS = false
    }

    public mutating func setBlockAdultContent(_ newValue: Bool) {
        blockAdultContent = newValue
        blockAll = allBlockersEnabled
        enableCustomDNS = false
    }

    public mutating func setBlockGambling(_ newValue: Bool) {
        blockGambling = newValue
        blockAll = allBlockersEnabled
        enableCustomDNS = false
    }

    public mutating func setBlockSocialMedia(_ newValue: Bool) {
        blockSocialMedia = newValue
        blockAll = allBlockersEnabled
        enableCustomDNS = false
    }

    public mutating func setEnableCustomDNS(_ newValue: Bool) {
        enableCustomDNS = newValue
    }

    mutating func setWireGuardPort(_ newValue: UInt16?) {
        wireGuardPort = newValue
    }

    mutating func setWireGuardObfuscationState(_ newState: WireGuardObfuscationState) {
        obfuscationState = newState
    }

    mutating func setWireGuardObfuscationShadowsockPort(_ newPort: WireGuardObfuscationShadowsocksPort) {
        obfuscationShadowsocksPort = newPort
    }

    mutating func setWireGuardObfuscationUdpOverTcpPort(_ newPort: WireGuardObfuscationUdpOverTcpPort) {
        obfuscationUpdOverTcpPort = newPort
    }

    mutating func setWireGuardObfuscationLwoPort(_ newPort: WireGuardObfuscationLwoPort) {
        obfuscationLwoPort = newPort
    }

    mutating func setQuantumResistance(_ newState: TunnelQuantumResistance) {
        quantumResistance = newState
    }

    mutating func setIPVersion(_ newVersion: IPVersion) {
        ipVersion = newVersion
    }

    mutating func setMultihop(_ newState: MultihopState) {
        multihopState = newState
    }

    mutating func setIncludeAllNetworks(_ newState: Bool) {
        includeAllNetworks.includeAllNetworksState = newState ? .on : .off
    }

    mutating func setLocalNetworkSharing(_ newState: Bool) {
        includeAllNetworks.localNetworkSharingState = newState ? .on : .off
    }

    /// Precondition for enabling Custom DNS.
    public var customDNSPrecondition: CustomDNSPrecondition {
        if blockAdvertising || blockTracking || blockMalware || blockAdultContent || blockGambling || blockSocialMedia {
            return .conflictsWithOtherSettings
        } else {
            let hasValidDNSDomains = customDNSDomains.contains { entry in
                AnyIPAddress(entry.address) != nil
            }

            if hasValidDNSDomains {
                return .satisfied
            } else {
                return .emptyDNSDomains
            }
        }
    }

    /// Effective state of the custom DNS setting.
    public var effectiveEnableCustomDNS: Bool {
        customDNSPrecondition == .satisfied && enableCustomDNS
    }

    var customWireGuardPort: UInt16? {
        wireGuardPort.flatMap { port in
            Self.defaultWireGuardPorts.contains(port) ? nil : port
        }
    }

    public init(from tunnelSettings: LatestTunnelSettings = LatestTunnelSettings()) {
        let dnsSettings = tunnelSettings.dnsSettings

        blockAdvertising = dnsSettings.blockingOptions.contains(.blockAdvertising)
        blockTracking = dnsSettings.blockingOptions.contains(.blockTracking)
        blockMalware = dnsSettings.blockingOptions.contains(.blockMalware)
        blockAdultContent = dnsSettings.blockingOptions.contains(.blockAdultContent)
        blockGambling = dnsSettings.blockingOptions.contains(.blockGambling)
        blockSocialMedia = dnsSettings.blockingOptions.contains(.blockSocialMedia)
        blockAll =
            blockAdvertising
            && blockTracking
            && blockMalware
            && blockAdultContent
            && blockGambling
            && blockSocialMedia

        enableCustomDNS = dnsSettings.enableCustomDNS
        customDNSDomains = dnsSettings.customDNSDomains.map { ipAddress in
            DNSServerEntry(identifier: UUID(), address: "\(ipAddress)")
        }
        wireGuardPort = tunnelSettings.relayConstraints.port.value

        obfuscationState = tunnelSettings.wireGuardObfuscation.state
        obfuscationUpdOverTcpPort = tunnelSettings.wireGuardObfuscation.udpOverTcpPort
        obfuscationShadowsocksPort = tunnelSettings.wireGuardObfuscation.shadowsocksPort
        obfuscationLwoPort = tunnelSettings.wireGuardObfuscation.lwoPort

        quantumResistance = tunnelSettings.tunnelQuantumResistance
        multihopState = tunnelSettings.tunnelMultihopState
        ipVersion = tunnelSettings.ipVersion

        includeAllNetworks = tunnelSettings.includeAllNetworks
    }

    /// Produce merged view model, keeping entry `identifier` for matching DNS entries and
    /// retaining available Wireguard port ranges.
    public func merged(_ other: VPNSettingsViewModel) -> VPNSettingsViewModel {
        var mergedViewModel = other
        mergedViewModel.customDNSDomains = merge(customDNSDomains, with: other.customDNSDomains)
        mergedViewModel.availableWireGuardPortRanges = availableWireGuardPortRanges

        return mergedViewModel
    }

    /// Sanitize custom DNS entries.
    public mutating func sanitizeCustomDNSEntries() {
        // Sanitize DNS domains, drop invalid entries.
        customDNSDomains = customDNSDomains.compactMap { entry in
            if let canonicalAddress = AnyIPAddress(entry.address) {
                var newEntry = entry
                newEntry.address = "\(canonicalAddress)"
                return newEntry
            } else {
                return nil
            }
        }

        // Toggle off custom DNS when no domains specified.
        if customDNSDomains.isEmpty {
            enableCustomDNS = false
        }
    }

    public func dnsEntry(entryIdentifier: UUID) -> DNSServerEntry? {
        customDNSDomains.first { entry in
            entry.identifier == entryIdentifier
        }
    }

    /// Returns an index of entry in `customDNSDomains`, otherwise `nil`.
    public func indexOfDNSEntry(entryIdentifier: UUID) -> Int? {
        customDNSDomains.firstIndex { entry in
            entry.identifier == entryIdentifier
        }
    }

    /// Update the address for the DNS entry with the given UUID.
    public mutating func updateDNSEntry(entryIdentifier: UUID, newAddress: String) {
        guard let index = indexOfDNSEntry(entryIdentifier: entryIdentifier) else { return }

        var entry = customDNSDomains[index]
        entry.address = newAddress
        customDNSDomains[index] = entry
    }

    /// Converts view model into `DNSSettings`.
    public func asDNSSettings() -> DNSSettings {
        var blockingOptions = DNSBlockingOptions()
        if blockAdvertising {
            blockingOptions.insert(.blockAdvertising)
        }

        if blockTracking {
            blockingOptions.insert(.blockTracking)
        }

        if blockMalware {
            blockingOptions.insert(.blockMalware)
        }

        if blockAdultContent {
            blockingOptions.insert(.blockAdultContent)
        }

        if blockGambling {
            blockingOptions.insert(.blockGambling)
        }

        if blockSocialMedia {
            blockingOptions.insert(.blockSocialMedia)
        }

        var dnsSettings = DNSSettings()
        dnsSettings.blockingOptions = blockingOptions
        dnsSettings.enableCustomDNS = enableCustomDNS
        dnsSettings.customDNSDomains = customDNSDomains.compactMap { entry in
            AnyIPAddress(entry.address)
        }
        return dnsSettings
    }

    /// Returns true if the given string is empty or a valid IP address.
    public func isDNSDomainUserInputValid(_ string: String) -> Bool {
        string.isEmpty || AnyIPAddress(string) != nil
    }

    /// Returns true if the given port is in within the supported ranges.
    func isPortWithinValidWireGuardRanges(_ port: UInt16) -> Bool {
        availableWireGuardPortRanges.contains { range in
            if let minPort = range.first, let maxPort = range.last {
                return (minPort...maxPort).contains(port)
            }

            return false
        }
    }

    public static func == (lhs: VPNSettingsViewModel, rhs: VPNSettingsViewModel) -> Bool {
        lhs.blockAll == rhs.blockAll
            && lhs.blockAdvertising == rhs.blockAdvertising
            && lhs.blockTracking == rhs.blockTracking
            && lhs.blockMalware == rhs.blockMalware
            && lhs.blockAdultContent == rhs.blockAdultContent
            && lhs.blockGambling == rhs.blockGambling
            && lhs.blockSocialMedia == rhs.blockSocialMedia
            && lhs.enableCustomDNS == rhs.enableCustomDNS
            && lhs.wireGuardPort == rhs.wireGuardPort
            && lhs.customDNSDomains == rhs.customDNSDomains
            && lhs.availableWireGuardPortRanges == rhs.availableWireGuardPortRanges
            && lhs.obfuscationState == rhs.obfuscationState
            && lhs.obfuscationUpdOverTcpPort == rhs.obfuscationUpdOverTcpPort
            && lhs.obfuscationShadowsocksPort == rhs.obfuscationShadowsocksPort
            && lhs.obfuscationLwoPort == rhs.obfuscationLwoPort
            && lhs.quantumResistance == rhs.quantumResistance
            && lhs.multihopState == rhs.multihopState
            && lhs.ipVersion == rhs.ipVersion
            && lhs.includeAllNetworks == rhs.includeAllNetworks
    }

    /// Replaces all old domains with new, keeping only those that share the same id and updating their content.
    private func merge(_ oldDomains: [DNSServerEntry], with newDomains: [DNSServerEntry]) -> [DNSServerEntry] {
        var oldDomains = oldDomains

        return newDomains.map { otherEntry in
            let sameEntryIndex = oldDomains.firstIndex { entry in
                entry.address == otherEntry.address
            }

            if let sameEntryIndex {
                let sourceEntry = oldDomains[sameEntryIndex]

                oldDomains.remove(at: sameEntryIndex)

                return sourceEntry
            } else {
                return otherEntry
            }
        }
    }
}
