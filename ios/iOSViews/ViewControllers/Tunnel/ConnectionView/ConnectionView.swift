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

struct ConnectionView: View {
    @ObservedObject var connectionViewModel: ConnectionViewViewModel
    @ObservedObject var indicatorsViewModel: FeatureIndicatorsViewModel

    @State private(set) var isExpanded = false

    @State private(set) var scrollViewHeight: CGFloat = 0
    var hasFeatureIndicators: Bool { !indicatorsViewModel.chips.isEmpty }
    var action: ButtonPanel.Action?

    var body: some View {
        VStack {
            Spacer()
                .accessibilityIdentifier(AccessibilityIdentifier.connectionView.asString)
                .accessibilityHidden(true)
            VStack(spacing: 16) {
                VStack(alignment: .leading, spacing: 0) {
                    HeaderView(viewModel: connectionViewModel, isExpanded: $isExpanded)
                        .padding(.bottom, 4)

                    Divider()
                        .background(UIColor.secondaryTextColor.color)
                        .padding(.top, 4)
                        .padding(.bottom, 8)
                        .accessibilityHidden(true)
                        .showIf(isExpanded)

                    ScrollView {
                        VStack(alignment: .leading, spacing: 2) {
                            if let titleForCountryAndCity = connectionViewModel.titleForCountryAndCity {
                                Text(titleForCountryAndCity)
                                    .lineLimit(isExpanded ? 2 : 1)
                                    .font(.title3.weight(.semibold))
                                    .foregroundStyle(UIColor.primaryTextColor.color)
                                    .accessibilityHidden(true)
                            }
                            if let titleForServer = connectionViewModel.titleForServer {
                                Text(titleForServer)
                                    .lineLimit(isExpanded ? 3 : 1)
                                    .font(.body)
                                    .foregroundStyle(UIColor.primaryTextColor.color.opacity(0.6))
                                    .accessibilityIdentifier(
                                        AccessibilityIdentifier.connectionPanelServerLabel.asString
                                    )
                                    .accessibilityLabel(connectionViewModel.accessibilityLabelForServer ?? "")
                                    .multilineTextAlignment(.leading)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                            HStack {
                                VStack(alignment: .leading, spacing: 0) {
                                    Text(LocalizedStringKey("Active features"))
                                        .font(.footnote.weight(.semibold))
                                        .foregroundStyle(UIColor.primaryTextColor.color.opacity(0.6))
                                        .padding(.top, 8)
                                        .accessibilityAddTraits(.isHeader)
                                        .showIf(isExpanded && hasFeatureIndicators)

                                    ChipContainerView(
                                        viewModel: indicatorsViewModel,
                                        isExpanded: $isExpanded
                                    )
                                    .padding(.bottom, isExpanded ? 16 : 0)
                                    .showIf(hasFeatureIndicators)

                                    DetailsView(viewModel: connectionViewModel)
                                        .padding(.bottom, 8)
                                        .padding(.top, !hasFeatureIndicators ? 8 : 0)
                                        .showIf(isExpanded)
                                }
                                Spacer()
                            }
                        }.frame(maxWidth: .infinity, alignment: .leading)
                            .sizeOfView { size in
                                withAnimation {
                                    scrollViewHeight = size.height
                                }
                            }
                    }
                    .frame(maxHeight: scrollViewHeight)
                    .scrollBounceBehavior(.basedOnSize)
                }
                .transformEffect(.identity)
                .animation(.default, value: hasFeatureIndicators)
                ButtonPanel(viewModel: connectionViewModel, action: action)
            }
            .padding(16)
            .background(BlurView(style: .dark))
            .cornerRadius(12)
            .padding(EdgeInsets(top: 16, leading: 16, bottom: 24, trailing: 16))
            .onChange(of: connectionViewModel.showsConnectionDetails) {
                if !connectionViewModel.showsConnectionDetails {
                    withAnimation {
                        isExpanded = false
                    }
                }
            }
        }
    }
}

#Preview("ConnectionView (Indicators)") {
    ConnectionViewComponentPreview(showIndicators: true) { indicatorModel, viewModel, _ in
        ConnectionView(connectionViewModel: viewModel, indicatorsViewModel: indicatorModel)
    }
}

#Preview("ConnectionView (No indicators)") {
    ConnectionViewComponentPreview(showIndicators: false) { indicatorModel, viewModel, _ in
        ConnectionView(connectionViewModel: viewModel, indicatorsViewModel: indicatorModel)
    }
}
