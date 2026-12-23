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
@preconcurrency import NetworkExtension

// Switch to stabs on simulator
#if targetEnvironment(simulator)
    public typealias TunnelProviderManagerType = SimulatorTunnelProviderManager
#else
    public typealias TunnelProviderManagerType = NETunnelProviderManager
#endif

public protocol TunnelStatusObserver: Sendable {
    func tunnel(_ tunnel: any TunnelProtocol, didReceiveStatus status: NEVPNStatus)
}

public protocol TunnelProtocol: Actor {
    associatedtype TunnelManagerProtocol: TunnelProviderManagerType

    var status: NEVPNStatus { get }
    var isOnDemandEnabled: Bool { get }
    var startDate: Date? { get }
    var backgroundTaskProvider: BackgroundTaskProviding { get }

    init(tunnelProvider: TunnelManagerProtocol, backgroundTaskProvider: BackgroundTaskProviding) async

    func addObserver(_ observer: any TunnelStatusObserver)
    func removeObserver(_ observer: any TunnelStatusObserver)
    func addBlockObserver(
        queue: DispatchQueue?,
        handler: @escaping (any TunnelProtocol, NEVPNStatus) -> Void
    ) -> TunnelStatusBlockObserver

    func logFormat() -> String

    func setIsOnDemandEnabled(_ newValue: Bool) async
    func saveToPreferences() async throws
    func removeFromPreferences() async throws

    func setConfiguration(_ configuration: TunnelConfiguration)
    func start(options: [String: NSObject]?) throws
    func stop()
    func sendProviderMessage(_ messageData: Data) async throws -> Data?

    func registerVPNNotifications()
    func unregisterVPNNotifications()
}

/// Tunnel wrapper class.
public actor Tunnel: TunnelProtocol {
    public typealias TunnelManagerProtocol = TunnelProviderManagerType

    /// Unique identifier assigned to instance at the time of creation.
    public let identifier = UUID()

    public var backgroundTaskProvider: BackgroundTaskProviding

    #if DEBUG
        /// System VPN configuration identifier.
        /// This property performs a private call to obtain system configuration ID so it does not
        /// guarantee to return anything, also it may not return anything for newly created tunnels.
        var systemIdentifier: UUID? {
            let configurationKey = "configuration"
            let identifierKey = "identifier"

            guard tunnelProvider.responds(to: NSSelectorFromString(configurationKey)),
                let config = tunnelProvider.value(forKey: configurationKey) as? NSObject,
                config.responds(to: NSSelectorFromString(identifierKey)),
                let identifier = config.value(forKey: identifierKey) as? UUID
            else {
                return nil
            }

            return identifier
        }
    #endif

    /// Tunnel start date.
    ///
    /// It's set to `distantPast` when the VPN connection was established prior to being observed
    /// by the class.
    public var startDate: Date? {
        _startDate
    }

    /// Tunnel connection status.
    public var status: NEVPNStatus {
        tunnelProvider.connection.status
    }

    public func setIsOnDemandEnabled(_ newValue: Bool) async {
        self.isOnDemandEnabled = newValue
    }

    /// Whether on-demand VPN is enabled.
    public var isOnDemandEnabled: Bool {
        get {
            tunnelProvider.isOnDemandEnabled
        }
        set {
            tunnelProvider.isOnDemandEnabled = newValue
        }
    }

    public func logFormat() -> String {
        var s = identifier.uuidString
        #if DEBUG
            if let configurationIdentifier = systemIdentifier?.uuidString {
                s += " (system profile ID: \(configurationIdentifier))"
            }
        #endif
        return s
    }

    private var observerList = ObserverList<any TunnelStatusObserver>()
    public var vpnNotificationsObserver: Task<Void, Never>?

    private var _startDate: Date?
    internal let tunnelProvider: TunnelProviderManagerType

    public init(tunnelProvider: TunnelProviderManagerType, backgroundTaskProvider: BackgroundTaskProviding) async {
        self.tunnelProvider = tunnelProvider
        self.backgroundTaskProvider = backgroundTaskProvider

        handleVPNStatus(tunnelProvider.connection.status)
    }

    public func start(options: [String: NSObject]?) throws {
        try tunnelProvider.connection.startVPNTunnel(options: options)
    }

    public func stop() {
        tunnelProvider.connection.stopVPNTunnel()
    }

    public func registerVPNNotifications() {
        let notifications = NotificationCenter.default.notifications(named: .NEVPNStatusDidChange)
            .compactMap({ notification in
                notification.object as? VPNConnectionProtocol
            })

        vpnNotificationsObserver = Task { [weak self] in
            for await connection in notifications {
                guard let self else { return }
                #if targetEnvironment(simulator)
                    guard connection == self.tunnelProvider.connection else {
                        continue
                    }
                #else
                    guard await connection == self.tunnelProvider.connection else {
                        continue
                    }
                #endif
                let status = connection.status
                await self.handleVPNStatus(status)
                await self.observerList.notify { observer in
                    observer.tunnel(self, didReceiveStatus: status)
                }
            }
        }
    }

    public func unregisterVPNNotifications() {
        vpnNotificationsObserver?.cancel()
        vpnNotificationsObserver = nil
    }

    public func sendProviderMessage(_ messageData: Data) async throws -> Data? {
        let session = tunnelProvider.connection as? VPNTunnelProviderSessionProtocol
        // Explicitly fail to send the message if the tunnel session is not up
        guard let session else {
            throw SendTunnelProviderMessageError.tunnelDown(.invalid)
        }

        return try await withCheckedThrowingContinuation { continuation in
            do {
                try session.sendProviderMessage(messageData) { reply in
                    continuation.resume(returning: reply)
                }
            } catch {
                continuation.resume(throwing: error)
            }
        }
    }

    public func setConfiguration(_ configuration: TunnelConfiguration) {
        configuration.apply(to: tunnelProvider)
    }

    public func saveToPreferences() async throws {
        try await tunnelProvider.saveToPreferences()
        // Refresh connection status after saving the tunnel preferences.
        // Basically it's only necessary to do for new instances of
        // `NETunnelProviderManager`, but we do that for the existing ones too
        // for simplicity as it has no side effects.
        try await tunnelProvider.loadFromPreferences()
    }

    public func removeFromPreferences() async throws {
        try await tunnelProvider.removeFromPreferences()
    }

    public func addBlockObserver(
        queue: DispatchQueue? = nil,
        handler: @escaping (any TunnelProtocol, NEVPNStatus) -> Void
    ) -> TunnelStatusBlockObserver {
        let observer = TunnelStatusBlockObserver(tunnel: self, queue: queue, handler: handler)

        addObserver(observer)

        return observer
    }

    public func addObserver(_ observer: any TunnelStatusObserver) {
        observerList.append(observer)
    }

    public func removeObserver(_ observer: any TunnelStatusObserver) {
        observerList.remove(observer)
    }

    private func handleVPNStatus(_ status: NEVPNStatus) {
        switch status {
        case .connecting:
            _startDate = Date()

        case .connected, .reasserting:
            if _startDate == nil {
                _startDate = .distantPast
            }

        case .disconnecting:
            break

        case .disconnected, .invalid:
            _startDate = nil

        @unknown default:
            break
        }
    }
}
