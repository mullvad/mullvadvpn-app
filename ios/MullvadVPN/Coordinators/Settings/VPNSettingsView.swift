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

struct VPNSettingsView: View {
    private let itemFactory = SegmentedListItemFactory()

    let settingsInteractor: VPNSettingsInteractor
    let IPOverrideInteractor: IPOverrideInteractor
    let alertPresenter: AlertPresenter
    let navigationController: UINavigationController

    @Bindable var settings: ObservableVPNSettings
    @Binding var isQuantumResistanceEnabled: Bool
    @Binding var wireGuardPort: WireGuardPort
    /// When hotlinking settings from a pill in the `ConnectionView`, scroll automatically to the correct section
    let forceScrollTo: VPNSettingsSection

    @State var ipSectionIsExpanded: Bool = true
    @State private var alert: MullvadAlert?
    @State private var scrollId: String?
    private let quantumResistantTunnelLabel = NSLocalizedString("Quantum-resistant tunnel", comment: "")

    private enum IPVersionOption {
        case ipv4
        case ipv6
        case automatic
    }
    private struct IPSettingOption: Identifiable {
        let id: IPVersionOption
        let label: String
        let accessibilityIdentifier: AccessibilityIdentifier
    }

    private let IPOptions: [IPSettingOption] = [
        .init(
            id: .automatic, label: NSLocalizedString("Automatic", comment: ""),
            accessibilityIdentifier: .ipVersionAutomatic),
        .init(id: .ipv4, label: NSLocalizedString("IPv4", comment: ""), accessibilityIdentifier: .ipVersionIPv4),
        .init(id: .ipv6, label: NSLocalizedString("IPv6", comment: ""), accessibilityIdentifier: .ipVersionIPv6),
    ]

    var body: some View {
        SettingsContainerView(scrollId: $scrollId) {
            DNSandIPSettingsView()
            antiCensorshipView()
            quantumResistanceView()
            IPVersionView()
        }
        .onAppear {
            forceScrollToSection()
        }
        .navigationTitle("VPN settings")
    }

    func forceScrollToSection() {
        switch forceScrollTo {
        case .quantumResistance:
            scrollId = quantumResistantTunnelLabel
        case .ipVersion:
            scrollId = IPOptions.last.map { String(describing: $0.id) }
        case .none, .obfuscation:
            break
        }
    }

    // MARK: - DNS and IP Settings
    func DNSandIPSettingsView() -> some View {
        VStack(alignment: .leading, spacing: 1) {
            SegmentedListItem(
                isLastInList: false,
                accessibilityIdentifier: .dnsSettings,
                leadingAndTrailingDestination: {
                    DNSView(settingsInteractor: settingsInteractor, alertPresenter: alertPresenter)
                        .navigationTitle("DNS settings")
                        .scrollable(fill: [.horizontal, .vertical])
                        .background(Color.mullvadBackground)
                        .withCustomBackButton()
                },
                leading: {
                    itemFactory.leading(
                        for: .generic(title: NSLocalizedString("DNS settings", comment: "")))
                },
                trailing: {
                    itemFactory.trailing(for: .drillDown(title: ""))
                },
                groupedContent: {
                    SegmentedListItem(
                        accessibilityIdentifier: .ipOverrides,
                        leadingAndTrailingDestination: {
                            IPOverrideView(
                                ipOverrideInteractor: IPOverrideInteractor,
                                alertPresenter: alertPresenter,
                                navigationController: navigationController
                            )
                            .navigationTitle("Server IP override")
                            .scrollable(fill: [.horizontal, .vertical])
                            .background(Color.mullvadBackground)
                            .withCustomBackButton()
                        },
                        leading: {
                            itemFactory.leading(
                                for: .generic(title: NSLocalizedString("Server IP override", comment: "")))
                        },
                        trailing: {
                            itemFactory.trailing(for: .drillDown(title: ""))
                        }
                    )
                }
            )
            .padding(.leading, UIMetrics.contentInsets.left)
            .padding(.trailing, UIMetrics.contentInsets.right)
        }
    }

    // MARK: - Anti censorship
    func antiCensorshipView() -> some View {
        VStack(alignment: .leading, spacing: 1) {
            SegmentedListItem(
                accessibilityIdentifier: .wireGuardPorts,
                leadingAndTrailingDestination: {
                    let viewModel = TunnelWireGuardPortSettingsViewModel(
                        port: $wireGuardPort,
                        portRanges: settingsInteractor.cachedRelays?.relays.wireguard.portRanges ?? []
                    )
                    WireGuardPortSettingsView(
                        viewModel: viewModel,
                        options: [.automatic, .port51820, .port53]
                    )
                    .navigationTitle("WireGuard port")
                    .withCustomBackButton()
                },
                leading: {
                    itemFactory.leading(
                        for: .generic(
                            title: NSLocalizedString("WireGuard port", comment: ""),
                            isSelected: false
                        )
                    )
                },
                trailing: {
                    itemFactory.trailing(
                        for: .drillDown(
                            title: WireGuardPort(
                                constraint: settings.tunnelSettings.relayConstraints.port
                            )
                            .description))
                },
                groupedContent: {
                    SegmentedListItem(
                        accessibilityIdentifier: .antiCensorship,
                        leadingAndTrailingDestination: {
                            AntiCensorshipView(
                                settingsInteractor: settingsInteractor,
                                settings: settings
                            )
                            .withCustomBackButton()
                        },
                        leading: {
                            itemFactory.leading(
                                for: .generic(
                                    title: NSLocalizedString("Anti-censorship", comment: "")
                                )
                            )
                        },
                        trailing: {
                            itemFactory.trailing(
                                for: .drillDown(title: settings.tunnelSettings.wireGuardObfuscation.state.description))
                        }
                    )
                }
            )
            .padding(.leading, UIMetrics.contentInsets.left)
            .padding(.trailing, UIMetrics.contentInsets.right)
        }
    }

