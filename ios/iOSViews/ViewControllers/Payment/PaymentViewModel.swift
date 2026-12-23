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
import Services
import StoreKit

@MainActor
public protocol PaymentViewModelProtocol: AnyObject {
    var products: [Product] { get }
    var state: PaymentState { get }
    var notice: PaymentNotice? { get set }

    func initPurchase() async
    func doPurchase(of: Product) async
    func restorePurchases() async
    func finishUnfinishedPurchases() async
}

public struct PaymentState: Equatable {
    public init(
        progress: Progress? = nil,
        action: Action? = nil
    ) {
        self.progress = progress
        self.action = action
    }

    public enum Progress: Equatable {
        case processing
        case finished(StorePaymentOutcome)
    }

    public enum Action: Equatable {
        case purchase(StoreSubscription?)
        case restorePurchases
    }

    public var progress: Progress?
    public var action: Action?

    public var isProcessing: Bool {
        progress == .processing
    }

    public var timeWasAdded: Bool {
        if case .finished(let outcome) = progress, case .timeAdded = outcome {
            true
        } else {
            false
        }
    }
}

public struct PaymentNotice: Equatable {
    public let title: String
    public let message: String
    public let type: MullvadAlert.AlertType

    public init(error: StorePaymentError, context: StorePaymentOutcome.Context) {
        title = context.errorTitle
        message = error.description
        type = .error
    }

    public init(outcome: StorePaymentOutcome, context: StorePaymentOutcome.Context) {
        title = context.alertTitle
        message = outcome.alertMessage(for: context)
        type = .info
    }
}

@Observable
public final class PaymentViewModel: PaymentViewModelProtocol, Sendable {
    private let logger = Logger(label: "PaymentViewModel")
    private let paymentManager: StorePaymentManager

    public var products: [Product] = []
    public var state: PaymentState = .init()
    public var notice: PaymentNotice?

    public init(paymentManager: StorePaymentManager) {
        self.paymentManager = paymentManager
    }

    public func initPurchase() async {
        state.progress = .processing
        defer { resetState() }

        do {
            let outcome = try await paymentManager.processOutstandingTransactions()
            if case .timeAdded = outcome {
                notice = PaymentNotice(outcome: outcome, context: .restorationBeforePurchase)
            }
        } catch {
            notice = PaymentNotice(error: .restorationError, context: .restorationBeforePurchase)
            return
        }

        do {
            products = try await paymentManager.products().sorted(by: { product1, product2 in
                product1.id < product2.id
            })
        } catch {
            notice = PaymentNotice(error: .purchaseError(.productUnavailable), context: .purchase)
        }
    }

    public func doPurchase(of product: Product) async {
        state.action = .purchase(.init(rawValue: product.id))
        state.progress = .processing

        let event = await paymentManager.purchase(product: product)

        switch event {
        case .successfulPayment(let storePaymentOutcome):
            notice = PaymentNotice(outcome: storePaymentOutcome, context: .purchase)
            state.progress = .finished(storePaymentOutcome)
        case .failed(let storePaymentError):
            notice = PaymentNotice(error: storePaymentError, context: .purchase)
            resetState()
        case .userCancelled, .pending:
            resetState()
            break
        }
    }

    public func restorePurchases() async {
        state.action = .restorePurchases
        state.progress = .processing
        defer { resetState() }

        do {
            let outcome = try await paymentManager.processOutstandingTransactions()
            notice = PaymentNotice(outcome: outcome, context: .restoration)
        } catch {
            notice = PaymentNotice(error: .restorationError, context: .restoration)
        }
    }

    public func finishUnfinishedPurchases() async {
        state.progress = .processing
        defer { resetState() }

        await StorePaymentManager.cleanupUnfinishedTransactions()
    }

    private func resetState() {
        state = .init()
    }
}

@Observable
public class PaymentViewModelMock: PaymentViewModelProtocol {
    public let products: [Product] = []
    public var state: PaymentState = .init()
    public var notice: PaymentNotice?

    public func initPurchase() async {}
    public func doPurchase(of: Product) async {}
    public func restorePurchases() async {}
    public func finishUnfinishedPurchases() async {}
    public func resetState() {}
}
