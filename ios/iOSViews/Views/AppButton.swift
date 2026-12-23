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

/// A subclass that implements action buttons used across the app
public class AppButton: CustomButton {
    private let spinnerView = SpinnerActivityIndicatorView(style: .medium)

    /// Default content insets based on current trait collection.
    public var defaultContentInsets: NSDirectionalEdgeInsets {
        switch traitCollection.userInterfaceIdiom {
        case .phone:
            return NSDirectionalEdgeInsets(top: 12, leading: 8, bottom: 12, trailing: 8)
        case .pad:
            return NSDirectionalEdgeInsets(top: 16, leading: 16, bottom: 16, trailing: 16)
        default:
            return .zero
        }
    }

    public enum Style: Int {
        /// Default blue appearance.
        case `default`

        /// Destructive appearance.
        case danger

        /// Positive appearance suitable for actions that provide security.
        case success

        /// Translucent destructive appearance.
        case translucentDanger

        /// Translucent neutral appearance.
        case translucentNeutral

        /// Translucent destructive appearance for the left-hand side of a two component split button.
        case translucentDangerSplitLeft

        /// Translucent destructive appearance for the right-hand side of a two component split button.
        case translucentDangerSplitRight

        /// Default blue rounded button suitable for presentation in table view using `.insetGrouped` style.
        case tableInsetGroupedDefault

        /// Positive appearance for presentation in table view using `.insetGrouped` style.
        case tableInsetGroupedSuccess

        /// Destructive style suitable for presentation in table view using `.insetGrouped` style.
        case tableInsetGroupedDanger

        /// Returns a background image for the button.
        public var backgroundImage: UIImage {
            switch self {
            case .default:
                UIImage(resource: .defaultButton)
            case .danger:
                UIImage(resource: .dangerButton)
            case .success:
                UIImage(resource: .successButton)
            case .translucentDanger:
                UIImage(resource: .translucentDangerButton)
            case .translucentNeutral:
                UIImage(resource: .translucentNeutralButton)
            case .translucentDangerSplitLeft:
                UIImage(resource: .translucentDangerSplitLeftButton).imageFlippedForRightToLeftLayoutDirection()
            case .translucentDangerSplitRight:
                UIImage(resource: .translucentDangerSplitRightButton).imageFlippedForRightToLeftLayoutDirection()
            case .tableInsetGroupedDefault:
                UIImage(resource: .defaultButton)
            case .tableInsetGroupedSuccess:
                UIImage(resource: .successButton)
            case .tableInsetGroupedDanger:
                UIImage(resource: .dangerButton)
            }
        }
    }

    /// Button style.
    public var style: Style {
        didSet {
            updateButtonBackground()
        }
    }

    public init(style: Style) {
        self.style = style
        super.init(frame: .zero)
        commonInit()
    }

    public override init(frame: CGRect) {
        self.style = .default
        super.init(frame: frame)
        commonInit()
    }

    public required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    public func setLoading(_ loading: Bool) {
        if loading {
            if !subviews.contains(spinnerView) {
                addConstrainedSubviews([spinnerView]) {
                    spinnerView.pinEdgesToSuperview(.init([.top(0), .bottom(0)]))
                    spinnerView.centerXAnchor.constraint(equalTo: centerXAnchor)
                }
            }

            spinnerView.startAnimating()
            isEnabled = false
        } else {
            spinnerView.removeFromSuperview()
            isEnabled = true
        }
    }

    private func commonInit() {
        imageAlignment = .trailing
        titleAlignment = .leading

        var config = super.configuration ?? .plain()
        config.title = title(for: state)
        config.contentInsets = defaultContentInsets
        config.background.image = style.backgroundImage
        config.background.imageContentMode = .scaleAspectFill
        config.titleTextAttributesTransformer =
            UIConfigurationTextAttributesTransformer { [weak self] attributeContainer in
                var updatedAttributeContainer = attributeContainer
                updatedAttributeContainer.font = .mullvadSmallSemiBold
                updatedAttributeContainer.foregroundColor = self?.state.customButtonTitleColor
                return updatedAttributeContainer
            }

        let configurationHandler: UIButton.ConfigurationUpdateHandler = { [weak self] _ in
            guard let self else { return }
            updateButtonBackground()
        }
        configuration = config
        configurationUpdateHandler = configurationHandler
    }

    /// Set background image based on current style.
    private func updateButtonBackground() {
        if isEnabled {
            // Load the normal image and set it as the background
            configuration?.background.image = style.backgroundImage
        } else {
            // Adjust the image for the disabled state
            configuration?.background.image = style.backgroundImage.withAlpha(0.5)
        }
    }
}
