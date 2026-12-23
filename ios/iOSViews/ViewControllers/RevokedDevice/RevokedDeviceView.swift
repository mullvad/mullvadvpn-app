// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import Interactors
import Services
import SwiftUI
import ViewModels

public struct RevokedDeviceView: View {
    @StateObject var viewModel: RevokedDeviceViewModel
    public var onLogout: (() -> Void)?

    public init(
        viewModel: @autoclosure @escaping () -> RevokedDeviceViewModel,
        onLogout: (() -> Void)? = nil
    ) {
        self._viewModel = StateObject(wrappedValue: viewModel())
        self.onLogout = onLogout
    }

    public var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    HStack {
                        Spacer()
                        Image.mullvadIconFail
                        Spacer()
                    }

                    Text("Device is inactive")
                        .font(.mullvadLarge)
                        .foregroundStyle(Color.MullvadText.onBackgroundEmphasis100)
                        .padding(.top, 16)

                    Text("You have removed this device. To connect again, you will need to log back in.")
                        .font(.mullvadSmall)
                        .foregroundStyle(Color.MullvadText.onBackground)
                        .padding(.top, 8)

                    Text("Going to login will unblock the Internet on this device.")
                        .font(.mullvadSmall)
                        .foregroundStyle(Color.MullvadText.onBackground)
                        .padding(.top, 16)
                        .showIf(viewModel.tunnelState.isSecured)
                }
                .padding(.top, 24)
            }
            .scrollBounceBehavior(.automatic)
            MullvadButton(
                text: "Go to login", style: viewModel.tunnelState.isSecured ? .destructive : .primary
            ) {
                onLogout?()
            }
            .accessibilityIdentifier(.revokedDeviceLoginButton)
        }
        .padding(.horizontal, 16)
        .padding(.bottom, 16)
        .background(Color.mullvadBackground)
    }
}

#Preview("Secured") {
    RevokedDeviceView(
        viewModel: RevokedDeviceViewModel(
            interactor: MockRevokedDeviceInteractor(
                tunnelStatus: TunnelStatus(
                    observedState: .error(.init(reason: .deviceRevoked)),
                    state: .error(.deviceRevoked)
                )
            )
        )
    )
}

#Preview("Not secured") {
    RevokedDeviceView(
        viewModel: RevokedDeviceViewModel(
            interactor: MockRevokedDeviceInteractor(
                tunnelStatus: TunnelStatus(
                    observedState: .disconnected,
                    state: .disconnected
                )
            )
        )
    )
}
