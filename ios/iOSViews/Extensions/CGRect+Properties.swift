import Foundation

extension CGRect {
    public var center: CGPoint {
        CGPoint(x: midX, y: midY)
    }

    public var topCenter: CGPoint {
        CGPoint(x: midX, y: minY)
    }

    public var bottomCenter: CGPoint {
        CGPoint(x: midX, y: maxY)
    }
}
