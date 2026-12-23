//
//  LoginViewModelProviding.swift
//  Interactors
//
//  Copyright © 2026 Mullvad VPN AB. All rights reserved.
//

import MullvadSettings
import Services

public protocol LoginViewModelProviding {
    func setExistingAccount(accountNumber: String) async throws -> StoredAccountData
    func setNewAccount() async throws -> StoredAccountData
}

extension TunnelManager: LoginViewModelProviding {}
