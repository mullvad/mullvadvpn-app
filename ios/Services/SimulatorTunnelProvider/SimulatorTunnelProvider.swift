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
import NetworkExtension

#if targetEnvironment(simulator)

    public class SimulatorTunnelProviderDelegate {
        public var connection: SimulatorVPNConnection?

        public var protocolConfiguration: NEVPNProtocol {
            connection?.protocolConfiguration ?? NEVPNProtocol()
        }

        public var reasserting: Bool {
            get {
                connection?.reasserting ?? false
            }
            set {
                connection?.reasserting = newValue
            }
        }

        public func startTunnel(options: [String: NSObject]?, completionHandler: @escaping @Sendable (Error?) -> Void) {
            completionHandler(nil)
        }

        public func stopTunnel(with reason: NEProviderStopReason, completionHandler: @escaping @Sendable () -> Void) {
            completionHandler()
        }

        public func handleAppMessage(_ messageData: Data, completionHandler: ((Data?) -> Void)?) {
            completionHandler?(nil)
        }
    }

    public final class SimulatorTunnelProvider: Sendable {
        public static let shared = SimulatorTunnelProvider()

        nonisolated(unsafe) public var delegate: SimulatorTunnelProviderDelegate?

        private init() {}

        public func handleAppMessage(_ messageData: Data, completionHandler: ((Data?) -> Void)? = nil) {
            guard let delegate else { return }
            delegate.handleAppMessage(messageData, completionHandler: completionHandler)
        }
    }

#endif
