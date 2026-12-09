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
public protocol ProxyConfigurationTesterProtocol {
    /// Start testing proxy configuration.
    /// - Parameters:
    ///   - configuration: a proxy configuration.
    ///   - completion: a completion handler that receives `nil` upon success, otherwise the underlying error.
    func start(configuration: PersistentAccessMethod, completion: @escaping @Sendable (Error?) -> Void)

    /// Cancel testing proxy configuration.
    func cancel()
}

/// A concrete implementation of an access method proxy configuration.
public class ProxyConfigurationTester: ProxyConfigurationTesterProtocol {
    private var cancellable: MullvadTypes.Cancellable?
    private let apiProxy: APIQuerying

    public init(apiProxy: APIQuerying) {
        self.apiProxy = apiProxy
    }

    public func start(configuration: PersistentAccessMethod, completion: @escaping @Sendable (Error?) -> Void) {
        cancellable = apiProxy.checkApiAvailability(retryStrategy: .noRetry, accessMethod: configuration) { success in
            switch success {
            case .success: completion(nil)
            case let .failure(error): completion(error)
            }
        }
    }

    public func cancel() {
        cancellable?.cancel()
        cancellable = nil
    }
}
