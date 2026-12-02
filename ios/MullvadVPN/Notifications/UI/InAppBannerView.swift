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

struct InAppBannerView: View {
    
    enum TrailingItem {
        case close
    }
    
    var title: String
    var message: AttributedString
    var style: NotificationBannerStyle = .error
    var trailingItem: TrailingItem?

    var body: some View {
        HStack {
            content
            if let trailingItem {
                trailingView(for: trailingItem)
            }
        }
        .padding(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))
        .background(BlurView(style: .dark))
    }
    
    @ViewBuilder
    var content: some View {
        VStack {
            HStack {
                // TODO: finetune the spacing around this
                Circle()
                    .foregroundStyle(style.color)
                    .frame(width: 10.5)
                //Spacer().frame(width: 18)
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
    
    func trailingView(for item: TrailingItem) -> some View {
        switch item {
        case .close:
            VStack {
                ResizableImageView(image: Image.mullvadIconClose)
                    .frame(width: 18, height: 18)
            }
        }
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
}


#Preview {
    InAppBannerView(
        title: "TITLE",
        message: "Some kind of error occurred, please proceed to fix this.",
        style: .error,
        trailingItem: .close
    )
}
