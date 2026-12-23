// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import MullvadTypes
import Services
import StoreKit
import SwiftUI

@MainActor
public protocol AccountViewModelProtocol: AnyObject {
    var deviceName: String { get }
    var accountNumber: String { get }
    var isOutOfTime: Bool { get }
    var paidUntil: Date { get }
    var onFinish: ((AccountDismissReason) -> Void)? { get }
    func deleteAccount() async throws
    func logout() async
    func factoryReset() async
    #if NEVER_IN_PRODUCTION
        func invalidateWireguardKey() async
        func toggleWireGuard() async
    #endif
}

extension AccountViewModelProtocol {
    public var paidUntilString: String {
        DateFormatter.localizedString(
            from: paidUntil,
            dateStyle: .medium,
            timeStyle: .short
        )
    }
}

@Observable
public class AccountViewModel: AccountViewModelProtocol {
    public var deviceName: String

    public var accountNumber: String

    public var isOutOfTime: Bool

    public var paidUntil: Date

    public let onFinish: ((AccountDismissReason) -> Void)?

    public let tunnelManager: TunnelManager

    @ObservationIgnored
    private var tunnelObserver: TunnelObserver?

    public init(
        tunnelManager: TunnelManager,
        paymentManager: StorePaymentManager,
        onFinish: @escaping (AccountDismissReason) -> Void
    ) {
        self.tunnelManager = tunnelManager
        self.onFinish = onFinish
        self.paidUntil = tunnelManager.deviceState.accountData?.expiry ?? Date()
        self.isOutOfTime = tunnelManager.deviceState.accountData?.isExpired ?? false
        self.deviceName = tunnelManager.deviceState.deviceData?.capitalizedName ?? ""
        self.accountNumber = tunnelManager.deviceState.accountData?.number ?? ""
        let observer = TunnelBlockObserver(
            didUpdateDeviceState: { [weak self] _, deviceState, _ in
                if let accountData = deviceState.accountData {
                    self?.isOutOfTime = accountData.isExpired
                    self?.paidUntil = accountData.expiry
                }
            }
        )
        self.tunnelObserver = observer
        tunnelManager.addObserver(observer)
    }

    public func deleteAccount() async throws {
        try await tunnelManager.deleteLoggedInAccount()
    }

    public func logout() async {
        await tunnelManager.unsetAccount()
    }

    public func factoryReset() async {
        await tunnelManager.updateSettings([.reset])
        UserDefaults.standard.removePersistentDomain(forName: Bundle.main.bundleIdentifier!)
        await logout()
        onFinish?(.userLoggedOut)
    }

    #if NEVER_IN_PRODUCTION
        public func invalidateWireguardKey() async {
            await tunnelManager.invalidateWireGuardKey()
        }

        public func toggleWireGuard() async {
            PacketTunnelDebugSettings.useWireGuard = !PacketTunnelDebugSettings.useWireGuard
            await tunnelManager.reapplyTunnelConfiguration()
        }
    #endif
}

@Observable
public class AccountViewModelMock: AccountViewModelProtocol {
    public let mockDeviceManaging = MockDeviceManaging()
    public var currentDeviceId: String? {
        mockDeviceManaging.currentDeviceId
    }

    public let accountNumber = "1234123412341234"
    public let isOutOfTime = true
    public let deviceName = "Easy Puma"
    public let paidUntil = Date()
    public let onFinish: ((AccountDismissReason) -> Void)? = {
        print("Finished, reason: \($0)")
    }

    public init() {}

    public func deleteAccount() async throws {}

    public func logout() {}

    public func addTime() {}

    public func restorePurchase() {}

    public func invalidateWireguardKey() async {}

    public func factoryReset() async {}

    public func finishUnfinishedPurchase() async {}

    public func toggleWireGuard() async {}

}
