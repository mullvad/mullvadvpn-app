// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import MullvadSettings
import UIKit

/// Header view pinned at the top of a ``ViewController``.
public class InfoHeaderView: UIView, UITextViewDelegate {
    /// Event handler invoked when user taps on the link.
    public var onAbout: (() -> Void)?

    private let infoLabel = UILabel()
    private let config: InfoHeaderConfig

    public init(config: InfoHeaderConfig) {
        self.config = config

        super.init(frame: .zero)

        infoLabel.backgroundColor = .clear
        infoLabel.attributedText = makeAttributedString()
        infoLabel.adjustsFontForContentSizeCategory = true
        infoLabel.numberOfLines = 0
        infoLabel.accessibilityTraits = .link

        directionalLayoutMargins = .zero

        addSubviews()
        addTapGestureRecognizer()
    }

    public required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    private let defaultTextAttributes: [NSAttributedString.Key: Any] = [
        .font: UIFont.mullvadTinySemiBold,
        .foregroundColor: UIColor.ContentHeading.textColor,
    ]

    private let defaultLinkAttributes: [NSAttributedString.Key: Any] = [
        .font: UIFont.mullvadTinySemiBold,
        .foregroundColor: UIColor.ContentHeading.linkColor,
        .attachment: "#",
    ]

    private func makeAttributedString() -> NSAttributedString {
        let paragraphStyle = NSMutableParagraphStyle()
        paragraphStyle.lineBreakMode = .byWordWrapping

        let attributedString = NSMutableAttributedString()
        attributedString.append(NSAttributedString(string: config.body, attributes: defaultTextAttributes))
        attributedString.append(NSAttributedString(string: " ", attributes: defaultTextAttributes))
        attributedString.append(NSAttributedString(string: config.link, attributes: defaultLinkAttributes))
        attributedString.addAttribute(
            .paragraphStyle,
            value: paragraphStyle,
            range: NSRange(location: 0, length: attributedString.length)
        )
        return attributedString
    }

    private func addSubviews() {
        addConstrainedSubviews([infoLabel]) {
            infoLabel.pinEdgesToSuperviewMargins()
        }
    }

    private func addTapGestureRecognizer() {
        let tapGesture = UITapGestureRecognizer(target: self, action: #selector(handleTextViewTap))
        addGestureRecognizer(tapGesture)
    }

    @objc
    private func handleTextViewTap() {
        onAbout?()
    }
}
