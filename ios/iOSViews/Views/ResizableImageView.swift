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

public struct ResizableImageView: View {
    public enum Dimension {
        case width(CGFloat)
        case height(CGFloat)
    }

    public let image: Image
    public let dimension: Dimension?
    public let tint: Color?

    @ScaledMetric(relativeTo: .body)
    private var dynamicScale = 1.0

    public init(image: Image, dimension: Dimension? = nil, tint: Color? = nil) {
        self.image = image
        self.dimension = dimension
        self.tint = tint
    }

    public var body: some View {
        image
            .resizable()
            .ifLet(
                tint,
                { image, tint in
                    image
                        .renderingMode(.template)
                        .foregroundStyle(tint)
                }
            )
            .aspectRatio(contentMode: .fit)
            .modifier(
                FrameModifier(
                    dimension: dimension,
                    scale: dynamicScale
                )
            )
    }
}

private struct FrameModifier: ViewModifier {
    let dimension: ResizableImageView.Dimension?
    let scale: CGFloat

    func body(content: Content) -> some View {
        switch dimension {
        case .width(let width):
            content.frame(width: width * scale)

        case .height(let height):
            content.frame(height: height * scale)

        case nil:
            content
                .aspectRatio(contentMode: .fit)
        }
    }
}

#Preview("ResizableBannerView", traits: .sizeThatFitsLayout) {
    VStack(spacing: 0) {
        ResizableImageView(image: .mullvadIconInfo, dimension: .width(48))
        ResizableImageView(
            image: Image(.ianSolutionIllustration),
            dimension: .width(.infinity))
        ResizableImageView(image: .mullvadIconInfo)
    }
    .background(Color.gray.opacity(0.2))
}
