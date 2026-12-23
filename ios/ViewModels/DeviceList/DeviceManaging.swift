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
import MullvadREST
import MullvadTypes

public protocol DeviceManaging {
    var currentDeviceId: String? { get }
    func getDevices(_ completionHandler: @escaping @Sendable (Result<[Device], Error>) -> Void) -> Cancellable
    func deleteDevice(
        _ identifier: String,
        completionHandler: @escaping @Sendable (Result<Bool, Error>) -> Void
    ) -> Cancellable
}

public class DeviceManagementInteractor: DeviceManaging, @unchecked Sendable {
    private let devicesProxy: DeviceHandling
    private let accountNumber: String
    public let currentDeviceId: String?

    public init(accountNumber: String, currentDeviceId: String? = nil, devicesProxy: DeviceHandling) {
        self.accountNumber = accountNumber
        self.devicesProxy = devicesProxy
        self.currentDeviceId = currentDeviceId
    }

    @discardableResult
    public func getDevices(_ completionHandler: @escaping @Sendable (Result<[Device], Error>) -> Void) -> Cancellable {
        devicesProxy.getDevices(
            accountNumber: accountNumber,
            retryStrategy: .default,
            completion: completionHandler
        )
    }

    @discardableResult
    public func deleteDevice(
        _ identifier: String,
        completionHandler: @escaping @Sendable (Result<Bool, Error>) -> Void
    ) -> Cancellable {
        devicesProxy.deleteDevice(
            accountNumber: accountNumber,
            identifier: identifier,
            retryStrategy: .default,
            completion: completionHandler
        )
    }
}

public class MockDeviceManaging: DeviceManaging {
    public let currentDeviceId: String? = "123"
    let getDevicesCompletionHandler: (() -> Result<[Device], Error>)?
    public static let mockDevices = [
        Device(
            id: "123",
            name: "Blind Mole",
            pubkey: WireGuard.PrivateKey().publicKey,
            hijackDNS: false,
            created: Date(),
            ipv4Address: IPAddressRange(from: "127.0.0.1/32")!,
            ipv6Address: IPAddressRange(from: "::ff/64")!
        ),
        Device(
            id: "456",
            name: "Tall Mole",
            pubkey: WireGuard.PrivateKey().publicKey,
            hijackDNS: false,
            created: Date(),
            ipv4Address: IPAddressRange(from: "127.0.0.1/32")!,
            ipv6Address: IPAddressRange(from: "::ff/64")!
        ),
        Device(
            id: "543",
            name: "Old Mole",
            pubkey: WireGuard.PrivateKey().publicKey,
            hijackDNS: false,
            created: Date(),
            ipv4Address: IPAddressRange(from: "127.0.0.1/32")!,
            ipv6Address: IPAddressRange(from: "::ff/64")!
        ),
        Device(
            id: "867",
            name: "Young Mole",
            pubkey: WireGuard.PrivateKey().publicKey,
            hijackDNS: false,
            created: Date(),
            ipv4Address: IPAddressRange(from: "127.0.0.1/32")!,
            ipv6Address: IPAddressRange(from: "::ff/64")!
        ),
        Device(
            id: "234",
            name: "Rich Mole",
            pubkey: WireGuard.PrivateKey().publicKey,
            hijackDNS: false,
            created: Date(),
            ipv4Address: IPAddressRange(from: "127.0.0.1/32")!,
            ipv6Address: IPAddressRange(from: "::ff/64")!
        ),
    ]
    let devicesToReturn: Int
    public init(
        devicesToReturn: Int = 5,
        getDevicesCompletionHandler: (() -> Result<[Device], Error>)? = {
            .success(mockDevices)
        }
    ) {
        self.devicesToReturn = devicesToReturn
        self.getDevicesCompletionHandler = getDevicesCompletionHandler
    }

    public func deleteDevice(
        _ identifier: String,
        completionHandler: @escaping @Sendable (Result<Bool, any Error>) -> Void
    ) -> any MullvadTypes.Cancellable {
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) {
            completionHandler(.success(true))
        }
        return AnyCancellable()
    }

    public func getDevices(_ completionHandler: @escaping @Sendable (Result<[Device], Error>) -> Void) -> Cancellable {
        if let getDevicesCompletionHandler {
            completionHandler(getDevicesCompletionHandler().map { Array($0.prefix(devicesToReturn)) })
        }
        return AnyCancellable()
    }
}
