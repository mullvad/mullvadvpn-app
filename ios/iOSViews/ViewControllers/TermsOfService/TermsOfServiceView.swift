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

public struct TermsOfServiceView: View {
    public var agreeToTermsAndServices: (() -> Void)?
    let padding = EdgeInsets(top: 24, leading: 16, bottom: 24, trailing: 16)
    @ScaledMetric(relativeTo: .footnote)
    var imageHeight = 20

    let termsOfService = LocalizedStringKey(
        """
        You have a right to privacy. That’s why we never store activity logs, don’t ask for personal \
        information, and encourage anonymous payments.

        In some situations, as outlined in our privacy policy, we might process personal data that you \
        choose to send, for example if you email us.

        We strongly believe in retaining as little data as possible because we want you to remain anonymous.
        """)

    let privacyPolicyText = NSLocalizedString("privacy policy", comment: "").localizedCapitalized

    public init(agreeToTermsAndServices: (() -> Void)? = nil) {
        self.agreeToTermsAndServices = agreeToTermsAndServices
    }
    var scrollableContent: some View {
        ScrollView {
            Text(LocalizedStringKey("Do you agree to remaining anonymous?"))
                .font(.mullvadLarge)
                .foregroundStyle(.white)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.bottom, 16)
            Text(termsOfService)
                .font(.mullvadSmall)
                .foregroundStyle(Color.secondaryTextColor)
        }
        .padding(padding)
    }

    public var body: some View {
        VStack(alignment: .leading) {
            scrollableContent.scrollBounceBehavior(.basedOnSize)
            HStack {
                Text(
                    LocalizedStringKey(
                        stringLiteral:
                            "[\(privacyPolicyText)](\(ApplicationConfiguration.privacyPolicyLink()))"
                    )
                )
                .font(.mullvadSmall)
                .underline(true, color: .white)
                .foregroundStyle(.white)
                .tint(.white)
                Image(uiImage: UIImage.iconExtLink)
                    .resizable()
                    .scaledToFit()
                    .frame(height: imageHeight)
                    .foregroundStyle(.white)
            }
            .padding(padding)
            MullvadButton(
                text: LocalizedStringKey("Agree and continue"),
                style: .primary,
                action: agreeToTermsAndServices ?? {}
            )
            .accessibilityIdentifier(AccessibilityIdentifier.agreeButton.asString)
            .padding(padding)
            .background(Color(UIColor.secondaryColor))
        }
        .background(Color(UIColor.primaryColor))
    }
}

#Preview {
    TermsOfServiceView()
        .frame(maxWidth: .infinity, maxHeight: .infinity)
}
