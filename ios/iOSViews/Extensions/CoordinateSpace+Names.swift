import SwiftUI

@MainActor
extension CoordinateSpace {
    public static let multihopSelection: CoordinateSpace = NamedCoordinateSpace.multihopSelection.coordinateSpace
    public static let exitLocationScroll: CoordinateSpace = NamedCoordinateSpace.exitLocationScroll.coordinateSpace
}

@MainActor
extension NamedCoordinateSpace {
    public static let multihopSelection: NamedCoordinateSpace = .named(
        UUID()
    )
    public static let exitLocationScroll: NamedCoordinateSpace = .named(
        UUID()
    )
}
