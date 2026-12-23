// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import XCTest

@testable import MullvadMockData
@testable import MullvadREST
@testable import MullvadRustRuntime
@testable import MullvadSettings
@testable import MullvadTypes
@testable import Services

class TunnelManagerTests: XCTestCase {
    let store = InMemorySettingsStore<SettingNotFound>()
    lazy var settingsManager = SettingsManager(store: store)

    private let application: TunnelStore.BackgroundTaskProvidingObject = UIApplicationStub()
    private var tunnelObserver: TunnelObserver!

    var relayCacheTracker = RelayCacheTrackerStub()
    var accountProxy = AccountsProxyStub()
    var devicesProxy = DevicesProxyStub(
        deviceResult: .success(Device.mock(publicKey: WireGuard.PrivateKey().publicKey))
    )
    var apiProxy = APIProxyStub()
    var apiContext: ApiContext!

    override func setUp() async throws {
        let shadowsocksLoader = ShadowsocksLoader(
            cache: ShadowsocksConfigurationCacheStub(),
            relaySelector: ShadowsocksRelaySelectorStub(relays: .mock()),
            tunnelSettings: LatestTunnelSettings(),
            settingsUpdater: SettingsUpdater(listener: TunnelSettingsListener())
        )

        let opaqueAccessMethodSettingsWrapper = initAccessMethodSettingsWrapper(
            methods: AccessMethodRepositoryStub.stub.fetchAll()
        )

        apiContext = ApiContext(
            host: REST.defaultAPIHostname,
            address: REST.defaultAPIEndpoint.description,
            amIMullvadHostIpv4: "ipv4.\(REST.amIMullvadHostname)",
            amIMullvadHostIpv6: "ipv6.\(REST.amIMullvadHostname)",
            domain: REST.encryptedDNSHostname,
            domainFronting: REST.domainFronting,
            disableTls: false,
            sigsumTrustedKeys: nil,
            bridgeProvider: shadowsocksLoader,
            settingsProvider: opaqueAccessMethodSettingsWrapper,
            accessMethodChangeListeners: []
        )

        try settingsManager.writeSettings(LatestTunnelSettings())
    }

    override func tearDown() async throws {
        tunnelObserver = nil
        settingsManager.resetStore(policy: .all)
        SimulatorTunnelProvider.shared.delegate = nil
    }

    func testLogInStartsKeyRotations() async throws {
        accountProxy.createAccountResult = .success(NewAccountData.mockValue())

        let tunnelManager = await TunnelManager(
            backgroundTaskProvider: application,
            tunnelStore: TunnelStoreStub(backgroundTaskProvider: application),
            relayCacheTracker: relayCacheTracker,
            accountsProxy: accountProxy,
            devicesProxy: devicesProxy,
            apiProxy: apiProxy,
            relaySelector: RelaySelectorStub.nonFallible(),
            settingsManager: settingsManager
        )

        _ = try await tunnelManager.setNewAccount()
        let isRotatingAfterLogin = await tunnelManager.isRunningPeriodicPrivateKeyRotation
        XCTAssertEqual(isRotatingAfterLogin, true)
    }

    func testLogOutStopsKeyRotations() async throws {
        accountProxy.createAccountResult = .success(NewAccountData.mockValue())

        let tunnelManager = await TunnelManager(
            backgroundTaskProvider: application,
            tunnelStore: TunnelStoreStub(backgroundTaskProvider: application),
            relayCacheTracker: relayCacheTracker,
            accountsProxy: accountProxy,
            devicesProxy: devicesProxy,
            apiProxy: apiProxy,
            relaySelector: RelaySelectorStub.nonFallible(),
            settingsManager: settingsManager
        )
        _ = try await tunnelManager.setNewAccount()
        await tunnelManager.unsetAccount()
        let isRotatingAfterLogout = await tunnelManager.isRunningPeriodicPrivateKeyRotation
        XCTAssertEqual(isRotatingAfterLogout, false)
    }

