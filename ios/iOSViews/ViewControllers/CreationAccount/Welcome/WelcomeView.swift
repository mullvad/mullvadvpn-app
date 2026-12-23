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

public struct WelcomeView: View {
    public enum SheetType: Identifiable {
        public var id: Self { self }
        case payment
    }

    public var welcomeViewModel: WelcomeViewModelProtocol
    public var paymentViewModel: PaymentViewModelProtocol

    @State private var hasJustCopiedAccountNumber = false
    @State private var presentedSheet: SheetType?

    public init(
        welcomeViewModel: WelcomeViewModelProtocol,
        paymentViewModel: PaymentViewModelProtocol
    ) {
        self.welcomeViewModel = welcomeViewModel
        self.paymentViewModel = paymentViewModel
    }

    public var body: some View {
        VStack {
            VStack(alignment: .leading, spacing: 16) {
                Text("Congrats!")
                    .font(.mullvadLarge)
                    .foregroundStyle(Color.mullvadTextPrimary)
                Text("Here’s your account number. Save it!")
                    .font(.mullvadSmall)
                    .foregroundStyle(Color.mullvadTextSecondary)
                HStack {
                    Text(welcomeViewModel.accountNumber)
                        .font(.mullvadMedium)
                        .accessibilityIdentifier(.welcomeAccountNumberLabel)
                    Spacer()
                    Button {
                        copyAccountNumberToClipboard()
                    } label: {
                        ResizableImageView(
                            image: hasJustCopiedAccountNumber
                                ? Image.mullvadIconTick
                                : Image.mullvadIconCopy,
                            dimension: .width(24)
                        )
                    }
                    .foregroundStyle(
                        hasJustCopiedAccountNumber ? Color.mullvadSuccessColor : Color.mullvadTextPrimary
                    )
                    .animation(.default, value: hasJustCopiedAccountNumber)
                }
                .foregroundStyle(Color.mullvadTextPrimary)
                Group {
                    Text("Device name: \(welcomeViewModel.deviceName)")
                    Text(
                        "To start using the app, you first need to add time to your account. Either buy credit on our website or redeem a voucher."
                    )
                }
                .font(.mullvadSmall)
                .foregroundStyle(Color.mullvadTextSecondary)
            }
            .scrollable(fill: [.horizontal])
            .scrollBounceBehavior(.basedOnSize)

            Spacer()

            MullvadButton(
                text: "Add time",
                style: .success,
                action: {
                    Task { await paymentViewModel.initPurchase() }
                }
            )
            .accessibilityIdentifier(.purchaseButton)
            .disabled(paymentViewModel.state.isProcessing)
        }
        .padding(UIMetrics.contentInsets.toEdgeInsets)
        .background(Color.mullvadBackground)
        .onAppear { welcomeViewModel.startAccountUpdateTimer() }
        .onDisappear { welcomeViewModel.stopAccountUpdateTimer() }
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

    private func copyAccountNumberToClipboard() {
        UIPasteboard.general.string = welcomeViewModel.accountNumber
        hasJustCopiedAccountNumber = true
        Task {
            try? await Task.sleep(for: .seconds(2))
            hasJustCopiedAccountNumber = false
        }
    }
}

#Preview {
    @Previewable @State var welcomeViewModel = WelcomeViewModelMock()
    @Previewable @State var paymentViewModel = PaymentViewModelMock()

    WelcomeView(
        welcomeViewModel: welcomeViewModel,
        paymentViewModel: paymentViewModel
    )
}
