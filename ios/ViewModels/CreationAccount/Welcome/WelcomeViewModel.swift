// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import SwiftUI

@MainActor
public protocol WelcomeViewModelProtocol {
    var accountNumber: String { get }
    var deviceName: String { get }

    func startAccountUpdateTimer()
    func stopAccountUpdateTimer()
}

@Observable
public final class WelcomeViewModel: WelcomeViewModelProtocol {
    private var interactor: WelcomeInteractorProtocol
    public var accountNumber: String
    public var deviceName: String

    public var didAddMoreCredit: (() -> Void)?

    public init(interactor: WelcomeInteractorProtocol) {
        self.interactor = interactor

        self.accountNumber = interactor.accountNumber?.formattedAccountNumber ?? ""
        self.deviceName = interactor.deviceName?.capitalized ?? ""

        self.interactor.didUpdateDeviceState = { [weak self] in
            self?.accountNumber = $0.accountData?.number.formattedAccountNumber ?? ""
            self?.deviceName = $0.deviceData?.name.capitalized ?? ""
        }

        self.interactor.didAddMoreCredit = { [weak self] in
            self?.didAddMoreCredit?()
        }
    }

    public func startAccountUpdateTimer() {
        interactor.startAccountUpdateTimer()
    }

    public func stopAccountUpdateTimer() {
        interactor.stopAccountUpdateTimer()
    }
}

public final class WelcomeViewModelMock: WelcomeViewModelProtocol {
    public var accountNumber: String = "1234567890123456".formattedAccountNumber
    public var deviceName: String = "Tiny Giraffe"

    public init() {}

    public func startAccountUpdateTimer() {}
    public func stopAccountUpdateTimer() {}
}
