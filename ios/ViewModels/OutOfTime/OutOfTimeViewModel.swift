// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import Interactors
import SwiftUI

public protocol OutOfTimeViewModelProtocol {
    var isConnected: Bool { get }
    var disconnectButtonIsEnabled: Bool { get }
    func disconnect()
    func startAccountPolling()
    func stopAccountPolling()
}

@Observable public final class OutOfTimeViewModel: OutOfTimeViewModelProtocol {
    private let interactor: OutOfTimeInteractor

    public var isConnected: Bool = false
    public var disconnectButtonIsEnabled: Bool = true

    public var didAddMoreCredit: (() -> Void)?
    public var didReceiveTunnelStatus: (() -> Void)?

    public init(interactor: OutOfTimeInteractor) {
        self.interactor = interactor
        isConnected = interactor.tunnelStatus.state.isSecured

        interactor.didReceiveTunnelStatus { [weak self] in
            self?.isConnected = $0.state.isSecured
            self?.didReceiveTunnelStatus?()
        }

        interactor.didAddMoreCredit = { [weak self] in
            self?.didAddMoreCredit?()
        }
    }

    public func disconnect() {
        disconnectButtonIsEnabled = false
        interactor.stopTunnel()
    }

    public func startAccountPolling() {
        interactor.startAccountUpdateTimer()
    }

    public func stopAccountPolling() {
        interactor.startAccountUpdateTimer()
    }
}

public final class OutOfTimeViewModelMock: OutOfTimeViewModelProtocol {
    public let isConnected: Bool
    public let disconnectButtonIsEnabled: Bool

    public var didAddMoreCredit: (() -> Void)?

    public init(isConnected: Bool, disconnectButtonIsEnabled: Bool) {
        self.isConnected = isConnected
        self.disconnectButtonIsEnabled = disconnectButtonIsEnabled
    }

    public func disconnect() {}
    public func startAccountPolling() {}
    public func stopAccountPolling() {}
}
