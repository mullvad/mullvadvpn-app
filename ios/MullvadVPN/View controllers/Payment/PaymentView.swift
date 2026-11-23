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

struct PaymentView: View {
    @State private var alert: MullvadAlert?

    let paymentViewModel: PaymentViewModelProtocol
    let onClose: () -> Void

    var body: some View {
        VStack(spacing: 16) {
            ZStack {
                Text("Add time")
                    .font(.mullvadSmallSemiBold)
                HStack {
                    Button {
                        onClose()
                        paymentViewModel.resetState()
                    } label: {
                        ResizableImageView(image: .mullvadIconCross, dimension: .height(32))
                    }
                    .accessibilityIdentifier(.cancelButton)
                    Spacer()
                }
                .padding(.leading, 12)
            }
            .padding(.vertical, 8)

            VStack(spacing: 8) {
                ForEach(paymentViewModel.products, id: \.self) { product in
                    product.customLocalizedTitle.flatMap { productTitle in
                        return MullvadButton(
                            text: LocalizedStringKey(productTitle),
                            style: .primary,
                            leadingAccessory: leadingButtonAccessory(for: .purchase(.init(rawValue: product.id))),
                            action: {
                                Task { await paymentViewModel.doPurchase(of: product) }
                            }
                        )
                    }
                }
                MullvadButton(
                    text: "Restore purchases",
                    style: .secondary,
                    leadingAccessory: leadingButtonAccessory(for: .restorePurchases),
                    action: {
                        Task { await paymentViewModel.restorePurchases() }
                    }
                )
                .accessibilityIdentifier(.restorePurchasesButton)
            }
            .overlay {
                ProgressView()
                    .progressViewStyle(MullvadProgressViewStyle())
                    .showIf(
                        paymentViewModel.state.isProcessing
                            && paymentViewModel.state.action == nil
                    )
            }
            .animation(.easeInOut(duration: 0.2), value: paymentViewModel.products)
            .animation(.easeInOut(duration: 0.2), value: paymentViewModel.state.isProcessing)
        }
        .padding(16)
        .background(Color.mullvadBackground)
        .presentationBackground(Color.mullvadBackground)
        .foregroundStyle(Color.mullvadTextPrimary)
        .cornerRadius(8)
        .disabled(paymentViewModel.state.isProcessing)
        .interactiveDismissDisabled(paymentViewModel.state.isProcessing)
        .mullvadAlert(item: $alert)
        .onChange(of: paymentViewModel.notice) {
            updateAlert()
        }
    }

    private func leadingButtonAccessory(
        for buttonAction: PaymentState.Action
    ) -> MullvadButton.Accessory? {
        let paymentState = paymentViewModel.state

        guard paymentState.action == buttonAction else {
            return nil
        }

        return switch paymentState.progress {
        case .processing:
            .progress(true)
        case .outcome(let outcome):
            if case .timeAdded = outcome {
                .icon(.mullvadIconTick)
            } else {
                nil
            }
        case .none:
            nil
        }
    }

    private func updateAlert() {
        guard let notice = paymentViewModel.notice else {
            alert = nil
            return
        }

        alert = .init(
            type: notice.type,
            title: LocalizedStringKey(notice.title),
            messages: [LocalizedStringKey(notice.message)],
            actions: [
                .init(
                    type: .primary,
                    title: "Got it!",
                    handler: {
                        alert = nil
                        paymentViewModel.notice = nil

                        if paymentViewModel.state.timeWasAdded {
                            DispatchQueue.main.asyncAfter(deadline: .now() + 1) {
                                onClose()
                            }
                        }
                    }
                )
            ]
        )
    }
}
