// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import MullvadRustRuntime
import MullvadTypes

public struct MullvadApiRequestFactory: Sendable {
    public let apiContext: ApiContextProtocol
    private let encoder: JSONEncoder

    public init(apiContext: ApiContextProtocol, encoder: JSONEncoder) {
        self.apiContext = apiContext
        self.encoder = encoder
    }

    public func makeRequest(_ request: APIRequest) throws -> MullvadApiCancellable {
        switch request {
        case let .getAddressList(retryStrategy):
            return MullvadApiCancellable {
                try await apiContext.getAddresses(
                    retryStrategy: retryStrategy.toRustStrategy()
                )
            }

        case let .getRelayList(retryStrategy, digest, timestamp):
            return MullvadApiCancellable {
                try await apiContext.getRelays(
                    retryStrategy: retryStrategy.toRustStrategy(),
                    digest: digest,
                    digestTimestamp: timestamp
                )
            }

        case let .sendProblemReport(retryStrategy, problemReportRequest):
            return MullvadApiCancellable {
                try await apiContext.sendProblemReport(
                    retryStrategy: retryStrategy.toRustStrategy(),
                    request: problemReportRequest
                )
            }
        case let .getAccount(retryStrategy, accountNumber: accountNumber):
            return MullvadApiCancellable {
                try await apiContext.getAccount(
                    retryStrategy: retryStrategy.toRustStrategy(),
                    accountNumber: accountNumber
                )
            }
        case let .createAccount(retryStrategy):
            return MullvadApiCancellable {
                try await apiContext.createAccount(
                    retryStrategy: retryStrategy.toRustStrategy()
                )
            }
        case let .deleteAccount(retryStrategy, accountNumber: accountNumber):
            return MullvadApiCancellable {
                try await apiContext.deleteAccount(
                    retryStrategy: retryStrategy.toRustStrategy(),
                    accountNumber: accountNumber
                )
            }

        // Device Proxy
        case let .getDevice(retryStrategy, accountNumber: accountNumber, identifier):
            return MullvadApiCancellable {
                try await apiContext.getDevice(
                    retryStrategy: retryStrategy.toRustStrategy(),
                    accountNumber: accountNumber,
                    identifier: identifier
                )
            }

        case let .getDevices(retryStrategy, accountNumber):
            return MullvadApiCancellable {
                try await apiContext.getDevices(
                    retryStrategy: retryStrategy.toRustStrategy(),
                    accountNumber: accountNumber
                )
            }

        case let .deleteDevice(retryStrategy, accountNumber, identifier):
            return MullvadApiCancellable {
                try await apiContext.deleteDevice(
                    retryStrategy: retryStrategy.toRustStrategy(),
                    accountNumber: accountNumber,
                    identifier: identifier
                )
            }
        case let .rotateDeviceKey(retryStrategy, accountNumber, identifier, publicKey):
            return MullvadApiCancellable {
                try await apiContext.rotateDeviceKey(
                    retryStrategy: retryStrategy.toRustStrategy(),
                    accountNumber: accountNumber,
                    identifier: identifier,
                    publicKey: publicKey.rawValue
                )
            }
        case let .createDevice(retryStrategy, accountNumber, request):
            return MullvadApiCancellable {
                try await apiContext.createDevice(
                    retryStrategy: retryStrategy.toRustStrategy(),
                    accountNumber: accountNumber,
                    publicKey: request.publicKey.rawValue
                )
            }
        case let .checkApiAvailability(retryStrategy, accessMethod):
            return MullvadApiCancellable {
                try await apiContext.apiAddrsAvailable(
                    retryStrategy: retryStrategy.toRustStrategy(),
                    accessMethodSetting: convertAccessMethod(accessMethod: accessMethod)!
                )
            }
        case let .initStorekitPayment(
            retryStrategy: retryStrategy,
            accountNumber: accountNumber
        ):
            return MullvadApiCancellable {
                try await apiContext.initStorekitPayment(
                    retryStrategy: retryStrategy.toRustStrategy(),
                    accountNumber: accountNumber
                )
            }
        case let .checkStorekitPayment(
            retryStrategy: retryStrategy,
            transaction: transaction
        ):
            return MullvadApiCancellable {
                try await apiContext.checkStorekitPayment(
                    retryStrategy: retryStrategy.toRustStrategy(),
                    body: try encoder.encode(transaction)
                )
            }
        }
    }
}