    /// This test verifies tunnel gets out of `blockedState` after constraints are satisfied.
    func testExitBlockedStateAfterSatisfyingConstraints() async throws {
        let blockedExpectation = expectation(description: "Relay constraints aren't satisfied!")
        let connectedExpectation = expectation(description: "Connected!")

        accountProxy.createAccountResult = .success(NewAccountData.mockValue())

        let relaySelector = RelaySelectorStub { _ in
            try RelaySelectorStub.unsatisfied().selectRelays(
                tunnelSettings: LatestTunnelSettings(),
                connectionAttemptCount: 0
            )
        }

        let tunnelManager = await TunnelManager(
            backgroundTaskProvider: application,
            tunnelStore: TunnelStore(application: application),
            relayCacheTracker: relayCacheTracker,
            accountsProxy: accountProxy,
            devicesProxy: devicesProxy,
            apiProxy: apiProxy,
            relaySelector: relaySelector,
            settingsManager: settingsManager
        )

        let simulatorTunnelProviderHost = SimulatorTunnelProviderHost(
            relaySelector: relaySelector,
            apiTransportProvider: APITransportProvider(
                requestFactory: MullvadApiRequestFactory(
                    apiContext: apiContext,
                    encoder: REST.Coding.makeJSONEncoder()
                )
            ),
            settingsManager: settingsManager
        )
        SimulatorTunnelProvider.shared.delegate = simulatorTunnelProviderHost

        let tunnelObserver = TunnelBlockObserver(
            didUpdateTunnelStatus: { _, tunnelStatus in
                switch tunnelStatus.state {
                case let .error(blockedStateReason) where blockedStateReason == .noRelaysSatisfyingConstraints:
                    blockedExpectation.fulfill()
                    relaySelector.selectedRelaysResult = { connectionAttemptCount in
                        try RelaySelectorStub.nonFallible().selectRelays(
                            tunnelSettings: LatestTunnelSettings(),
                            connectionAttemptCount: connectionAttemptCount
                        )
                    }
                    tunnelManager.reconnectTunnel(selectNewRelay: true)

                case .connected:
                    connectedExpectation.fulfill()
                default:
                    return
                }
            }
        )

        self.tunnelObserver = tunnelObserver
        tunnelManager.addObserver(tunnelObserver)

        _ = try await tunnelManager.setNewAccount()

        XCTAssertTrue(tunnelManager.deviceState.isLoggedIn)

        tunnelManager.startTunnel()

        await fulfillment(
            of: [blockedExpectation, connectedExpectation],
            timeout: .UnitTest.timeout,
            enforceOrder: true
        )

        let disconnectExpectation = expectation(description: "Disconnected tunnel")
        tunnelManager.stopTunnel { _ in
            disconnectExpectation.fulfill()
        }
        await fulfillment(of: [disconnectExpectation], timeout: .UnitTest.timeout)
        tunnelManager.removeObserver(tunnelObserver)
    }

