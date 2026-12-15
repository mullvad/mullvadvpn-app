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
import MullvadTypes
import Network

/// Error returned when there is an endpoint but its public key is invalid.
public struct PublicKeyError: LocalizedError {
    let endpoint: SelectedEndpoint

    public var errorDescription: String? {
        "Public key is invalid, endpoint: \(endpoint)"
    }
}

/// Struct building tunnel adapter configuration.
public struct ConfigurationBuilder {
    var privateKey: WireGuard.PrivateKey
    var interfaceAddresses: [IPAddressRange]
    var dns: SelectedDNSServers?
    var endpoint: SelectedEndpoint?
    var allowedIPs: [IPAddressRange]
    var preSharedKey: WireGuard.PreSharedKey?
    var pingableGateway: IPv4Address

    public init(
        privateKey: WireGuard.PrivateKey,
        interfaceAddresses: [IPAddressRange],
        dns: SelectedDNSServers? = nil,
        endpoint: SelectedEndpoint? = nil,
        allowedIPs: [IPAddressRange],
        preSharedKey: WireGuard.PreSharedKey? = nil,
        pingableGateway: IPv4Address
    ) {
        self.privateKey = privateKey
        self.interfaceAddresses = interfaceAddresses
        self.dns = dns
        self.endpoint = endpoint
        self.allowedIPs = allowedIPs
        self.preSharedKey = preSharedKey
        self.pingableGateway = pingableGateway
    }

    public func makeConfiguration() throws -> TunnelAdapterConfiguration {
        return TunnelAdapterConfiguration(
            privateKey: privateKey,
            interfaceAddresses: interfaceAddresses,
            dns: dnsServers,
            peer: try peer,
            allowedIPs: allowedIPs,
            pingableGateway: pingableGateway
        )
    }

    private var peer: TunnelPeer? {
        get throws {
            guard let endpoint else { return nil }

            guard let publicKey = WireGuard.PublicKey(rawValue: endpoint.publicKey) else {
                throw PublicKeyError(endpoint: endpoint)
            }

            // Socket address is already resolved (IPv4 or IPv6) during relay selection
            let endpointAddress: AnyIPEndpoint =
                switch endpoint.socketAddress {
                case let .ipv4(ipv4): .ipv4(ipv4)
                case let .ipv6(ipv6): .ipv6(ipv6)
                case let .preferIpv4(ipv4, _): .ipv4(ipv4)
                case let .preferIpv6(ipv6, _): .ipv6(ipv6)
                }
            return TunnelPeer(
                endpoint: endpointAddress,
                publicKey: publicKey,
                preSharedKey: preSharedKey
            )
        }
    }

    private var dnsServers: [IPAddress] {
        guard let dns else { return [] }

        switch dns {
        case let .blocking(dnsAddress):
            return [dnsAddress]
        case let .custom(customDNSAddresses):
            return customDNSAddresses
        case .gateway:
            guard let endpoint else { return [] }
            return [endpoint.ipv4Gateway, endpoint.ipv6Gateway]
        }
    }
}
