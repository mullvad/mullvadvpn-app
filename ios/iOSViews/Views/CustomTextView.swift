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

public class CustomTextView: UITextView {
    private static let textViewCornerRadius: CGFloat = 4

    public var roundCorners = true {
        didSet {
            layer.cornerRadius = roundCorners ? Self.textViewCornerRadius : 0
        }
    }

    /// Placeholder string
    public var placeholder: String? {
        get {
            placeholderTextLabel.text
        }
        set {
            placeholderTextLabel.text = newValue
        }
    }

    /// Placeholder text label
    private let placeholderTextLabel = UILabel()

    /// Placeholder label constraints
    private var placeholderConstraints = [NSLayoutConstraint]()

    public override var textContainerInset: UIEdgeInsets {
        didSet {
            setNeedsUpdateConstraints()
        }
    }

    public override var font: UIFont? {
        didSet {
            placeholderTextLabel.font = font ?? .mullvadSmall
        }
    }

    /// Placeholder text inset derived from `textContainerInset`
    private var placeholderTextInset: UIEdgeInsets {
        var placeholderInset = textContainerInset

        // Offset the placeholder label to match with text view rendering.
        placeholderInset.top += 0.5

        return placeholderInset
    }

    public override var accessibilityLabel: String? {
        get {
            if self.text.isEmpty {
                return placeholderTextLabel.text
            } else {
                return super.accessibilityLabel
            }
        }
        set {
            super.accessibilityLabel = newValue
        }
    }

    public override var accessibilityPath: UIBezierPath? {
        get {
            if roundCorners {
                return UIBezierPath(
                    roundedRect: accessibilityFrame,
                    cornerRadius: Self.textViewCornerRadius
                )
            } else {
                return UIBezierPath(rect: accessibilityFrame)
            }
        }
        set {
            super.accessibilityPath = newValue
        }
    }

    nonisolated(unsafe) private var notificationObserver: Any?

    public override init(frame: CGRect, textContainer: NSTextContainer?) {
        super.init(frame: frame, textContainer: textContainer)

        placeholderTextLabel.isAccessibilityElement = false
        placeholderTextLabel.accessibilityTraits = []
        placeholderTextLabel.textColor = UIColor.TextField.placeholderTextColor
        placeholderTextLabel.highlightedTextColor = UIColor.TextField.placeholderTextColor
        placeholderTextLabel.translatesAutoresizingMaskIntoConstraints = false
        placeholderTextLabel.adjustsFontForContentSizeCategory = true
        placeholderTextLabel.numberOfLines = 0
        addSubview(placeholderTextLabel)

        // Create placeholder constraints
        placeholderConstraints = [
            placeholderTextLabel.topAnchor.constraint(equalTo: safeAreaLayoutGuide.topAnchor),
            placeholderTextLabel.leadingAnchor
                .constraint(equalTo: safeAreaLayoutGuide.leadingAnchor),
            placeholderTextLabel.trailingAnchor
                .constraint(equalTo: safeAreaLayoutGuide.trailingAnchor),
            placeholderTextLabel.bottomAnchor
                .constraint(lessThanOrEqualTo: safeAreaLayoutGuide.bottomAnchor),
        ]
        NSLayoutConstraint.activate(placeholderConstraints)

        // Set visual appearance
        textColor = UIColor.TextField.textColor
        layer.cornerRadius = Self.textViewCornerRadius
        clipsToBounds = true

        // Set content padding
        contentInset = .zero
        textContainerInset = UIEdgeInsets(top: 12, left: 14, bottom: 12, right: 14)
        self.textContainer.lineFragmentPadding = 0

        // Handle placeholder visibility
        notificationObserver = NotificationCenter.default.addObserver(
            forName: NSTextStorage.didProcessEditingNotification,
            object: textStorage,
            queue: OperationQueue.main
        ) { [weak self] _ in
            MainActor.assumeIsolated {
                self?.updatePlaceholderVisibility()
            }
        }

        updatePlaceholderVisibility()
    }

    public required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    deinit {
        if let notificationObserver {
            NotificationCenter.default.removeObserver(notificationObserver)
        }
    }

    public override func updateConstraints() {
        let textInset = placeholderTextInset

        for constraint in placeholderConstraints {
            switch constraint.firstAttribute {
            case .top:
                constraint.constant = textInset.top
            case .leading:
                constraint.constant = textInset.left
            case .trailing:
                constraint.constant = -textInset.right
            case .bottom:
                constraint.constant = -textInset.bottom
            default:
                break
            }
        }

        super.updateConstraints()
    }

    private func updatePlaceholderVisibility() {
        placeholderTextLabel.isHidden = textStorage.length > 0
    }
}
