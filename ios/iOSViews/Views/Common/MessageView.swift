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

public struct MessageView: View {
    public init(
        message: Message,
        font: Font = .mullvadTiny
    ) {
        self.message = message
        self.font = font
    }

    public let message: Message
    public var font: Font = .mullvadTiny
    @ScaledMetric public var iconSize = 18.0

    public var body: some View {
        HStack(spacing: 4.0) {
            iconView
            Text(message.text)
                .font(font)
                .foregroundStyle(message.appearance.foregroundColor)

            Spacer()
        }
    }

    @ViewBuilder
    private var iconView: some View {
        switch message.appearance.icon {
        case .none:
            EmptyView()

        case .image(let image):
            ResizableImageView(image: image, dimension: .width(iconSize))

        case .loading:
            ProgressView()
                .progressViewStyle(MullvadProgressViewStyle(size: iconSize))
        }
    }
}

extension MessageView {
    public struct Message {
        public init(
            text: LocalizedStringKey,
            appearance: Appearance
        ) {
            self.text = text
            self.appearance = appearance
        }

        public let text: LocalizedStringKey
        public let appearance: Appearance

        public enum Icon: Equatable, Sendable {
            case none
            case image(Image)
            case loading
        }

        public struct Appearance: Sendable {
            public init(
                foregroundColor: Color,
                icon: Icon
            ) {
                self.foregroundColor = foregroundColor
                self.icon = icon
            }

            public let foregroundColor: Color
            public let icon: Icon

            public static let note: Self = .init(
                foregroundColor: .mullvadTextSecondary,
                icon: .none
            )

            public static let info: Self = .init(
                foregroundColor: .mullvadTextPrimary,
                icon: .image(Image.mullvadIconInfo)
            )

            public static let success: Self = .init(
                foregroundColor: .mullvadTextPrimary,
                icon: .image(Image.mullvadIconSuccess)
            )

            public static let error: Self = .init(
                foregroundColor: .mullvadTextPrimary,
                icon: .image(Image.mullvadIconError)
            )

            public static let loading: Self = .init(
                foregroundColor: .mullvadTextPrimary,
                icon: .loading
            )
        }
    }
}

#Preview {
    VStack {
        MessageView(
            message: .init(text: "Supporting text", appearance: .info)
        ).environment(\.dynamicTypeSize, .accessibility3)

        MessageView(message: .init(text: "Error text", appearance: .error))
        MessageView(message: .init(text: "Success text", appearance: .success))
        MessageView(message: .init(text: "Loading...", appearance: .loading))
    }
    .padding()
    .background(Color.mullvadBackground)

}