    /// This test verifies that a refresh tunnel status operation is scheduled whenever the tunnel is being restarted
    func testReconnectingTunnelRefreshesItsStatus() async throws {
        throw XCTSkip("TODO: Fix this flaky test or relieve it of its misery")

        accountProxy.createAccountResult = .success(NewAccountData.mockValue())

        let relaySelector = RelaySelectorStub { _ in
            try RelaySelectorStub.nonFallible().selectRelays(
                tunnelSettings: LatestTunnelSettings(),
                connectionAttemptCount: 0
            )
        }

        let tunnelManager = await TunnelManager(
            backgroundTaskProvider: application,
            tunnelStore: TunnelStore(application: application),
            relayCacheTracker: relayCacheTracker,
            accountsProxy: accountProxy,
            devicesProxy: devicesProxy,
            apiProxy: apiProxy,
            relaySelector: relaySelector,
            settingsManager: settingsManager
        )

        let simulatorTunnelProviderHost = SimulatorTunnelProviderHost(
            relaySelector: relaySelector,
            apiTransportProvider: APITransportProvider(
                requestFactory: MullvadApiRequestFactory(
                    apiContext: apiContext,
                    encoder: REST.Coding.makeJSONEncoder()
                )
            ),
            settingsManager: settingsManager
        )

        SimulatorTunnelProvider.shared.delegate = simulatorTunnelProviderHost

        _ = try await tunnelManager.setNewAccount()
        XCTAssertTrue(tunnelManager.deviceState.isLoggedIn)

        let connectedExpectation = expectation(description: "Connected")
        let reconnectingExpectation = expectation(description: "Reconnecting")
        let tunnelObserver = TunnelBlockObserver(
            didUpdateTunnelStatus: { manager, tunnelStatus in
                switch tunnelStatus.state {
                case .connected: connectedExpectation.fulfill()
                case .reconnecting:
                    manager.removeObserver(self.tunnelObserver)
                    reconnectingExpectation.fulfill()
                default: return
                }
            }
        )

        self.tunnelObserver = tunnelObserver
        tunnelManager.addObserver(tunnelObserver)
        tunnelManager.startTunnel()

        await fulfillment(of: [connectedExpectation])

        let reconnectMessageExpectation = expectation(description: "Did witness reconnect message")

        simulatorTunnelProviderHost.onHandleProviderMessage = { message in
            switch message {
            case .reconnectTunnel: reconnectMessageExpectation.fulfill()
            default: break
            }
        }

        tunnelManager.reconnectTunnel(selectNewRelay: false)
        await fulfillment(
            of: [reconnectMessageExpectation, reconnectingExpectation], enforceOrder: true
        )
    }

    /// This test verifies tunnel gets disconnected and reconnected on config reapply.
    func testReapplyingConfigDisconnectsAndReconnects() async throws {
        var connectedExpectation = expectation(description: "Connected!")
        let disconnectedExpectation = expectation(description: "Disconnected!")

        accountProxy.createAccountResult = .success(NewAccountData.mockValue())

        let relaySelector = RelaySelectorStub { _ in
            try RelaySelectorStub.nonFallible().selectRelays(
                tunnelSettings: LatestTunnelSettings(),
                connectionAttemptCount: 0
            )
        }

        let tunnelManager = await TunnelManager(
            backgroundTaskProvider: application,
            tunnelStore: TunnelStore(application: application),
            relayCacheTracker: relayCacheTracker,
            accountsProxy: accountProxy,
            devicesProxy: devicesProxy,
            apiProxy: apiProxy,
            relaySelector: relaySelector,
            settingsManager: settingsManager
        )

        let simulatorTunnelProviderHost = SimulatorTunnelProviderHost(
            relaySelector: relaySelector,
            apiTransportProvider: APITransportProvider(
                requestFactory: MullvadApiRequestFactory(
                    apiContext: apiContext,
                    encoder: REST.Coding.makeJSONEncoder()
                )
            ),
            settingsManager: settingsManager
        )
        SimulatorTunnelProvider.shared.delegate = simulatorTunnelProviderHost
        let tunnelObserver = TunnelBlockObserver(
            didUpdateTunnelStatus: { _, tunnelStatus in
                switch tunnelStatus.state {
                case .connected: connectedExpectation.fulfill()
                case .disconnected: disconnectedExpectation.fulfill()
                default: return
                }
            }
        )

        self.tunnelObserver = tunnelObserver
        tunnelManager.addObserver(tunnelObserver)

        _ = try await tunnelManager.setNewAccount()

        XCTAssertTrue(tunnelManager.deviceState.isLoggedIn)

        tunnelManager.startTunnel()
        await fulfillment(of: [connectedExpectation])

        connectedExpectation = expectation(description: "Connected!")
        await tunnelManager.reapplyTunnelConfiguration()
        await fulfillment(
            of: [disconnectedExpectation, connectedExpectation],
            timeout: .UnitTest.timeout,
            enforceOrder: true
        )

        let disconnectExpectation = expectation(description: "Disconnected tunnel")
        tunnelManager.stopTunnel { _ in
            disconnectExpectation.fulfill()
        }
        await fulfillment(of: [disconnectExpectation], timeout: .UnitTest.timeout)
        tunnelManager.removeObserver(tunnelObserver)
    }
}
