// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import SwiftUI

extension AttributedString {
    /// Create an AttributedString containing given text with emphasis applied.
    init(emphasised str: String) {
        self.init(str)
        self[AttributeScopes.FoundationAttributes.InlinePresentationIntentAttribute.self] = .stronglyEmphasized
    }

    /// Create a string from markdown with a safe failure mode, of creating a plain
    /// string with the markup stripped out. This is for use on localisations and other
    /// believed-safe values, and has the effect of reducing parse errors from a crash
    /// to some momentary ugliness.
    init(safeMarkdown str: String) {
        do {
            try self.init(markdown: str, options: .init(interpretedSyntax: .inlineOnly))
        } catch {
            // This is currently only used in in-app notifications,
            // which only use the emphasised (**) markup.
            // If we need to sanitise other markup, expand this.
            self.init(str.replacingOccurrences(of: "**", with: ""))
        }

    }
}
