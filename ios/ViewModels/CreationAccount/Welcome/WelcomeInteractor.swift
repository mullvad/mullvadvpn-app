// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import MullvadLogging
import MullvadSettings
import Services

public protocol WelcomeInteractorProtocol {
    var accountNumber: String? { get }
    var deviceName: String? { get }
    var didAddMoreCredit: (() -> Void)? { get set }
    var didUpdateDeviceState: ((DeviceState) -> Void)? { get set }

    func startAccountUpdateTimer()
    func stopAccountUpdateTimer()
}

public final class WelcomeInteractor: WelcomeInteractorProtocol, @unchecked Sendable {
    private let tunnelManager: TunnelManager
    private var tunnelObserver: TunnelObserver?
    private let accountDataPoller: AccountDataPoller
    private let logger = Logger(label: "\(WelcomeInteractor.self)")

    public var didAddMoreCredit: (() -> Void)?
    public var didUpdateDeviceState: ((DeviceState) -> Void)?

    public var accountNumber: String? {
        tunnelManager.deviceState.accountData?.number
    }

    public var deviceName: String? {
        tunnelManager.deviceState.deviceData?.name
    }

    public init(tunnelManager: TunnelManager) {
        self.tunnelManager = tunnelManager
        accountDataPoller = AccountDataPoller(logger: logger, tunnelManager: tunnelManager)

        let tunnelObserver =
            TunnelBlockObserver(didUpdateDeviceState: { [weak self] _, deviceState, previousDeviceState in
                self?.didUpdateDeviceState?(deviceState)

                let previouslyInactive = previousDeviceState.accountData?.isExpired == true
                let currentlyActive = deviceState.accountData?.isExpired == false
                if previouslyInactive && currentlyActive {
                    self?.didAddMoreCredit?()
                }
            })

        tunnelManager.addObserver(tunnelObserver)
        self.tunnelObserver = tunnelObserver
    }

    public func startAccountUpdateTimer() {
        accountDataPoller.startAccountUpdateTimer()
    }

    public func stopAccountUpdateTimer() {
        accountDataPoller.stopAccountUpdateTimer()
    }
}

public class MockWelcomeInteractor: WelcomeInteractorProtocol {
    public var accountNumber: String?
    public var deviceName: String?
    public var didAddMoreCredit: (() -> Void)?
    public var didUpdateDeviceState: ((MullvadSettings.DeviceState) -> Void)?

    public init() {}

    public func startAccountUpdateTimer() {}
    public func stopAccountUpdateTimer() {}
}
