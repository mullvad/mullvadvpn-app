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

struct SettingsContainerView<Content: View>: View {
    @Binding var scrollId: String?
    let content: Content

    init(
        scrollId: Binding<String?> = .constant(nil),
        @ViewBuilder _ content: () -> Content
    ) {
        self.content = content()
        self._scrollId = scrollId
    }

    var body: some View {
        ScrollView {
            VStack {
                content
                    .padding(.top, UIMetrics.TableView.emptyHeaderHeight)
                    .padding(.bottom, UIMetrics.contentInsets.bottom)
            }
        }
        .scrollBounceBehavior(.basedOnSize)
        .scrollPosition(id: $scrollId, anchor: .center)
        .accessibilityIdentifier(.settingsInfoView)
        .background(Color.mullvadBackground.ignoresSafeArea())
    }
}

#Preview {
    SettingsContainerView {
        SettingsDAITAView(tunnelViewModel: MockDAITATunnelSettingsViewModel())
    }
}
