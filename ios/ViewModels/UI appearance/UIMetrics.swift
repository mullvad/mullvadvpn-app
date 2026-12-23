// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import MullvadTypes
import SwiftUI
import UIKit

public enum UIMetrics {
    public enum TableView {
        /// Height of a cell.
        public static let rowHeight: CGFloat = 56
        /// Height for separators between cells and/or sections.
        public static let separatorHeight: CGFloat = 0.33
        /// Spacing used between distinct sections of views
        public static let sectionSpacing: CGFloat = 16
        /// Spacing used for empty header views
        public static let emptyHeaderHeight: CGFloat = 8
        /// Common cell indentation width
        public static let cellIndentationWidth: CGFloat = 16
        /// Spacing for info button
        public static let infoButtonSpacing: CGFloat = 8
        /// Heading margins
        public static let headingLayoutMargins = NSDirectionalEdgeInsets(top: 0, leading: 0, bottom: 16, trailing: 0)
    }

    public enum CustomAlert {
        /// Layout margins for container (main view) in `CustomAlertViewController`
        public static let containerMargins = NSDirectionalEdgeInsets(
            top: 28,
            leading: 16,
            bottom: 16,
            trailing: 16
        )

        /// Spacing between view containers in `CustomAlertViewController`
        public static let containerSpacing: CGFloat = 16

        /// Spacing between view containers in `CustomAlertViewController`
        public static let interContainerSpacing: CGFloat = 4
    }

    public enum DimmingView {
        public static let opacity: CGFloat = 0.5
        public static let cornerRadius: CGFloat = 8
        public static let backgroundColor: UIColor = .black
    }

    public enum Dashboard {
        public static let padding: CGFloat = 16
        public static let cornerRadius: CGFloat = 12
    }

    public enum FormSheetTransition {
        public static let duration: Duration = .milliseconds(500)
        public static let delay: Duration = .zero
        public static let animationOptions: UIView.AnimationOptions = [.curveEaseInOut]
    }

    enum AccessMethodActionSheetTransition {
        static let duration: Duration = .milliseconds(250)
        static let animationOptions: UIView.AnimationOptions = [.curveEaseInOut]
    }

    enum AccountDeletion {
        static let preferredContentSize = CGSize(width: 480, height: 320)
    }

    public enum Button {
        public static let barButtonSize: CGFloat = 32
        static let accountInfoSize: CGFloat = 18
        public static let minimumTappableAreaSize = CGSize(width: 44, height: 44)
    }

    public enum SettingsCell {
        public static let textFieldContentInsets = UIEdgeInsets(top: 16, left: 24, bottom: 16, right: 24)
        public static let textFieldNonEditingContentInsetLeft: CGFloat = 40
        public static let inputCellTextFieldLayoutMargins = UIEdgeInsets(top: 0, left: 8, bottom: 0, right: 8)
        public static let selectableSettingsCellLeftViewSpacing: CGFloat = 12
        public static let checkableSettingsCellLeftViewSpacing: CGFloat = 12

        /// Cell layout margins used in table views.
        public static let defaultLayoutMargins = NSDirectionalEdgeInsets(top: 16, leading: 16, bottom: 16, trailing: 16)

        public static let settingsValidationErrorLayoutMargins = NSDirectionalEdgeInsets(
            top: 8,
            leading: 16,
            bottom: 8,
            trailing: 16
        )
        public static let apiAccessPickerListContentInsetTop: CGFloat = 16
        public static let verticalDividerHeight: CGFloat = 22
        public static let detailsButtonSize: CGFloat = 60
        static let infoButtonLeadingMargin: CGFloat = 8
    }

    public enum LocationList {
        public static let cellCornerRadius: CGFloat = 16
        public static let cellMinHeight: CGFloat = 56
    }

