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
import MullvadLogging
import Observation

public enum LoggingInState: Sendable, Equatable {
    public static func == (lhs: LoggingInState, rhs: LoggingInState) -> Bool {
        switch (lhs, rhs) {
        case (.initial, .initial): true
        case (.authenticating, .authenticating): true
        case (.success, .success): true
        case (let .failure(lhsError), let .failure(rhsError)): lhsError.description == rhsError.description
        default: false
        }
    }

    case initial
    case authenticating
    case success
    case failure(Error)
}

public protocol LoggingIn {
    var state: LoggingInState { get set }
    func loginWith(_: String) async
    func createAccount() async
}

@Observable
public final class LoginViewModelStub: LoggingIn {
    public var state: LoggingInState = .`initial`

    public init() {}

    public func loginWith(_: String) async {
        state = .authenticating
        try? await Task.sleep(for: .milliseconds(200))
        state = .success
    }

    public func createAccount() async {
        state = .authenticating
        try? await Task.sleep(for: .milliseconds(200))
        state = .failure(POSIXError(.ENOSR))
    }
}
