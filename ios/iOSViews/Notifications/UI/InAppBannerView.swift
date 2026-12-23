// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

// the SwiftUI implementation of NotificationBannerView. Perhaps it will usurp its predecessor's name by the time it is complete?

import MullvadTypes
import SwiftUI

public struct InAppBannerView: View {
    public init(
        title: String,
        message: AttributedString,
        style: NotificationBannerStyle = .error,
        trailingItem: TrailingItem? = nil,
        onTap: (() -> Void)? = nil
    ) {
        self.title = title
        self.message = message
        self.style = style
        self.trailingItem = trailingItem
        self.onTap = onTap
    }

    public enum TrailingItem {
        case close((() -> Void)?)
    }

    public var title: String
    public var message: AttributedString
    public var style: NotificationBannerStyle = .error
    public var trailingItem: TrailingItem?
    public var onTap: (() -> Void)?

    private var tap: some Gesture {
        TapGesture(count: 1).onEnded { _ in
            self.onTap?()
        }
    }

    public var body: some View {
        HStack {
            content
            if let trailingItem {
                trailingView(for: trailingItem)
            }
        }
        .padding(
            EdgeInsets(
                top: 8,
                leading: 16,
                bottom: 8,
                // if there is a trailing button, allow it to encroach into the right padding by 13pt
                trailing: trailingItem == nil ? 16 : 3
            )
        )
        .background(BlurView(style: .dark))
        .gesture(tap)
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder
    public var content: some View {
        VStack {
            HStack {
                Circle()
                    .foregroundStyle(style.color)
                    .frame(width: 10.5)
                    .accessibilityValue(style.accessibilityValue)
                Text(title)
                    .lineLimit(1)
                    .font(.mullvadTinySemiBold)
                    .foregroundStyle(Color.InAppNotification.title)
                Spacer()
            }
            HStack {
                Spacer().frame(width: 18)
                Text(message)
                    .multilineTextAlignment(.leading)
                    .font(.mullvadTiny)
                    .foregroundStyle(Color.InAppNotification.bodyText)

                Spacer()

            }
        }
    }

    public func trailingView(for item: TrailingItem) -> some View {
        switch item {
        case .close(let handler):
            VStack {
                Button {
                    handler?()
                } label: {
                    ResizableImageView(image: Image.mullvadIconClose)
                        .frame(width: 18, height: 18)
                        .padding(13)
                }
            }
        }
    }

    public static func fromNotification(_ notification: InAppNotificationDescriptor) -> InAppBannerView {
        return InAppBannerView(
            title: notification.title,
            message: notification.body.styledForNotificationCopy,
            style: notification.style,
            // assumption: all actions are a close button with a handler.
            // If other buttons are brought in, this will need to be extended.
            trailingItem: notification.button.map { .close($0.handler) },
            onTap: notification.tapAction.flatMap { $0.handler }
        )
    }
}

private extension AttributedString {
    var styledForNotificationCopy: AttributedString {
        var copy = self
        for run in copy.runs {
            if run.inlinePresentationIntent == .stronglyEmphasized {
                copy[run.range].foregroundColor = Color.InAppNotification.bodyTextEmphasised
            }
        }
        return copy
    }
}

private extension NotificationBannerStyle {
    var color: Color {
        switch self {
        case .success:
            return Color.InAppNotification.Indicator.success
        case .warning:
            return Color.InAppNotification.Indicator.warning
        case .error:
            return Color.InAppNotification.Indicator.error
        }
    }

    var accessibilityValue: LocalizedStringKey {
        switch self {
        case .success: "Success"
        case .warning: "Warning"
        case .error: "Error"
        }
    }
}

#Preview {
    InAppBannerView(
        title: "TITLE",
        message: "Some kind of error occurred, please proceed to fix this.",
        style: .error,
        trailingItem: .close({ print("Close!") }),
        onTap: { print("Tap!") }
    )
}
