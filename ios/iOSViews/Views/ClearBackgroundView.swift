import SwiftUI

public struct ClearBackgroundView: UIViewRepresentable {
    public init() {}

    public func makeUIView(context: Context) -> UIView {
        return InnerView()
    }

    public func updateUIView(_ uiView: UIView, context: Context) {}

    private class InnerView: UIView {
        override func didMoveToWindow() {
            super.didMoveToWindow()

            superview?.superview?.backgroundColor = .init(red: 0, green: 0, blue: 0, alpha: 0.5)
        }
    }
}