    func getQuantumResistanceAlert(completion: @escaping () -> Void) -> MullvadAlert {
        MullvadAlert(
            type: .info,
            messages: [
                "This feature makes the WireGuard tunnel resistant to potential attacks from quantum computers.",
                """
                It does this by performing an extra key exchange using a quantum safe algorithm and mixing the result into WireGuard’s regular encryption. This extra step uses approximately 500 kiB of traffic every time a new tunnel is established.
                """,
            ], customView: nil,
            actions: [
                MullvadAlert.Action(type: .primary, title: "Got it!", handler: completion)
            ])
    }

    // MARK: - Quantum Resistance

    func quantumResistanceView() -> some View {
        QuantumResistanceView(isQuantumResistanceEnabled: $isQuantumResistanceEnabled)
            .id(quantumResistantTunnelLabel)
            .padding(.leading, UIMetrics.contentInsets.left)
            .padding(.trailing, UIMetrics.contentInsets.right)
    }

    // MARK: - IP version
    func IPVersionSelectionView() -> some View {
        return ForEach(Array(IPOptions.enumerated()), id: \.element.id) { index, option in
            SegmentedListItem(
                level: 1,
                isLastInList: index == IPOptions.count - 1,
                accessibilityIdentifier: option.accessibilityIdentifier,
                leading: {
                    let isSelected =
                        switch (settings.tunnelSettings.ipVersion, option.id) {
                        case (.ipv4, .ipv4): true
                        case (.ipv6, .ipv6): true
                        case (.automatic(.preferIPv4), .automatic): true
                        case (.automatic(.preferIPv6), .automatic): true
                        case _: false
                        }
                    let subtitle: String? =
                        switch (option.id, settings.tunnelSettings.ipVersionPreference) {
                        case (.automatic, .preferIPv4): NSLocalizedString("Prefer IPv4", comment: "")
                        case (.automatic, .preferIPv6): NSLocalizedString("Prefer IPv6", comment: "")
                        case _: nil
                        }

                    return itemFactory.leading(
                        for: .generic(
                            title: option.label,
                            subtitle: subtitle,
                            level: 1,
                            isSelected: isSelected))
                },
                segment: {
                    if option.id == .automatic {
                        NavigationLink {
                            ConnectionProtocolView(
                                settingsInteractor: settingsInteractor,
                                settings: settings
                            )
                            .navigationTitle("Preference")
                        } label: {
                            itemFactory.image(for: .chevron)
                                .accessibilityIdentifier("temp")
                        }
                    } else {
                        EmptyView()
                    }
                },
                onSelect: {
                    Task {
                        if option.id == .automatic {
                            settings.tunnelSettings.ipVersion = .automatic(settings.tunnelSettings.ipVersionPreference)
                        } else {
                            settings.tunnelSettings.ipVersion = option.id == .ipv4 ? .ipv4 : .ipv6
                        }
                        await settingsInteractor.tunnelManager.updateSettings(
                            [.ipVersion(settings.tunnelSettings.ipVersion)]
                        )
                    }
                }
            )
            .id(String(describing: option.id))
        }
    }

    func getIPVersionAlert(completion: @escaping () -> Void) -> MullvadAlert {
        MullvadAlert(
            type: .info,
            messages: [
                """
                This setting controls whether the app connects to VPN servers using IPv4 or IPv6. Automatic setting allows app to choose between both.
                """
            ], customView: nil,
            actions: [
                MullvadAlert.Action(type: .primary, title: "Got it!", handler: completion)
            ])
    }

    func IPVersionView() -> some View {
        VStack(alignment: .leading, spacing: 0) {
            SegmentedListItem(
                userInteraction: .enabledWithoutHighlight,
                accessibilityIdentifier: .ipVersionCell,
                leading: {
                    itemFactory.leading(for: .generic(title: NSLocalizedString("Connection protocol", comment: "")))
                },
                trailing: {
                    itemFactory.segment(
                        for: .info(onSelect: {
                            alert = getIPVersionAlert(completion: { alert = nil })
                        })
                    )
                    // Align this info button with the quantum resistance section one
                    .padding(.trailing, UIMetrics.contentInsets.right + 6)
                },
                segment: {
                    itemFactory.segment(
                        for: .expand(
                            isExpanded: $ipSectionIsExpanded.wrappedValue,
                            onSelect: {
                                withAnimation(.default.speed(3)) {
                                    $ipSectionIsExpanded.wrappedValue.toggle()
                                }
                            }))
                },
                groupedContent: {
                    $ipSectionIsExpanded.wrappedValue ? IPVersionSelectionView() : nil
                }
            )
            .mullvadAlert(item: $alert)
            .padding(.leading, UIMetrics.contentInsets.left)
            .padding(.trailing, UIMetrics.contentInsets.right)
        }
    }
}
