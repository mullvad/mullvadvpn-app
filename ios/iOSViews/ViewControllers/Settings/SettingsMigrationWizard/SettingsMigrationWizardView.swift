// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import MullvadSettings
import SwiftUI
import ViewModels

public struct SettingsMigrationWizardView<ViewModel: SettingsMigrationWizardViewModelProtocol>: View {
    @ObservedObject var viewModel: ViewModel
    @State private var currentPage = 0
    var didFinish: (() -> Void)?

    public init(viewModel: ViewModel, didFinish: (() -> Void)? = nil) {
        self.viewModel = viewModel
        self.didFinish = didFinish
    }

    public var body: some View {
        VStack(spacing: 0.0) {
            MullvadPaginationView(
                pages: viewModel.items.map { stateViewModel in
                    MullvadNoticeView(viewModel: stateViewModel)
                }, currentPage: $currentPage
            )
            .padding(.top, 8.0)

            HStack(spacing: 8.0) {
                MullvadButton(text: "Back", style: .secondary) {
                    if currentPage > 0 {
                        currentPage -= 1
                    }
                }
                .showIf(viewModel.items.count > 1)
                .disabled(currentPage == 0)

                MullvadButton(text: currentPage == viewModel.items.count - 1 ? "Got it!" : "Next", style: .primary) {
                    if currentPage < viewModel.items.count - 1 {
                        currentPage += 1
                    } else {
                        didFinish?()
                    }
                }
            }
            .padding(.horizontal, 16.0)
            .padding(.bottom, 24.0)
        }
        .background(Color.mullvadBackground)
    }
}

#Preview {
    SettingsMigrationWizardView(
        viewModel: MockMultihopMigrationWizardViewModel()
    )
}

// MARK: - Mock ViewModel

final class MockMultihopMigrationWizardViewModel: SettingsMigrationWizardViewModelProtocol {
    var items: [NoticeViewModel] {
        let changes: [Change] = [
            Change(path: .automatic),
            Change(path: .uniqueFilter),
            Change(path: .directOnlyRemoved),
            Change(
                path: .updatedMultiHop,
                before: MultihopStateV1.off,
                after: MultihopStateV2.whenNeeded),
        ]

        return changes.map { change in
            let descriptor = SettingsUpdateDescriptor(change: change)

            return NoticeViewModel(
                style: .info,
                title: MullvadNoticeView.TextItem(
                    text: descriptor.title,
                    style: .headline()
                ),
                banner: descriptor.banner,
                details: descriptor.description
            )
        }
    }
}