    public enum SettingsInfoView {
        public static let layoutMargins = EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 16)
    }

    public enum SettingsRowView {
        public static let cornerRadius: CGFloat = 10
        public static let layoutMargins = EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 16)
        public static let footerLayoutMargins = EdgeInsets(top: 5, leading: 16, bottom: 5, trailing: 16)
    }

    public enum InAppBannerNotification {
        /// Layout margins for contents presented within the banner.
        public static let layoutMargins = NSDirectionalEdgeInsets(top: 16, leading: 24, bottom: 16, trailing: 24)

        /// Size of little round severity indicator.
        public static let indicatorSize = CGSize(width: 12, height: 12)
    }

    enum DisconnectSplitButton {
        static let secondaryButton = CGSize(width: 42, height: 42)
    }

    enum ConnectionPanelView {
        static let inRowHeight: CGFloat = 22
        static let outRowHeight: CGFloat = 44
    }

    enum MainButton {
        static let cornerRadius: CGFloat = 4
    }

    public enum ActionBox {
        public static let cornerRadius: CGFloat = 4
        static let padding: CGFloat = 8
    }

    public enum FeatureIndicators {
        public static let chipViewHorizontalPadding: CGFloat = 8
        public static let chipViewTrailingMargin: CGFloat = 6
        public static let chipViewIconTextSpacing: CGFloat = 2
    }
}

extension UIMetrics {
    /// Spacing used in stack views of buttons
    public static let interButtonSpacing: CGFloat = 16

    /// Text field margins
    public static let textFieldMargins = UIEdgeInsets(top: 12, left: 14, bottom: 12, right: 14)

    /// Text view margins
    static let textViewMargins = UIEdgeInsets(top: 14, left: 14, bottom: 14, right: 14)

    /// Corner radius used for controls such as buttons and text fields
    public static let controlCornerRadius: CGFloat = 4

    /// Maximum width of the split view content container on iPad
    static let maximumSplitViewContentContainerWidth: CGFloat = 810 * 0.7

    /// Minimum sidebar width in points
    static let minimumSplitViewSidebarWidth: CGFloat = 300

    /// Maximum sidebar width in percentage points (0...1)
    static let maximumSplitViewSidebarWidthFraction: CGFloat = 0.3

    /// Spacing between buttons in header bar.
    static let headerBarButtonSpacing: CGFloat = 20

    /// Size of a square logo image in header bar.
    public static let headerBarLogoSize: CGFloat = 44

    /// Height of brand name. Width is automatically produced based on aspect ratio.
    static let headerBarBrandNameHeight: CGFloat = 18

    /// Various paddings used throughout the app to visually separate elements in StackViews
    static let padding4: CGFloat = 4
    public static let padding8: CGFloat = 8
    static let padding10: CGFloat = 10
    public static let padding16: CGFloat = 16
    static let padding24: CGFloat = 24
    static let padding32: CGFloat = 32
    static let padding40: CGFloat = 40
    static let padding48: CGFloat = 48

    /// Preferred content size for controllers presented using formsheet modal presentation style.
    public static let preferredFormSheetContentSize = CGSize(width: 480, height: 640)

    /// Common layout margins for content presentation
    public static let contentLayoutMargins = contentInsets.toDirectionalInsets

    /// Common content margins for content presentation
    public static let contentInsets = UIEdgeInsets(top: 16, left: 16, bottom: 16, right: 16)

    /// Common layout margins for location cell presentation
    static let locationCellLayoutMargins = NSDirectionalEdgeInsets(top: 16, leading: 16, bottom: 16, trailing: 12)

    /// Padding for the large navigation title
    public static let largeNavigationTitlePadding = NSDirectionalEdgeInsets(
        top: 0, leading: 16, bottom: 0, trailing: 16)

    /// Layout margins used by content heading displayed below the large navigation title.
    public static let contentHeadingLayoutMargins = NSDirectionalEdgeInsets(
        top: 0, leading: 16, bottom: 16, trailing: 16)

    /// Layout margins used by content footer displayed below eg. a list.
    public static let contentFooterLayoutMargins = NSDirectionalEdgeInsets(
        top: 24, leading: 16, bottom: 0, trailing: 16)
}
