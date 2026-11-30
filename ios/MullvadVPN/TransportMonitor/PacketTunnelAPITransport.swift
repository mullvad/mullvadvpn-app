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

final class PacketTunnelAPITransport: Sendable, APITransportProtocol {
    nonisolated(unsafe) private var cancellable: Cancellable?
    let cancellationHandlerLock = NSLock()

    var name: String {
        "packet-tunnel-transport"
    }

    let tunnel: any TunnelProtocol

    init(tunnel: any TunnelProtocol) {
        self.tunnel = tunnel
    }

    public func sendRequest(_ request: APIRequest) async throws -> ProxyAPIResponse {
        try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                /// Guarantee that `continuation` cannot be `resumed` if `onCancel` runs concurrently
                /// If the lock is acquired here, `onCancel` cannot acquire it when running concurrently
                /// If the lock fails to acquire, this will exit immediately because the `Task` is cancelled
                if cancellationHandlerLock.try() {
                    guard !Task.isCancelled else {
                        continuation.resume(throwing: CancellationError())
                        return
                    }

                    let proxyRequest = ProxyAPIRequest(
                        id: UUID(),
                        request: request
                    )

                    Task {
                        cancellable = await tunnel.sendAPIRequest(proxyRequest) { result in
                            /// `cancellationHandlerLock` is not held anymore here, `continuation` is safe to resume
                            switch result {
                            case let .success(reply):
                                continuation.resume(returning: reply)

                            case let .failure(error):
                                continuation.resume(throwing: error)
                            }
                        }
                    }
                    cancellationHandlerLock.unlock()
                }
            }
        } onCancel: {
            cancellationHandlerLock.withLock {
                cancellable?.cancel()
                cancellable = nil
            }
        }
    }

    func sendRequest(
        _ request: APIRequest,
        completion: @escaping @Sendable (ProxyAPIResponse) -> Void
    ) -> Cancellable {
        let proxyRequest = ProxyAPIRequest(
            id: UUID(),
            request: request
        )

        var apiRequestCancelHandler: Cancellable?
        let cancellableTask = Task {
            await withTaskCancellationHandler {
                apiRequestCancelHandler = await tunnel.sendAPIRequest(proxyRequest) { proxyRequestResult in
                    switch proxyRequestResult {
                    case let .success(reply):
                        completion(reply)
                    case let .failure(error):
                        let error = error.isOperationCancellationError ? URLError(.cancelled) : error
                        completion(
                            ProxyAPIResponse(
                                data: nil,
                                error: APIError(
                                    statusCode: 0,
                                    errorDescription: error.localizedDescription,
                                    serverResponseCode: nil
                                )))
                    }
                }
            } onCancel: {
                cancellationHandlerLock.withLock {
                    cancellable?.cancel()
                    cancellable = nil
                    apiRequestCancelHandler?.cancel()
                }
            }
        }.cancellable

        cancellationHandlerLock.withLock {
            cancellable = cancellableTask
        }
        return cancellableTask

    }
}
