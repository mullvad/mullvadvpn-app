// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import Logging
import MullvadTypes
import Services
import StoreKit
import SwiftUI
import ViewModels

public struct AccountView: View {
    enum SheetType: Identifiable {
        var id: Self { self }
        case accountDeletion
        case deviceManagement
        case payment
    }

    var accountViewModel: AccountViewModelProtocol
    var paymentViewModel: PaymentViewModelProtocol
    var deviceManaging: DeviceManaging

    @State private var presentedSheet: SheetType? = nil
    @State private var isAccountDeleted = false
    @State private var isLoading = false

    public init(
        accountViewModel: AccountViewModelProtocol,
        paymentViewModel: PaymentViewModelProtocol,
        deviceManaging: DeviceManaging
    ) {
        self.accountViewModel = accountViewModel
        self.paymentViewModel = paymentViewModel
        self.deviceManaging = deviceManaging
    }

    #if NEVER_IN_PRODUCTION
        let logger = Logger(label: "AccountView")
        @State private var isShowingRefundSheet = false
        @State private var latestTransaction: StoreKit.Transaction?
    #endif

    public var body: some View {
        VStack(spacing: 32) {
            deviceNameView()
            AccountNumberView(accountNumber: accountViewModel.accountNumber)
            paidUntilView()
            Spacer()
            MullvadButton(
                text: "Log out",
                style: .destructive,
                mainAccessibilityIdentifier: .logoutButton
            ) {
                Task {
                    isLoading = true
                    await accountViewModel.logout()
                    try? await Task.sleep(for: .seconds(1))
                    isLoading = false
                    accountViewModel.onFinish?(.userLoggedOut)
                }
            }
        }
        .disabled(isLoading)
        .foregroundStyle(Color.mullvadTextPrimary)
        .scrollable(fill: [.horizontal, .vertical])
        .scrollBounceBehavior(.basedOnSize)
        .padding()
        .preferredColorScheme(.dark)
        .navigationTitle("Account")
        .accessibilityIdentifier(.accountView)
        .toolbar {
            DoneToolbarItem {
                accountViewModel.onFinish?(.none)
            }
            ToolbarItem(placement: .topBarLeading) {
                Menu {
                    #if NEVER_IN_PRODUCTION
                        debugButtons()
                    #endif
                    Button(role: .destructive) {
                        presentedSheet = .accountDeletion
                    } label: {
                        HStack {
                            Text("Delete account")
                            Image.mullvadIconDelete
                                .renderingMode(.template)
                                .foregroundStyle(Color.mullvadDangerColor)
                        }
                    }
                    .accessibilityIdentifier(.deleteButton)
                } label: {
                    Image(systemName: "ellipsis.circle.fill")
                        .foregroundStyle(Color.mullvadTextPrimary)
                }
                .accessibilityIdentifier(.accountToolbarMenuButton)
            }
            .hideLiquidGlassEffect()
        }
        .sheet(item: $presentedSheet) {
            if isAccountDeleted {
                accountViewModel.onFinish?(.userLoggedOut)
            }
        } content: { sheetType in
            switch sheetType {
            case .accountDeletion:
                accountDeletionView()
            case .deviceManagement:
                deviceManagementView()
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
        .background(Color.mullvadBackground)
        .mullvadLoadingSpinner(isPresented: isLoading)
        #if NEVER_IN_PRODUCTION
            .refundRequestSheet(
                for: latestTransaction?.id ?? 0,
                isPresented: $isShowingRefundSheet
            ) { result in
                switch result {
                case .success(let status):
                    switch status {
                    case .success:
                        logger.debug("Refund request submitted.")
                    case .userCancelled:
                        break
                    @unknown default:
                        break
                    }
                case .failure(let error):
                    logger.debug("Couldn't submit refund request: \(error.localizedDescription)")
                }
            }
        #endif
    }

    private func deviceNameView() -> some View {
        VStack {
            MullvadListSectionHeader(title: "Device name")
            HStack {
                Text(accountViewModel.deviceName)
                    .accessibilityIdentifier(.accountPageDeviceNameLabel)
                Spacer()
                Button {
                    presentedSheet = .deviceManagement
                } label: {
                    Text("Manage devices")
                        .underline()
                        .multilineTextAlignment(.leading)
                }
                .font(.mullvadSmallSemiBold)
                .accessibilityIdentifier(.deviceManagementButton)
            }
        }
        .accessibilityElement(children: .combine)
        .accessibilityRemoveTraits(.isHeader)
    }

    private func paidUntilView() -> some View {
        VStack {
            MullvadListSectionHeader(title: "Paid until")
            VStack(spacing: 24) {
                HStack(spacing: 8) {
                    accountViewModel.isOutOfTime
                        ? Text("OUT OF TIME")
                            .foregroundStyle(Color.mullvadDangerColor)
                            .accessibilityIdentifier(.accountPagePaidUntilLabel)
                        : Text(accountViewModel.paidUntilString)
                            .accessibilityIdentifier(.accountPagePaidUntilLabel)
                    Spacer()
                    Button {
                        Task { await paymentViewModel.initPurchase() }
                    } label: {
                        Text("Add time")
                            .underline()
                            .multilineTextAlignment(.leading)
                    }
                    .font(.mullvadSmallSemiBold)
                    .accessibilityIdentifier(.purchaseButton)
                }
            }
        }
        .accessibilityElement(children: .combine)
        .accessibilityRemoveTraits(.isHeader)
    }

    private func accountDeletionView() -> some View {
        NavigationStack {
            AccountDeletionView(
                viewModel: AccountDeletionViewModel(
                    accountNumber: accountViewModel.accountNumber,
                    onDeleteAccount: { try await accountViewModel.deleteAccount() },
                    onConclusion: { success in
                        isAccountDeleted = success
                        presentedSheet = nil
                    }
                )
            )
        }
    }

    private func deviceManagementView() -> some View {
        NavigationStack {
            DeviceManagementView(
                deviceManaging: deviceManaging,
                style: .deviceManagement
            ) { a, error in
                // Do nothing.
            }
            .toolbar {
                DoneToolbarItem {
                    presentedSheet = nil
                }
            }
        }
    }

    #if NEVER_IN_PRODUCTION
        @ViewBuilder
        func debugButtons() -> some View {
            Button("Refund last purchase".verbatim) {
                Task {
                    let latestTransaction = await Transaction.latest(
                        for: StoreSubscription.thirtyDays.rawValue)
                    guard case .verified(let latestTransaction) = latestTransaction else {
                        logger.debug("Could not find transaction")
                        self.latestTransaction = nil
                        return
                    }
                    self.latestTransaction = latestTransaction
                    isShowingRefundSheet.toggle()
                }
            }
            Button("Finish unfinished purchase".verbatim) {
                Task {
                    await paymentViewModel.finishUnfinishedPurchases()
                }
            }
            Button("Factory reset".verbatim, role: .destructive) {
                Task {
                    await accountViewModel.factoryReset()
                }
            }
            Button("Invalidate Wireguard key".verbatim) {
                Task {
                    await accountViewModel.invalidateWireguardKey()
                }
            }
            Button(getTunnelString()) {
                Task {
                    await accountViewModel.toggleWireGuard()
                }
            }
        }

        func getTunnelString() -> String {
            PacketTunnelDebugSettings.useWireGuard ? "Use GotaTun" : "Use WireGuard"
        }
    #endif
}

#Preview {
    @Previewable @State var accountViewModel = AccountViewModelMock()
    @Previewable @State var paymentViewModel = PaymentViewModelMock()
    @Previewable @Environment(\.dynamicTypeSize) var size
    Text("")
        .sheet(isPresented: .constant(true)) {
            NavigationStack {
                AccountView(
                    accountViewModel: accountViewModel,
                    paymentViewModel: paymentViewModel,
                    deviceManaging: MockDeviceManaging()
                )
                .background(Color.mullvadBackground)
            }
            .dynamicTypeSize(size)
        }
}
