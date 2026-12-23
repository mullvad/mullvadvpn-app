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

    public final class SimulatorTunnelProviderManager: NSObject, VPNTunnelProviderManagerProtocol, @unchecked Sendable {
        public static let tunnelsLock = NSRecursiveLock()
        nonisolated(unsafe) fileprivate static var tunnels = [SimulatorTunnelInfo]()

        private let lock = NSLock()
        private var tunnelInfo: SimulatorTunnelInfo
        private var identifier: String {
            lock.withLock {
                tunnelInfo.identifier
            }
        }

        public var isOnDemandEnabled: Bool {
            get {
                lock.withLock {
                    tunnelInfo.isOnDemandEnabled
                }
            }
            set {
                lock.withLock {
                    tunnelInfo.isOnDemandEnabled = newValue
                }
            }
        }

        public var onDemandRules: [NEOnDemandRule] {
            get {
                lock.withLock {
                    tunnelInfo.onDemandRules
                }
            }
            set {
                lock.withLock {
                    tunnelInfo.onDemandRules = newValue
                }
            }
        }

        public var isEnabled: Bool {
            get {
                lock.withLock {
                    tunnelInfo.isEnabled
                }
            }
            set {
                lock.withLock {
                    tunnelInfo.isEnabled = newValue
                }
            }
        }

        public var protocolConfiguration: NEVPNProtocol? {
            get {
                lock.withLock {
                    tunnelInfo.protocolConfiguration
                }
            }
            set {
                lock.withLock {
                    tunnelInfo.protocolConfiguration = newValue
                }
            }
        }

        public var localizedDescription: String? {
            get {
                lock.withLock {
                    return tunnelInfo.localizedDescription
                }
            }
            set {
                lock.withLock {
                    tunnelInfo.localizedDescription = newValue
                }
            }
        }

        public var connection: SimulatorVPNConnection {
            lock.withLock {
                tunnelInfo.connection
            }
        }

        public static func loadAllFromPreferences(
            completionHandler: (
                [SimulatorTunnelProviderManager]?,
                Error?
            ) -> Void
        ) {
            let tunnelProviders = Self.tunnelsLock.withLock {
                tunnels.map { tunnelInfo in
                    SimulatorTunnelProviderManager(tunnelInfo: tunnelInfo)
                }
            }
            completionHandler(tunnelProviders, nil)
        }

        public static func loadAllFromPreferences() async throws -> [SimulatorTunnelProviderManager] {
            tunnels.map { tunnelInfo in
                SimulatorTunnelProviderManager(tunnelInfo: tunnelInfo)
            }

        }

        public override required init() {
            tunnelInfo = SimulatorTunnelInfo()
            super.init()
        }

        private init(tunnelInfo: SimulatorTunnelInfo) {
            self.tunnelInfo = tunnelInfo
            super.init()
        }

        public func loadFromPreferences() async throws {
            try Self.tunnelsLock.withLock {
                if let savedTunnel = Self.tunnels.first(where: { $0.identifier == self.identifier }) {
                    tunnelInfo = savedTunnel
                } else {
                    throw NEVPNError(.configurationInvalid)
                }
            }
        }

        public func saveToPreferences() async throws {
            Self.tunnelsLock.withLock {
                if let index = Self.tunnels.firstIndex(where: { $0.identifier == self.identifier }) {
                    Self.tunnels[index] = tunnelInfo
                } else {
                    Self.tunnels.append(tunnelInfo)
                }
            }
        }

        public func removeFromPreferences() async throws {
            _ = try Self.tunnelsLock.withLock {
                if let index = Self.tunnels.firstIndex(where: { $0.identifier == self.identifier }) {
                    Self.tunnels.remove(at: index)
                } else {
                    throw NEVPNError(.configurationReadWriteFailed)
                }
            }
        }

        public override func isEqual(_ object: Any?) -> Bool {
            guard let other = object as? Self else { return false }
            return self.identifier == other.identifier
        }
    }

#endif
