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
import Interactors
import MullvadSettings
import MullvadTypes
import Services
import ViewModels
import iOSViews

enum AccessMethodStatus: Equatable, Hashable {
    case on
    case off
    case inUse
    case warning(String)
    case error(String)

    var description: String {
        switch self {
        case .off:
            NSLocalizedString("Off", comment: "")
        case .inUse:
            NSLocalizedString("In use", comment: "")
        case .warning(let message), .error(let message):
            NSLocalizedString(message, comment: "")
        case .on:
            ""
        }
    }
}

/// A concrete implementation of an API access list item.
struct ListAccessMethodItem: Hashable, Identifiable, Equatable {
    /// The original persistent access method.
    let persistentMethod: PersistentAccessMethod

    /// Indicates whether the method is currently in use.
    let isInUse: Bool

    /// Indicates whether the method configuration is valid.
    let configurationIsValid: Bool

    /// The unique ID.
    var id: UUID {
        persistentMethod.id
    }

    /// The localized name.
    var name: String {
        let sanitizedName = persistentMethod.name.trimmingCharacters(
            in: .whitespacesAndNewlines
        )
        return sanitizedName.isEmpty
            ? persistentMethod.kind.localizedDescription
            : sanitizedName
    }

    /// The detailed information displayed alongside.
    var detail: String? {
        persistentMethod.kind.localizedDescription
    }

    /// Whether method is enabled or not.
    var isEnabled: Bool {
        persistentMethod.isEnabled
    }

    /// Indicates whether the method is enabled or currently in use,
    /// or whether it is unsupported.
    var status: AccessMethodStatus {
        if !configurationIsValid {
            return .warning("Unsupported cipher")
        } else if isInUse {
            return .inUse
        }
        return isEnabled ? .on : .off
    }

    var accessibilityIdentifier: AccessibilityIdentifier? {
        switch id {
        case AccessMethodRepository.directId:
            .accessMethodDirectCell
        case AccessMethodRepository.bridgeId:
            .accessMethodBridgesCell
        case AccessMethodRepository.encryptedDNSId:
            .accessMethodEncryptedDNSCell
        case AccessMethodRepository.domainFrontingId:
            .accessMethodDomainFrontingCell
        default:
            nil
        }
    }

    static func == (lhs: Self, rhs: Self) -> Bool {
        lhs.id == rhs.id
    }

    func hash(into hasher: inout Hasher) {
        hasher.combine(id)
    }
}
