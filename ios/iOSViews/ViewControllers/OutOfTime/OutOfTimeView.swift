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
import ViewModels

public struct OutOfTimeView: View {
    enum SheetType: Identifiable {
        var id: Self { self }
        case payment
    }

    var outOfTimeViewModel: OutOfTimeViewModelProtocol
    var paymentViewModel: PaymentViewModelProtocol

    @State private var presentedSheet: SheetType?

    public init(
        outOfTimeViewModel: OutOfTimeViewModelProtocol,
        paymentViewModel: PaymentViewModelProtocol
    ) {
        self.outOfTimeViewModel = outOfTimeViewModel
        self.paymentViewModel = paymentViewModel
    }

    public var body: some View {
        VStack {
            ResizableImageView(image: Image.mullvadIconFail, dimension: .width(60))
                .padding(.top, 8)
                .accessibilityHidden(true)

            VStack(alignment: .leading) {
                Text("Out of time")
                    .foregroundStyle(Color.mullvadTextPrimary)
                    .font(.mullvadLarge)
                    .padding(.top, 16)

                Group {
                    if outOfTimeViewModel.isConnected {
                        Text(
                            "You have no more VPN time left on this account. To add more, you will need to disconnect and access the Internet with an unsecure connection."
                        )
                    } else {
                        Text(
                            "You have no more VPN time left on this account. Either buy credit on our website or make an in-app purchase via the Add time button below."
                        )
                    }
                }
                .foregroundStyle(Color.mullvadTextSecondary)
                .font(.mullvadSmall)
                .padding(.top, 8)
            }

            Spacer()

            buttonContainer
                .padding(.top, 16)
        }
        .padding(UIMetrics.contentInsets.toEdgeInsets)
        .scrollable(fill: .vertical)
        .scrollBounceBehavior(.basedOnSize)
        .background(Color.mullvadBackground.ignoresSafeArea())
        .onAppear { outOfTimeViewModel.startAccountPolling() }
        .onDisappear { outOfTimeViewModel.stopAccountPolling() }
        .sheet(item: $presentedSheet) { sheetType in
            switch sheetType {
            case .payment:
                PaymentView(paymentViewModel: paymentViewModel)
                    .presentationDetents(.sizeToFit)
            }
        }
        .onChange(
            of: paymentViewModel.state,
            { oldValue, newValue in
                if oldValue.progress == nil && newValue.progress != nil {
                    presentedSheet = .payment
                }
            }
        )
    }

    private var buttonContainer: some View {
        VStack(spacing: 16) {
            MullvadButton(text: "Disconnect", style: .destructive, action: outOfTimeViewModel.disconnect)
                .disabled(!outOfTimeViewModel.disconnectButtonIsEnabled)
                .showIf(outOfTimeViewModel.isConnected)

            MullvadButton(
                text: "Add time", style: .success,
                action: {
                    Task { await paymentViewModel.initPurchase() }
                }
            )
            .disabled(
                outOfTimeViewModel.isConnected
                    || paymentViewModel.state.isProcessing
            )
            .accessibilityIdentifier(AccessibilityIdentifier.purchaseButton)
        }
    }
}

#Preview("Connected") {
    OutOfTimeView(
        outOfTimeViewModel: OutOfTimeViewModelMock(
            isConnected: true,
            disconnectButtonIsEnabled: true
        ),
        paymentViewModel: PaymentViewModelMock()
    )
}

#Preview("Disconnected") {
    OutOfTimeView(
        outOfTimeViewModel: OutOfTimeViewModelMock(
            isConnected: false,
            disconnectButtonIsEnabled: false
        ),
        paymentViewModel: PaymentViewModelMock()
    )
}
