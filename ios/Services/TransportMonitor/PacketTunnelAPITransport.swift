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
import Operations
import PacketTunnelCore

public actor PacketTunnelAPITransport: APITransportProtocol {
    public let name: String
    public let tunnel: any TunnelProtocol

    public init(name: String, tunnel: any TunnelProtocol) {
        self.name = name
        self.tunnel = tunnel
    }

    public nonisolated func sendRequest(
        _ request: APIRequest, completion: @escaping @Sendable (ProxyAPIResponse) -> Void
    )
        throws -> any Cancellable
    {
        let task = Task {
            let proxyRequest = ProxyAPIRequest(id: UUID(), request: request)
            do {
                let reply = try await tunnel.sendAPIRequest(proxyRequest)
                completion(reply)
            } catch {
                completion(
                    ProxyAPIResponse(
                        data: nil,
                        error: APIError(
                            statusCode: 0, errorDescription: error.logFormatError(), serverResponseCode: nil)))
            }
        }
        return task.cancellable
    }

    public func sendRequest(_ request: APIRequest) async throws -> ProxyAPIResponse {
        let proxyRequest = ProxyAPIRequest(id: UUID(), request: request)
        return try await tunnel.sendAPIRequest(proxyRequest)
    }
}
