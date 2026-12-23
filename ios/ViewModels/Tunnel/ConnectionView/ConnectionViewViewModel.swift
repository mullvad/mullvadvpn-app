// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import Combine
import Interactors
import MullvadREST
import MullvadSettings
import MullvadTypes
import Services
import SwiftUI

public class ConnectionViewViewModel: ObservableObject {
    public enum TunnelActionButton {
        case connect
        case disconnect
        case cancel
    }

    public enum TunnelAction {
        case connect
        case disconnect
        case cancel
        case reconnect
        case selectLocation
    }

    @Published public private(set) var tunnelStatus: TunnelStatus
    @Published public var outgoingConnectionInfo: OutgoingConnectionInfo
    @Published var showsActivityIndicator = false

    @Published public var relayConstraints: RelayConstraints
    let destinationDescriber: DestinationDescribing

    public var tunnelIsConnected: Bool {
        if case .connected = tunnelStatus.state {
            true
        } else {
            false
        }
    }

    var connectionName: String? {
        if case let .only(loc) = relayConstraints.exitLocations {
            return destinationDescriber.describe(loc)
        }
        return nil
    }

    public init(
        tunnelStatus: TunnelStatus,
        relayConstraints: RelayConstraints,
        relayCacheTracker: RelayCacheTrackerProviding,
        customListRepository: CustomListRepositoryProtocol
    ) {
        self.tunnelStatus = tunnelStatus
        self.relayConstraints = relayConstraints
        self.destinationDescriber = DestinationDescriber(
            relayCacheTracker: relayCacheTracker,
            customListRepository: customListRepository
        )
        self.outgoingConnectionInfo = OutgoingConnectionInfo(ipv4: nil, ipv6: nil)
    }

    public func update(tunnelStatus: TunnelStatus) {
        self.tunnelStatus = tunnelStatus
    }
}

extension ConnectionViewViewModel {
    public var showsConnectionDetails: Bool {
        switch tunnelStatus.state {
        case .connecting, .reconnecting, .negotiatingEphemeralPeer,
            .connected, .pendingReconnect:
            true
        case .disconnecting, .disconnected, .waitingForConnectivity, .error:
            false
        }
    }

    public var textColorForSecureLabel: UIColor {
        switch tunnelStatus.state {
        case .connecting, .reconnecting, .waitingForConnectivity(.noConnection), .negotiatingEphemeralPeer,
            .pendingReconnect, .disconnecting, .error(.offline):
            .white
        case .connected:
            .successColor
        case .disconnected, .waitingForConnectivity(.noNetwork), .error:
            .dangerColor
        }
    }

    public var disableButtons: Bool {
        if case .waitingForConnectivity(.noNetwork) = tunnelStatus.state {
            true
        } else {
            false
        }
    }

    public var localizedTitleForSecureLabel: LocalizedStringKey {
        switch tunnelStatus.state {
        case .connecting, .reconnecting, .negotiatingEphemeralPeer:
            LocalizedStringKey("CONNECTING...")
        case .connected:
            LocalizedStringKey("CONNECTED")
        case .disconnecting(.nothing):
            LocalizedStringKey("DISCONNECTING...")
        case .disconnecting(.reconnect), .pendingReconnect:
            LocalizedStringKey("RECONNECTING")
        case .disconnected:
            LocalizedStringKey("DISCONNECTED")
        case .waitingForConnectivity(.noConnection), .error:
            LocalizedStringKey("BLOCKED CONNECTION")
        case .waitingForConnectivity(.noNetwork):
            LocalizedStringKey("NO NETWORK")
        }
    }

    public var accessibilityIdForSecureLabel: AccessibilityIdentifier {
        switch tunnelStatus.state {
        case .connected:
            .connectionStatusConnectedLabel
        case .connecting:
            .connectionStatusConnectingLabel
        default:
            .connectionStatusNotConnectedLabel
        }
    }

