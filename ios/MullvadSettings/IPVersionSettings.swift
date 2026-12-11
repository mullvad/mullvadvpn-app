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

/// IP version preference for relay connections
public enum IPVersion: Codable, Sendable, CaseIterable, Equatable, Hashable {
    public static let allCases: [IPVersion] = [
        .automatic(.preferIPv4),
        .automatic(.preferIPv6),
        .ipv4,
        .ipv6,
    ]

    case automatic(IPPreference)
    case ipv4
    case ipv6
}

public extension IPVersion {
    /// Returns true if IPv6 should be explicitly used
    var isIPv6: Bool {
        switch self {
        case .ipv4: false
        case _: true
        }
    }

    /// Returns true if IPv4 should be explicitly used
    var isIPv4: Bool {
        switch self {
        case .ipv6: false
        case _: true
        }
    }
}

public enum IPPreference: Codable, Sendable, CaseIterable, Equatable, Hashable {
    case preferIPv4
    case preferIPv6
}
