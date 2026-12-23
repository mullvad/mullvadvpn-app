// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

#if targetEnvironment(simulator)

    import Foundation
    import NetworkExtension

    public final class SimulatorTunnelProviderSession: SimulatorVPNConnection, VPNTunnelProviderSessionProtocol,
        @unchecked Sendable
    {
        public func sendProviderMessage(_ messageData: Data, responseHandler: ((Data?) -> Void)?) throws {
            SimulatorTunnelProvider.shared.handleAppMessage(
                messageData,
                completionHandler: responseHandler
            )
        }
    }

    /// A mock struct for tunnel configuration and connection
    public struct SimulatorTunnelInfo {
        /// A unique identifier for the configuration
        public var identifier = UUID().uuidString

        /// An associated VPN connection.
        /// Intentionally initialized with a `SimulatorTunnelProviderSession` subclass which
        /// implements the necessary protocol
        public var connection: SimulatorVPNConnection = SimulatorTunnelProviderSession()

        /// Whether configuration is enabled
        public var isEnabled = false

        /// Whether on-demand VPN is enabled
        public var isOnDemandEnabled = false

        /// On-demand VPN rules
        public var onDemandRules = [NEOnDemandRule]()

        /// Protocol configuration
        public var protocolConfiguration: NEVPNProtocol? {
            didSet {
                connection.protocolConfiguration = protocolConfiguration ?? NEVPNProtocol()
            }
        }

        /// Tunnel description
        public var localizedDescription: String?

        /// Designated initializer
        public init() {}
    }

#endif