    public var localizedAccessibilityLabelForSecureLabel: LocalizedStringKey {
        let localizedLocations = { (tunnelInfo: SelectedRelays) in
            let country = NSLocalizedString(tunnelInfo.exit.location.country, comment: "")
            let city = NSLocalizedString(tunnelInfo.exit.location.city, comment: "")
            return "\(city), \(country)"
        }

        switch tunnelStatus.state {
        case .disconnected, .waitingForConnectivity, .disconnecting, .pendingReconnect, .error:
            return localizedTitleForSecureLabel
        case let .connected(tunnelInfo, _, _):
            let location = localizedLocations(tunnelInfo)
            return LocalizedStringKey("Connected to \(location)")
        case let .connecting(tunnelInfo, _, _):
            if let tunnelInfo {
                let location = localizedLocations(tunnelInfo)
                return LocalizedStringKey("Connecting to \(location)")
            } else {
                return localizedTitleForSecureLabel
            }
        case let .reconnecting(tunnelInfo, _, _), let .negotiatingEphemeralPeer(tunnelInfo, _, _, _):
            let location = localizedLocations(tunnelInfo)
            return LocalizedStringKey("Reconnecting to \(location)")
        }
    }

    public var localizedTitleForSelectLocationButton: LocalizedStringKey {
        switch tunnelStatus.state {
        case .disconnecting, .pendingReconnect, .disconnected, .waitingForConnectivity(.noNetwork):
            if let connectionName {
                return "\(connectionName)"
            }

            return "Select location"
        case .connecting, .connected, .reconnecting, .waitingForConnectivity(.noConnection),
            .negotiatingEphemeralPeer, .error:
            return "Switch location"
        }
    }

    public var actionButton: TunnelActionButton {
        switch tunnelStatus.state {
        case .disconnected, .disconnecting(.nothing), .waitingForConnectivity(.noNetwork):
            .connect
        case .connecting, .pendingReconnect, .disconnecting(.reconnect), .waitingForConnectivity(.noConnection),
            .negotiatingEphemeralPeer:
            .cancel
        case .connected, .reconnecting, .error:
            .disconnect
        }
    }

    public var titleForCountryAndCity: LocalizedStringKey? {
        guard let tunnelRelays = tunnelStatus.state.relays else {
            return nil
        }

        let country = NSLocalizedString(tunnelRelays.exit.location.country, comment: "")
        let city = NSLocalizedString(tunnelRelays.exit.location.city, comment: "")

        return LocalizedStringKey("\(country), \(city)")
    }

    public var titleForServer: LocalizedStringKey? {
        guard let tunnelRelays = tunnelStatus.state.relays else {
            return nil
        }

        let exitName = tunnelRelays.exit.hostname
        let entryName = tunnelRelays.entry?.hostname

        return if let entryName {
            LocalizedStringKey("\(exitName) via \(entryName)")
        } else {
            "\(exitName)"
        }
    }

    public var accessibilityLabelForServer: String? {
        guard let tunnelRelays = tunnelStatus.state.relays else {
            return nil
        }

        let exitName = tunnelRelays.exit.hostname
        if let entryName = tunnelRelays.entry?.hostname {
            return String(
                format: NSLocalizedString("Server hostnames: %@ via %@", comment: ""),
                exitName,
                entryName
            )
        } else {
            return String(
                format: NSLocalizedString("Server hostname: %@", comment: ""),
                exitName
            )
        }
    }

    public var inAddress: String? {
        guard let tunnelRelays = tunnelStatus.state.relays else {
            return nil
        }

        let observedTunnelState = tunnelStatus.observedState

        var portAndTransport = ""
        if let connectionState = observedTunnelState.connectionState {
            let inPort = connectionState.remotePort
            let protocolLayer = connectionState.transportLayer.name
            portAndTransport = ":\(inPort) \(protocolLayer)"
        }

        guard
            let address = tunnelRelays.entry?.endpoint.socketAddress.ip
                ?? tunnelStatus.state.relays?.exit.endpoint.socketAddress.ip
        else {
            return nil
        }

        return "\(address)\(portAndTransport)"
    }

    public var outAddressIpv4: String? {
        guard
            let ipv4 = outgoingConnectionInfo.ipv4,
            let address = ipv4.exitIP ? ipv4.ip : nil
        else {
            return nil
        }

        return "\(address)"
    }

    public var outAddressIpv6: String? {
        guard
            let ipv6 = outgoingConnectionInfo.ipv6,
            let address = ipv6.exitIP ? ipv6.ip : nil
        else {
            return nil
        }

        return "\(address)"
    }
}
