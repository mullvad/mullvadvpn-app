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

public class CustomSwitchContainer: UIView {
    public static let borderEdgeInsets = UIEdgeInsets(top: 3, left: 3, bottom: 3, right: 3)

    private let borderShape: CAShapeLayer = {
        let shapeLayer = CAShapeLayer()
        shapeLayer.borderColor = UIColor.Switch.borderColor.cgColor
        shapeLayer.borderWidth = 2
        shapeLayer.cornerCurve = .continuous
        return shapeLayer
    }()

    public let control = CustomSwitch()

    public var isEnabled: Bool {
        get {
            control.isEnabled
        }
        set {
            control.isEnabled = newValue
            updateBorderOpacity()
        }
    }

    public override var accessibilityIdentifier: String? {
        didSet {
            control.accessibilityIdentifier = accessibilityIdentifier
        }
    }

    public override var intrinsicContentSize: CGSize {
        controlSize()
    }

    public override func sizeThatFits(_ size: CGSize) -> CGSize {
        controlSize()
    }

    public override init(frame: CGRect) {
        super.init(frame: frame)

        addSubview(control)
        layer.addSublayer(borderShape)

        control.sizeToFit()
        sizeToFit()

        borderShape.cornerRadius = bounds.height * 0.5
        borderShape.frame = bounds

        updateBorderOpacity()
    }

    public required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    public override func layoutSubviews() {
        super.layoutSubviews()

        control.frame.origin = CGPoint(x: Self.borderEdgeInsets.left, y: Self.borderEdgeInsets.top)
    }

    // MARK: - Private

    private func controlSize() -> CGSize {
        var size = control.bounds.size
        size.width += Self.borderEdgeInsets.left + Self.borderEdgeInsets.right
        size.height += Self.borderEdgeInsets.top + Self.borderEdgeInsets.bottom
        return size
    }

    private func updateBorderOpacity() {
        CATransaction.begin()
        CATransaction.setDisableActions(true)

        borderShape.opacity = control.isEnabled ? 1 : 0.2

        CATransaction.commit()
    }
}
