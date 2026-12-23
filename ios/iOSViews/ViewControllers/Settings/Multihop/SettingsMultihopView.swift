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

public struct SettingsMultihopView: View {
    @StateObject var viewModel: MultihopTunnelSettingsViewModel
    @State private var alert: MullvadAlert?
    private let itemFactory = SegmentedListItemFactory()

    public init(viewModel: @autoclosure @escaping () -> MultihopTunnelSettingsViewModel) {
        self._viewModel = StateObject(wrappedValue: viewModel())
    }

    private struct OptionSpec: Identifiable {
        let id: MultihopState
        let label: String
        let accessibilityIdentifier: AccessibilityIdentifier
        let customView: AnyView?
    }

    private let options: [OptionSpec] = [
        .init(
            id: .whenNeeded,
            label: MultihopState.whenNeeded.description,
            accessibilityIdentifier: .multihopState(MultihopState.whenNeeded.description),
            customView: AnyView(WhenNeededAlert())
        ),
        .init(
            id: .always,
            label: MultihopState.always.description,
            accessibilityIdentifier: .multihopState(MultihopState.always.description),
            customView: nil
        ),
        .init(
            id: .never,
            label: MultihopState.never.description,
            accessibilityIdentifier: .multihopState(MultihopState.never.description),
            customView: nil
        ),
    ]

    public var body: some View {
        SettingsContainerView {
            VStack(alignment: .leading, spacing: 8) {
                if viewModel.automaticRoutingIsActive {
                    AutomaticLocationNotice()
                        .padding(
                            EdgeInsets(
                                top: 0,
                                leading: UIMetrics.contentInsets.toEdgeInsets.leading,
                                bottom: 16,
                                trailing: UIMetrics.contentInsets.toEdgeInsets.trailing
                            )
                        )
                }

                SettingsInfoView {
                    SettingsInfoPageView(
                        text: NSLocalizedString(
                            "Multihop routes your traffic into one WireGuard server and out another, "
                                + "making it harder to trace. This results in increased latency but increases "
                                + "anonymity online. Multihop has three different modes to choose between: "
                                + "When needed, Always, and Never.",
                            comment: ""
                        ),
                        image: .multihopIllustrationGeneral
                    )
                    SettingsInfoPageView(
                        image: .multihopIllustrationWhenNeeded,
                    ) {
                        WhenNeededPage()
                    }
                    SettingsInfoPageView(
                        image: .multihopIllustrationAlways,
                    ) {
                        AlwaysPage()
                    }
                    SettingsInfoPageView(
                        image: .multihopIllustrationNever,
                    ) {
                        NeverPage()
                    }
                }

                VStack(spacing: 0) {
                    SegmentedListItem(
                        isLastInList: false,
                        userInteraction: .enabledWithoutHighlight,
                        leading: {
                            itemFactory.leading(for: .generic(title: NSLocalizedString("Mode", comment: "")))
                        },
                        groupedContent: {
                            ForEach(Array(options.enumerated()), id: \.element.id) { index, option in
                                SegmentedListItem(
                                    level: 1,
                                    isLastInList: index == options.count - 1,
                                    accessibilityIdentifier: option.accessibilityIdentifier,
                                    leading: {
                                        itemFactory.leading(
                                            for: .generic(
                                                title: option.label,
                                                level: 1,
                                                isSelected: viewModel.multihopState == option.id
                                            )
                                        )
                                    },
                                    segment: {
                                        if let customView = option.customView {
                                            itemFactory.segment(
                                                for: .info(onSelect: {
                                                    alert = getInfoAlert(for: customView) { alert = nil }
                                                })
                                            )
                                        }
                                    },
                                    onSelect: {
                                        viewModel.evaluate(setting: option.id)
                                    }
                                )
                            }
                        }
                    )
                }
                .padding(.leading, UIMetrics.contentInsets.left)
                .padding(.trailing, UIMetrics.contentInsets.right)
            }
        }
        .mullvadAlert(item: $alert)
    }

