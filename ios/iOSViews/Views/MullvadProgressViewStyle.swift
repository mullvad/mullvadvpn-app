import SwiftUI

public struct MullvadProgressViewStyle: ProgressViewStyle {
    public let size: CGFloat

    public init(size: CGFloat = 48) {
        self.size = size
    }

    @State public var isAnimating = false
    public func makeBody(configuration: Configuration) -> some View {
        Image.mullvadIconSpinner
            .resizable()
            .frame(maxWidth: size, maxHeight: size)
            .aspectRatio(contentMode: .fit)
            .rotationEffect(.degrees(isAnimating ? 360 : 0))
            .onAppear {
                withAnimation(
                    .linear(duration: 0.6).repeatForever(autoreverses: false)
                ) {
                    isAnimating = true
                }
            }
    }
}

#Preview {
    ProgressView()
        .progressViewStyle(MullvadProgressViewStyle())
        .background(Color.mullvadBackground)
}
