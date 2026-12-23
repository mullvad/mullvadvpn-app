import SwiftUI

extension Font {
    public static var mullvadBig: Font { .largeTitle.bold() }
    public static var mullvadLarge: Font { .title.bold() }
    public static var mullvadMedium: Font { .title3.weight(.semibold) }
    public static var mullvadSmall: Font { .body }
    public static var mullvadSmallSemiBold: Font { mullvadSmall.weight(.semibold) }
    public static var mullvadTiny: Font { .subheadline }
    public static var mullvadTinySemiBold: Font { .mullvadTiny.weight(.semibold) }
    public static var mullvadMini: Font { .footnote }
    public static var mullvadMiniSemiBold: Font { mullvadMini.weight(.semibold) }
    public static var mullvadMicro: Font { .caption2 }
    public static var mullvadMicroSemiBold: Font { mullvadMicro.weight(.semibold) }
}

extension UIFont {
    public static var mullvadBig: UIFont { .preferredFont(forTextStyle: .largeTitle, weight: .bold) }
    public static var mullvadLarge: UIFont { .preferredFont(forTextStyle: .title1, weight: .bold) }
    public static var mullvadMedium: UIFont { .preferredFont(forTextStyle: .title3, weight: .semibold) }
    public static var mullvadSmall: UIFont { .preferredFont(forTextStyle: .body) }
    public static var mullvadSmallSemiBold: UIFont { .preferredFont(forTextStyle: .body, weight: .semibold) }
    public static var mullvadTiny: UIFont { .preferredFont(forTextStyle: .subheadline) }
    public static var mullvadTinySemiBold: UIFont { .preferredFont(forTextStyle: .subheadline, weight: .semibold) }
    public static var mullvadMini: UIFont { .preferredFont(forTextStyle: .footnote) }
    public static var mullvadMiniSemiBold: UIFont { .preferredFont(forTextStyle: .footnote, weight: .semibold) }
    public static var mullvadMicro: UIFont { .preferredFont(forTextStyle: .caption2) }
    public static var mullvadMicroSemiBold: UIFont { .preferredFont(forTextStyle: .caption2, weight: .semibold) }
}
