// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import Foundation
import ViewModels

public struct AlertAction {
    let title: String
    let style: AlertActionStyle
    var accessibilityId: AccessibilityIdentifier?
    var handler: (() -> Void)?
    var interactiveHandler: ((AlertViewController, AppButton) -> Void)?

    public init(
        title: String,
        style: AlertActionStyle,
        accessibilityId: AccessibilityIdentifier? = nil,
        handler: (() -> Void)? = nil,
        interactiveHandler: ((AlertViewController, AppButton) -> Void)? = nil
    ) {
        self.title = title
        self.style = style
        self.accessibilityId = accessibilityId
        self.handler = handler
        self.interactiveHandler = interactiveHandler
    }
}

public struct AlertPresentation: Identifiable, CustomDebugStringConvertible {
    public let id: String

    var accessibilityIdentifier: AccessibilityIdentifier?
    var header: String?
    var icon: AlertIcon?
    var title: String?
    var message: String?
    var attributedMessage: NSAttributedString?
    let buttons: [AlertAction]

    public init(
        id: String,
        accessibilityIdentifier: AccessibilityIdentifier? = nil,
        header: String? = nil,
        icon: AlertIcon? = nil,
        title: String? = nil,
        message: String? = nil,
        attributedMessage: NSAttributedString? = nil,
        buttons: [AlertAction]
    ) {
        self.id = id
        self.accessibilityIdentifier = accessibilityIdentifier
        self.header = header
        self.icon = icon
        self.title = title
        self.message = message
        self.attributedMessage = attributedMessage
        self.buttons = buttons
    }

    public var debugDescription: String {
        return id
    }
}

extension AlertPresentation: Equatable, Hashable {
    public func hash(into hasher: inout Hasher) {
        hasher.combine(id)
    }

    public static func == (lhs: AlertPresentation, rhs: AlertPresentation) -> Bool {
        return lhs.id == rhs.id
    }
}
