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
import Foundation
import MullvadREST
import MullvadSettings
import MullvadTypes

/// Type implementing access method proxy configuration testing.
public protocol ProxyConfigurationTesterProtocol: Sendable {
    /// Start testing proxy configuration.
    /// - Parameters:
    ///   - configuration: a proxy configuration.
    func start(configuration: PersistentAccessMethod) async throws

    /// Cancel testing proxy configuration.
    func cancel() async
}

/// A concrete implementation of an access method proxy configuration.
public actor ProxyConfigurationTester: ProxyConfigurationTesterProtocol {
    private let apiProxy: APIQuerying
    private var testingTask: Task<Result<Void, any Error>, Never>?

    public init(apiProxy: APIQuerying) {
        self.apiProxy = apiProxy
    }

    public func start(configuration: PersistentAccessMethod) async throws {
        testingTask?.cancel()

        let task = Task {
            await apiProxy.checkApiAvailability(
                retryStrategy: .noRetry,
                accessMethod: configuration
            )
        }

        testingTask = task

        let result = await task.value

        if task.isCancelled {
            throw CancellationError()
        }

        try result.get()
    }

    public func cancel() {
        testingTask?.cancel()
        testingTask = nil
    }
}
