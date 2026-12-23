// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import UIKit

extension UIColor {
    enum AccountTextField {
        enum NormalState {
            static let borderColor = secondaryColor
            static let textColor = primaryColor
            static let backgroundColor = UIColor.white
        }

        enum ErrorState {
            static let borderColor = dangerColor.withAlphaComponent(0.4)
            static let textColor = dangerColor
            static let backgroundColor = UIColor.white
        }

        enum AuthenticatingState {
            static let borderColor = secondaryColor
            static let textColor = primaryColor
            static let backgroundColor = UIColor.white.withAlphaComponent(0.4)
        }
    }

    public enum TextField {
        public static let placeholderTextColor = UIColor(red: 0.16, green: 0.30, blue: 0.45, alpha: 0.40)
        public static let inactivePlaceholderTextColor = UIColor(white: 1.0, alpha: 0.4)
        public static let textColor = UIColor(red: 0.16, green: 0.30, blue: 0.45, alpha: 1.0)
        public static let inactiveTextColor = UIColor.white
        public static let backgroundColor = UIColor.white
        public static let inactiveBackgroundColor = UIColor(white: 1.0, alpha: 0.1)
        public static let invalidInputTextColor = UIColor.dangerColor
    }

    public enum SearchTextField {
        public static let placeholderTextColor = TextField.placeholderTextColor
        public static let inactivePlaceholderTextColor = TextField.inactivePlaceholderTextColor
        public static let textColor = TextField.textColor
        public static let inactiveTextColor = TextField.inactiveTextColor
        public static let backgroundColor = TextField.backgroundColor
        public static let inactiveBackgroundColor = TextField.inactiveBackgroundColor
        public static let leftViewTintColor = UIColor.primaryColor
        public static let inactiveLeftViewTintColor = UIColor.white
    }

    public enum AppButton {
        public static let normalTitleColor = UIColor.white
        public static let highlightedTitleColor = UIColor.lightGray
        public static let disabledTitleColor = UIColor.white.withAlphaComponent(0.2)
    }

    public enum Switch {
        public static let borderColor = UIColor(white: 1.0, alpha: 0.8)
        public static let onThumbColor = successColor
        public static let offThumbColor = dangerColor
    }

    // Relay availability indicator view
    enum RelayStatusIndicator {
        static let activeColor = successColor.withAlphaComponent(0.9)
        static let inactiveColor = dangerColor.withAlphaComponent(0.95)
        static let highlightColor = UIColor.white
    }

    enum MainSplitView {
        static let dividerColor = UIColor.black
    }

    // Navigation bars
    public enum NavigationBar {
        public static let buttonColor = UIColor(white: 1.0, alpha: 0.8)
        public static let backButtonTitleColor = UIColor.white
        public static let titleColor = UIColor.white
        public static let promptColor = UIColor.white
    }

    // Heading displayed below the navigation bar.
    public enum ContentHeading {
        public static let textColor = UIColor(white: 1.0, alpha: 0.6)
        public static let linkColor = UIColor.white
    }

    // Cells
    public enum Cell {
        public enum Background {
            public static let indentationLevelZero = UIColor(red: 0.14, green: 0.25, blue: 0.38, alpha: 1.0)
            static let indentationLevelOne = UIColor(red: 0.12, green: 0.23, blue: 0.34, alpha: 1.0)
            static let indentationLevelTwo = UIColor(red: 0.11, green: 0.20, blue: 0.31, alpha: 1.0)
            static let indentationLevelThree = UIColor(red: 0.11, green: 0.19, blue: 0.29, alpha: 1.0)

            public static let normal = UIColor.primaryColor
            public static let disabled = normal.darkened(by: 0.1)!
            public static let selected = successColor
            static let disabledSelected = selected.darkened(by: 0.3)!
            public static let selectedAlt = normal.darkened(by: 0.1)!
        }

        public static let titleTextColor = UIColor.white
        public static let detailTextColor = UIColor(white: 1.0, alpha: 0.8)

        public static let disclosureIndicatorColor = UIColor(white: 1.0, alpha: 0.8)
        public static let textFieldTextColor = UIColor.white
        public static let textFieldPlaceholderColor = UIColor(white: 1.0, alpha: 0.6)

        public static let validationErrorBorderColor = UIColor.dangerColor
    }

    public enum TableSection {
        public static let headerTextColor = UIColor(white: 1.0, alpha: 0.6)
        public static let footerTextColor = UIColor(white: 1.0, alpha: 0.6)
    }

    enum SettingsCellBackground {}

    enum HeaderBar {
        static let defaultBackgroundColor = secondaryColor
        static let unsecuredBackgroundColor = dangerColor
        static let securedBackgroundColor = successColor
        static let dividerColor = secondaryColor
        static let brandNameColor = UIColor(white: 1.0, alpha: 0.8)
        static let buttonColor = UIColor(white: 1.0, alpha: 0.8)
    }

    public enum InAppNotificationBanner {
        public static let errorIndicatorColor = dangerColor
        public static let successIndicatorColor = successColor
        public static let warningIndicatorColor = warningColor

        public static let titleColor = UIColor.white
        public static let bodyColor = UIColor(white: 1.0, alpha: 0.6)
        public static let actionButtonColor = UIColor(white: 1.0, alpha: 0.8)
    }

    enum SegmentedControl {
        static let backgroundColor = UIColor(red: 0.14, green: 0.25, blue: 0.38, alpha: 1.0)
        static let selectedColor = successColor
    }

    public enum AlertController {
        public static let tintColor = UIColor(red: 0.0, green: 0.59, blue: 1.0, alpha: 1)
    }

    // Common colors
    public static let primaryColor = UIColor(red: 0.16, green: 0.30, blue: 0.45, alpha: 1.0)
    public static let secondaryColor = UIColor(red: 0.10, green: 0.18, blue: 0.27, alpha: 1.0)
    public static let dangerColor = UIColor(red: 0.89, green: 0.25, blue: 0.22, alpha: 1.0)
    static let warningColor = UIColor(red: 1.0, green: 0.84, blue: 0.14, alpha: 1.0)
    public static let successColor = UIColor(red: 0.27, green: 0.68, blue: 0.30, alpha: 1.0)

    public static let primaryTextColor = UIColor.white
    public static let secondaryTextColor = UIColor(white: 1.0, alpha: 0.8)
}

extension CGColor {
    enum ReduceAnonymityWarningView {
        static let backgroundColor = CGColor(red: 0.06, green: 0.09, blue: 0.14, alpha: 0.4)
    }
}
