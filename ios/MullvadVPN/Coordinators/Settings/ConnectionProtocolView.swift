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

struct ConnectionProtocolView: View {
    let settingsInteractor: VPNSettingsInteractor
    @Bindable var settings: ObservableVPNSettings
    let itemFactory = SegmentedListItemFactory()

    struct Option: Identifiable {
        typealias ID = IPVersion
        let state: IPVersion
        let accessibilityIdentifier: AccessibilityIdentifier

        var id: ID {
            state
        }
    }

    init(settingsInteractor: VPNSettingsInteractor, settings: ObservableVPNSettings) {
        self.settingsInteractor = settingsInteractor
        self.settings = settings
    }

    let availableObfuscations: [Option] =
        [
            .init(state: .automatic(.preferIPv4), accessibilityIdentifier: .appLogsView),
            .init(state: .automatic(.preferIPv6), accessibilityIdentifier: .appLogsView),
        ]

    var body: some View {
        ScrollViewReader { proxy in
            ipPreference()
                .onAppear {
                    forceScrollToSection(proxy: proxy)
                }
        }
        .navigationTitle(NSLocalizedString("Automatic", comment: ""))
        .background(Color(.secondaryColor))
    }

    @ViewBuilder
    private func ipPreference() -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                SegmentedListItem(
                    userInteraction: .enabledWithoutHighlight,
                    leading: {
                        itemFactory.leading(
                            for:
                                .generic(title: NSLocalizedString("Preference", comment: ""))
                        )
                    },
                    groupedContent: {
                        Group {
                            ForEach(Array(availableObfuscations.enumerated()), id: \.element.id) {
                                (index: Int, option: Option) in
                                let state = option.state
                                let accessibilityIdentifier = option.accessibilityIdentifier
                                let preference: IPPreference =
                                    if case .automatic(.preferIPv6) = option.id {
                                        .preferIPv6
                                    } else {
                                        .preferIPv4
                                    }
                                SegmentedListItem(
                                    level: 1,
                                    isLastInList: index == availableObfuscations.count - 1,
                                    accessibilityIdentifier: accessibilityIdentifier,
                                    leading: {
                                        leadingView(for: state)
                                    },
                                    onSelect: {
                                        Task {
                                            settings.tunnelSettings.ipVersion = option.id
                                            settings.tunnelSettings.ipVersionPreference = preference
                                            await settingsInteractor.tunnelManager.updateSettings(
                                                [.ipVersion(settings.tunnelSettings.ipVersion)]
                                            )
                                        }
                                    }
                                )
                                .id(option.id)
                            }
                        }
                    }
                )
                .onChange(of: settings.tunnelSettings.wireGuardObfuscation, initial: false) { oldValue, newValue in
                    // Prevent spamming updates if the same cell is pressed multiple times in a row
                    if oldValue != newValue {
                        updateSettings()
                    }
                }
                headerText()
                    .padding(.bottom, UIMetrics.contentInsets.bottom)
            }
            .padding(.leading, UIMetrics.contentInsets.left)
            .padding(.trailing, UIMetrics.contentInsets.right)
            .padding(.bottom, UIMetrics.contentInsets.bottom)
        }
    }

    func forceScrollToSection(proxy: ScrollViewProxy) {
        proxy.scrollTo(settings.tunnelSettings.wireGuardObfuscation.state.description)
    }

    func updateSettings() {
        Task {
            await settingsInteractor.tunnelManager.updateSettings([
                .obfuscation(settings.tunnelSettings.wireGuardObfuscation)
            ])
        }
    }

    @ViewBuilder
    private func headerText() -> some View {
        Text(
            NSLocalizedString(
                """
                Attempts both IPv4 and IPv6 but connects via preferred method unless it’s not available.
                """,
                comment: "")
        )
        .font(.mullvadTiny)
        .foregroundStyle(Color.mullvadTextSecondary)
        .padding(.bottom, 8)
    }

    @ViewBuilder
    private func leadingView(for state: IPVersion) -> some View {
        switch state {
        case .ipv4, .ipv6: EmptyView()
        case .automatic(.preferIPv4):
            itemFactory.leading(
                for: .generic(
                    title: NSLocalizedString("Prefer IPv4", comment: ""),
                    subtitle: nil,
                    level: 1,
                    isSelected: settings.tunnelSettings.ipVersion == state)
            )
        case .automatic(.preferIPv6):
            itemFactory.leading(
                for: .generic(
                    title: NSLocalizedString("Prefer IPv6", comment: ""),
                    subtitle: nil,
                    level: 1,
                    isSelected: settings.tunnelSettings.ipVersion == state)
            )
        }
    }
}
