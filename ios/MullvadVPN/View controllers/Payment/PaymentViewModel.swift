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
import StoreKit

@MainActor
protocol PaymentViewModelProtocol: AnyObject {
    var products: [Product] { get }
    var state: PaymentState { get }
    var notice: PaymentNotice? { get set }

    func initPurchase() async
    func doPurchase(of: Product) async
    func restorePurchases() async
    func finishUnfinishedPurchases() async
    func resetState()
}

struct PaymentState: Equatable {
    enum Progress: Equatable {
        case processing
        case finished(StorePaymentOutcome)
    }

    enum Action: Equatable {
        case purchase(StoreSubscription?)
        case restorePurchases
    }

    var progress: Progress?
    var action: Action?

    var isProcessing: Bool {
        progress == .processing
    }

    var timeWasAdded: Bool {
        if case .finished(let outcome) = progress, case .timeAdded = outcome {
            true
        } else {
            false
        }
    }
}

struct PaymentNotice: Equatable {
    let title: String
    let message: String
    let type: MullvadAlert.AlertType

    init(error: StorePaymentError, context: StorePaymentOutcome.Context) {
        title = context.errorTitle
        message = error.description
        type = .error
    }

    init(outcome: StorePaymentOutcome, context: StorePaymentOutcome.Context) {
        title = context.alertTitle
        message = outcome.alertMessage(for: context)
        type = .info
    }
}

@Observable
final class PaymentViewModel: PaymentViewModelProtocol, Sendable {
    private let logger = Logger(label: "PaymentViewModel")
    private let paymentManager: StorePaymentManager

    var products: [Product] = []
    var state: PaymentState = .init()
    var notice: PaymentNotice?

    init(paymentManager: StorePaymentManager) {
        self.paymentManager = paymentManager
    }

    func initPurchase() async {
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

    func doPurchase(of product: Product) async {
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

    func restorePurchases() async {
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

    func finishUnfinishedPurchases() async {
        state.progress = .processing
        defer { resetState() }

        await StorePaymentManager.cleanupUnfinishedTransactions()
    }

    func resetState() {
        state = .init()
    }
}

@Observable
class PaymentViewModelMock: PaymentViewModelProtocol {
    let products: [Product] = []
    var state: PaymentState = .init()
    var notice: PaymentNotice?

    func initPurchase() async {}
    func doPurchase(of: Product) async {}
    func restorePurchases() async {}
    func finishUnfinishedPurchases() async {}
    func resetState() {}
}
