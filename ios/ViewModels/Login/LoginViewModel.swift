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
import MullvadLogging
import MullvadSettings
import MullvadTypes
import Services
import SwiftUI

@MainActor
@Observable public class LoginViewModel {
    public enum State {
        case `default`
        case authenticating(Action)
        case failure(Action, Error)
        case success(Action)
    }

    public enum Action: Equatable {
        case login(String)
        case createAccount
    }

    public var accountNumber: String = "" {
        willSet {
            switch loginState {
            case .failure, .authenticating:
                if accountNumber != newValue {
                    loginState = .default
                }
            case .default, .success:
                break
            }
        }
    }

    public var storedAccountNumber: [String] = [] {
        didSet {
            if storedAccountNumber.isEmpty {
                interactor.removeLastUsedAccount()
            }
        }
    }

    public var loginState: State
    public var showAccessMethodInvalidView: Bool = false

    public var didFinishLogin: ((Action, Error?) -> Void)?
    public var navigateToAccessMethods: (() -> Void)?

    private let logger = Logger(label: "LoginViewController")
    private let minimumAccountTokenLength = 11
    private let interactor: LoginInteractor

    private var nonTokenizedAccountNumber: String {
        accountNumber.replacingOccurrences(of: " ", with: "")
    }

    public init(
        interactor: LoginInteractor,
        loginState: State = .default
    ) {
        self.interactor = interactor
        self.loginState = loginState

        let lastUsedAccount = interactor.getLastUsedAccount()
        let parsedLastUsedAccount = lastUsedAccount?.split(every: 4).joined(separator: " ")
        if let parsedLastUsedAccount {
            storedAccountNumber = [parsedLastUsedAccount]
        }
    }

    public func login() {
        let accountNumber = nonTokenizedAccountNumber
        loginState = .authenticating(.login(accountNumber))

        Task {
            do {
                async let minimumDelay: Void = Task.sleep(for: .seconds(1.5))
                async let login: Void = interactor.setAccount(accountNumber: accountNumber)
                _ = try await (minimumDelay, login)

                loginState = .success(.login(accountNumber))
                didFinishLogin?(.login(accountNumber), nil)
            } catch {
                loginState = .failure(.login(accountNumber), error)
                didFinishLogin?(.login(accountNumber), error)
            }
        }
    }

    public func createAccount() {
        loginState = .authenticating(.createAccount)

        Task {
            do {
                async let minimumDelay: Void = Task.sleep(for: .seconds(1.5))
                async let createAccount: String = interactor.createAccount()
                let (_, accountNumber) = try await (minimumDelay, createAccount)

                self.accountNumber = accountNumber

                loginState = .success(.createAccount)
                didFinishLogin?(.createAccount, nil)
            } catch {
                loginState = .failure(.createAccount, error)
                didFinishLogin?(.createAccount, error)
            }
        }
    }

    private var satisfiesMinimumTokenLengthRequirement: Bool {
        nonTokenizedAccountNumber.count >= minimumAccountTokenLength
    }
}

// MARK: Computed state

extension LoginViewModel {
    public var showButtons: Bool {
        return switch loginState {
        case .default, .failure:
            true
        case .authenticating, .success:
            false
        }
    }

    public var enableLoginButton: Bool {
        return switch loginState {
        case .default, .failure:
            satisfiesMinimumTokenLengthRequirement
        case .authenticating, .success:
            false
        }
    }

    public var textFieldIsDisabled: Bool {
        switch loginState {
        case .authenticating, .success:
            true
        case .default, .failure:
            false
        }
    }

    public var textFieldBorderStyle: BorderStyle {
        switch loginState {
        case .failure:
            .error
        case .success:
            .normal
        case .authenticating:
            .none
        case .default:
            .focused
        }
    }
}
