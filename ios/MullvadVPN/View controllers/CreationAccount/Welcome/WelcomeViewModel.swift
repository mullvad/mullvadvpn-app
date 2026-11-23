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
protocol WelcomeViewModelProtocol {
    var accountNumber: String { get }
    var deviceName: String { get }

    func startAccountUpdateTimer()
    func stopAccountUpdateTimer()
}

@Observable
final class WelcomeViewModel: WelcomeViewModelProtocol {
    private var interactor: WelcomeInteractorProtocol
    var accountNumber: String
    var deviceName: String

    var didAddMoreCredit: (() -> Void)?

    init(interactor: WelcomeInteractorProtocol) {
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

    func startAccountUpdateTimer() {
        interactor.startAccountUpdateTimer()
    }

    func stopAccountUpdateTimer() {
        interactor.stopAccountUpdateTimer()
    }
}

final class WelcomeViewModelMock: WelcomeViewModelProtocol {
    var accountNumber: String = "1234567890123456".formattedAccountNumber
    var deviceName: String = "Tiny Giraffe"

    init() {}

    func startAccountUpdateTimer() {}
    func stopAccountUpdateTimer() {}
}