    private func getInfoAlert(for customView: AnyView, completion: @escaping () -> Void) -> MullvadAlert {
        MullvadAlert(
            type: .info,
            customView: customView,
            actions: [
                MullvadAlert.Action(
                    type: .primary,
                    title: "Got it!",
                    handler: completion
                )
            ]
        )
    }
}

extension SettingsMultihopView {

    private struct WhenNeededPage: View {
        var body: some View {
            VStack(alignment: .leading) {
                Text("When needed")
                    .fontWeight(.bold)
                VStack(alignment: .leading, spacing: 16) {
                    Text(
                        NSLocalizedString(
                            "Not all our locations/servers support every feature in the app. "
                                + "If your selected location/server doesn’t support the features you’ve enabled, "
                                + "the app will automatically multihop via a compatible server.",
                            comment: ""
                        )
                    )
                    Text("This ensures your connection does not get blocked due to incompatible settings.")
                    Text(
                        "This will be indicated by the \(UIImage.Multihop.whenNeeded.scaledIcon(fromBaseSize: 14, to: .subheadline, offset: .init(x: 0, y: 2))) symbol"
                    )
                    .accessibilityLabel("This will be indicated by the “Multihop when needed“ symbol")
                }

            }
            .font(.mullvadTiny)
            .foregroundStyle(Color.mullvadTextSecondary)
        }
    }

    private struct AlwaysPage: View {
        var body: some View {
            VStack(alignment: .leading) {
                Text("Always")
                    .fontWeight(.bold)
                Text(
                    NSLocalizedString(
                        "Multihop is enabled. Your connection is routed through an entry server before "
                            + "exiting through the selected location.",
                        comment: ""
                    )
                )
            }
            .font(.mullvadTiny)
            .foregroundStyle(Color.mullvadTextSecondary)
        }
    }

    private struct NeverPage: View {
        var body: some View {
            VStack(alignment: .leading) {
                Text("Never")
                    .fontWeight(.bold)
                Text(
                    NSLocalizedString(
                        "Multihop is disabled. Your selected location must support all active settings in "
                            + "order to establish a connection.",
                        comment: ""
                    )
                )
            }
            .font(.mullvadTiny)
            .foregroundStyle(Color.mullvadTextSecondary)
        }
    }

    private struct WhenNeededAlert: View {
        var body: some View {
            VStack(alignment: .leading, spacing: 16) {
                Text(
                    NSLocalizedString(
                        "Not all our locations/servers support every feature in the app. "
                            + "If your selected location/server doesn’t support the features you’ve enabled, "
                            + "the app will automatically multihop via a compatible server.",
                        comment: ""
                    )
                )
                Text("This ensures your connection does not get blocked due to incompatible settings.")
                Text(
                    "This will be indicated by the \(UIImage.Multihop.whenNeeded.scaledIcon(fromBaseSize: 15, to: .body, offset: .init(x: 0, y: 2))) symbol."
                )
                .accessibilityLabel("This will be indicated by the “Multihop when needed“ symbol")
                Text(
                    NSLocalizedString(
                        "Attention: This will ignore filter settings for the entry server that is "
                            + "being automatically selected.",
                        comment: ""
                    )
                )
            }
            .font(.mullvadSmall)
            .foregroundStyle(Color.mullvadTextSecondary)
        }
    }

    struct AutomaticLocationNotice: View {
        var body: some View {
            HStack(alignment: .center, spacing: 8) {
                UIImage.Multihop.whenNeeded.scaledIcon(fromBaseSize: 18, to: .subheadline, offset: .init(x: 0, y: 2))
                Text("An additional server is used to match your settings for your selected location")
            }
            .font(.mullvadTinySemiBold)
            .foregroundColor(Color.mullvadTextSecondary)
        }
    }
}
