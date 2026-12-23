import SwiftUI

extension Color {
    private static let mullvadPrimaryColor = MullvadBlue.base
    private static let mullvadSecondaryColor = MullvadDarkBlue.base
    private static let mullvadWarningColor = UIColor.warningColor.color
    public static let mullvadDangerColor = UIColor.dangerColor.color
    public static let mullvadSuccessColor = UIColor.successColor.color

    public static let mullvadBackground: Color = .mullvadSecondaryColor
    public static let mullvadContainerBackground: Color = MullvadDarkBlue._10
    public static let mullvadDarkBackground: Color = MullvadDarkBlue._50
    public static let mullvadTextPrimary: Color = UIColor.primaryTextColor.color
    public static let mullvadTextSecondary: Color = MullvadWhite._60
    public static let mullvadTextPrimaryDisabled: Color = .mullvadTextPrimary.opacity(
        0.2
    )
    public static let secondaryTextColor: Color = UIColor.secondaryTextColor.color

    private enum MullvadBlue {
        static let base: Color = .init(red: 0.16, green: 0.3, blue: 0.45)
        static let _10: Color = .init(red: 0.11, green: 0.19, blue: 0.29)
        static let _20: Color = .init(red: 0.11, green: 0.2, blue: 0.31)
        static let _40: Color = .init(red: 0.12, green: 0.23, blue: 0.34)
        static let _50: Color = .init(red: 0.11, green: 0.2, blue: 0.31)
        static let _60: Color = .init(red: 0.14, green: 0.25, blue: 0.38)
        static let _80: Color = .init(red: 0.15, green: 0.28, blue: 0.42)
    }

    private enum MullvadDarkBlue {
        static let base: Color = .init(red: 0.10, green: 0.18, blue: 0.27)
        static let _50: Color = .init(red: 0.1, green: 0.15, blue: 0.22)
        static let _10: Color = .init(red: 0.06, green: 0.09, blue: 0.14)
        static let _10_alpha80: Color = MullvadDarkBlue._10.opacity(
            0.8
        )
    }

    private enum MullvadRed {
        static let base: Color = .init(red: 0.89, green: 0.25, blue: 0.22)
    }

    private enum MullvadGreen {
        static let base: Color = .init(red: 0.27, green: 0.68, blue: 0.3)
    }

    private enum MullvadYellow {
        static let base: Color = .init(red: 1, green: 0.84, blue: 0.14)
    }

    private enum MullvadWhiteOnDarkBlue {
        static let _5: Color = .init(red: 0.15, green: 0.22, blue: 0.31)
    }

    private enum MullvadWhite {
        static let _100: Color = .white
        static let _80: Color = _100.opacity(0.8)
        static let _60: Color = _100.opacity(0.6)
        static let _40: Color = _100.opacity(0.4)
        static let _20: Color = _100.opacity(0.2)
    }

    public enum MullvadActionBox {
        public static let border: Color = .mullvadPrimaryColor
    }

    public enum MullvadText {
        public static let inputPlaceholder: Color = MullvadWhite._60
        public static let disabled: Color = MullvadWhite._20
        public static let onBackground: Color = MullvadWhite._60
        public static let onBackgroundEmphasis100: Color = MullvadWhite._100
    }

    public enum MullvadButton {
        public static let primary: Color = .mullvadPrimaryColor
        public static let primaryPressed = Color(red: 0.12, green: 0.23, blue: 0.34)
        public static let primaryDisabled = primaryPressed
        public static let danger: Color = .mullvadDangerColor
        public static let dangerPressed = Color(red: 0.42, green: 0.21, blue: 0.25)
        public static let dangerDisabled = dangerPressed
        public static let positive: Color = .mullvadSuccessColor
        public static let positivePressed = Color(red: 0.16, green: 0.38, blue: 0.28)
        public static let positiveDisabled = positivePressed
    }

    public enum MullvadList {
        public static let separator: Color = .mullvadSecondaryColor
        public static let background: Color = .mullvadPrimaryColor
        public enum Item {
            public static let parent: Color = .mullvadPrimaryColor
            public static let level1 = Color.MullvadBlue._60
            public static let level2 = Color.MullvadBlue._40
            public static let level3 = Color.MullvadBlue._20
            public static let level4 = Color.MullvadBlue._10
        }
    }

    public enum MullvadTextField {
        public static let background: Color = .MullvadBlue._40
        public static let backgroundDisabled: Color = .MullvadWhiteOnDarkBlue._5
        public static let backgroundSuggestion: Color = .MullvadBlue._80
        public static let inputPlaceholder: Color = MullvadText.inputPlaceholder
        public static let textDisabled: Color = MullvadText.disabled
        public static let textInput: Color = MullvadText.onBackgroundEmphasis100
        public static let label: Color = MullvadText.onBackgroundEmphasis100
        public static let border: Color = .MullvadOpacities.chalk40
        public static let borderFocused: Color = .MullvadNewGraphicalProfile.chalk
        public static let borderError: Color = .MullvadNewGraphicalProfile.red
        public static let borderDisabled: Color = .clear
    }

    public enum MullvadDashboard {
        public static let background: Color = MullvadDarkBlue._10_alpha80
    }

    public enum MullvadSuggestionsDropdown {
        public static let foregroundColor: Color = .mullvadTextPrimary
        public static let separator: Color = .MullvadOpacities.chalk40
        public static let background: Color = .MullvadBlue._80
    }

    public enum MullvadLogView {
        public static let backgroundColor = Color(red: 0.12, green: 0.12, blue: 0.12, opacity: 1)
        public static let foregroundColor = Color.white
    }

    public enum MullvadHeaderBar {
        public static let defaultBackgroundColor = mullvadSecondaryColor
        public static let unsecuredBackgroundColor = mullvadDangerColor
        public static let securedBackgroundColor = mullvadSuccessColor
        public static let dividerColor = mullvadSecondaryColor
        public static let brandNameColor = Color.MullvadWhite._80
        public static let buttonColor = Color.MullvadWhite._80
    }

    public enum NavigationBar {
        public static let button = Color.MullvadWhite._80
    }

    public enum InAppNotification {
        public enum Indicator {
            public static let error = mullvadDangerColor
            public static let success = mullvadSuccessColor
            public static let warning = mullvadWarningColor
        }

        public static let title = MullvadWhite._100
        public static let bodyText = MullvadWhite._60
        public static let bodyTextEmphasised = MullvadWhite._100
        public static let actionButton = MullvadWhite._80
    }

    public enum MullvadOther {
        public static let divider: Color = MullvadWhite._20
    }

    private enum MullvadOpacities {
        static let chalk40: Color = .MullvadNewGraphicalProfile.chalk.opacity(
            0.4
        )
    }

    private enum MullvadNewGraphicalProfile {
        static let red: Color = .init(red: 0.92, green: 0.36, blue: 0.25)
        static let chalk: Color = .init(red: 0.97, green: 0.97, blue: 0.95)
        static let dark: Color = .init(red: 0.31, green: 0.29, blue: 0.29)
    }

}
