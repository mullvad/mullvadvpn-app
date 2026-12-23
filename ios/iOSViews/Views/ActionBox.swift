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

public struct ActionBox: View {
    public init(
        isChecked: Binding<Bool>,
        toggleTitle: LocalizedStringKey,
        additionalInfo: AdditionalInfo? = nil,
        action: Action? = nil
    ) {
        self._isChecked = isChecked
        self.toggleTitle = toggleTitle
        self.additionalInfo = additionalInfo
        self.action = action
    }

    public struct Action {
        public init(
            onAction: @escaping () -> Void,
            label: LocalizedStringKey
        ) {
            self.onAction = onAction
            self.label = label
        }

        public let onAction: () -> Void
        public let label: LocalizedStringKey
    }

    public struct AdditionalInfo {
        public init(
            warningTitle: LocalizedStringKey,
            warningMessage: LocalizedStringKey
        ) {
            self.warningTitle = warningTitle
            self.warningMessage = warningMessage
        }

        public var warningTitle: LocalizedStringKey
        public var warningMessage: LocalizedStringKey
    }

    @Binding public var isChecked: Bool
    @State private var isExpanded = false
    public let toggleTitle: LocalizedStringKey
    public var additionalInfo: AdditionalInfo?
    public var action: Action?

    public var body: some View {
        VStack(alignment: .leading) {
            Button {
                withAnimation {
                    isChecked.toggle()
                }
            } label: {
                HStack {
                    Toggle("", isOn: $isChecked.animation())
                        .toggleStyle(CheckboxToggleStyle(accessibilityId: .checkbox))
                    Text(toggleTitle)
                        .font(.mullvadTiny)
                        .foregroundStyle(Color.mullvadTextPrimary)
                        .multilineTextAlignment(.leading)
                    Spacer()
                }
            }
            if let additionalInfo, isChecked {
                VStack(alignment: .leading) {
                    Button {
                        withAnimation {
                            isExpanded.toggle()
                        }
                    } label: {
                        HStack {
                            Image.mullvadIconWarning
                            Text(additionalInfo.warningTitle)
                                .font(Font.mullvadTinySemiBold)
                                .foregroundStyle(Color.mullvadTextPrimary)
                                .multilineTextAlignment(.leading)
                            Spacer()
                            Button {
                                withAnimation {
                                    isExpanded.toggle()
                                }
                            } label: {
                                Image.mullvadIconChevron
                                    .rotationEffect(
                                        .degrees(
                                            isExpanded ? -90 : 90
                                        )
                                    )
                            }
                        }
                    }
                    if isExpanded {
                        Text(additionalInfo.warningMessage)
                            .font(Font.mullvadTiny)
                            .foregroundStyle(Color.mullvadTextPrimary)
                        if let action {
                            MullvadButton(
                                text: action.label,
                                style: .primary,
                                action: action.onAction
                            )
                        }
                    }
                }
                .padding(8)
                .background(Color.mullvadDarkBackground)
                .cornerRadius(UIMetrics.ActionBox.cornerRadius)
            }
        }
        .geometryGroup()
        .padding(8)
        .background(Color.mullvadBackground)
        .cornerRadius(UIMetrics.ActionBox.cornerRadius)
        .overlay(
            RoundedRectangle(cornerRadius: UIMetrics.ActionBox.cornerRadius)
                .stroke(Color.MullvadActionBox.border, lineWidth: 1)
        )
    }
}

#Preview {
    @Previewable @State var isChecked: Bool = false
    @Previewable @State var isChecked2: Bool = false
    @Previewable @State var isChecked3: Bool = false
    var privacyPolicyLink: AttributedString = {
        var result = AttributedString(localized: "privacy policy")
        result.link = .init(string: "https://mullvad.net")
        result.foregroundColor = .white
        result.font = Font.mullvadTinySemiBold
        result.underlineStyle = .single
        return result
    }()
    VStack {
        Spacer()
        ActionBox(
            isChecked: $isChecked,
            toggleTitle: "By checking this box I agree to the risks involved with proceeding with this action.",
            additionalInfo: .init(
                warningTitle: "This impacts your anonymity",
                warningMessage:
                    """
                    The Internet traffic in the excluded applications will not go through
                    the VPN. Your own IP address will be exposed. 
                    When you exclude some apps, other apps may be unintentionally excluded too.
                    """),
            action: .init(onAction: {}, label: "Action")
        )
        ActionBox(
            isChecked: $isChecked2,
            toggleTitle: "By checking this box I agree to the risks involved with proceeding with this action.",
            additionalInfo: .init(
                warningTitle: "This impacts your anonymity",
                warningMessage:
                    "By attaching your account token it links this report to your account, which helps us resolve your issue quicker. All reports are automatically deleted after a period of time. For details, please see our \(privacyPolicyLink)"
            ),
        )
        ActionBox(
            isChecked: $isChecked3,
            toggleTitle: "By checking this box I agree to the risks involved with proceeding with this action."
        )
        Spacer()
    }
    .padding()
    .background(Color.mullvadBackground)
}
