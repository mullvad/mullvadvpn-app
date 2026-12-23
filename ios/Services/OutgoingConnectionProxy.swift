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
import MullvadREST
import MullvadRustRuntime
import MullvadTypes
import Network

public typealias IPV4ConnectionData = OutgoingConnectionData<IPv4Address>
public typealias IPV6ConnectionData = OutgoingConnectionData<IPv6Address>

public protocol OutgoingConnectionHandling {
    func getIPV6(retryStrategy: REST.RetryStrategy) async throws -> IPV6ConnectionData
    func getIPV4(retryStrategy: REST.RetryStrategy) async throws -> IPV4ConnectionData
}

public struct OutgoingConnectionData<T: Codable & IPAddress & Sendable>: Codable, Equatable, Sendable {
    public let ip: T
    public let exitIP: Bool

    public init(ip: T, exitIP: Bool) {
        self.ip = ip
        self.exitIP = exitIP
    }

    enum CodingKeys: String, CodingKey {
        case ip
        case exitIP = "mullvad_exit_ip"
    }

    public static func == (lhs: Self, rhs: Self) -> Bool {
        lhs.ip.rawValue == rhs.ip.rawValue && lhs.exitIP == rhs.exitIP
    }
}

public final class OutgoingConnectionProxy: OutgoingConnectionHandling {
    let apiContext: ApiContext

    public init(apiContext: ApiContext) {
        self.apiContext = apiContext
    }

    public func getIPV6(retryStrategy: REST.RetryStrategy) async throws -> IPV6ConnectionData {
        let data = try await apiContext.amIMullvad(
            ipv6: true,
            retryStrategy: retryStrategy.toRustStrategy())
        guard case let .ipv6(ipv6) = data.ip else {
            throw APIError(statusCode: 0, errorDescription: "getting ipv6 address failed", serverResponseCode: nil)
        }
        return IPV6ConnectionData(ip: ipv6, exitIP: data.mullvadExitIp)
    }

    public func getIPV4(retryStrategy: REST.RetryStrategy) async throws -> IPV4ConnectionData {
        let data = try await apiContext.amIMullvad(
            ipv6: false,
            retryStrategy: retryStrategy.toRustStrategy())
        guard case let .ipv4(ipv4) = data.ip else {
            throw APIError(statusCode: 0, errorDescription: "getting ipv4 address failed", serverResponseCode: nil)
        }
        return IPV4ConnectionData(ip: ipv4, exitIP: data.mullvadExitIp)
    }
}
