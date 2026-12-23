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

public enum IPOverrideStatus: Equatable, CustomStringConvertible {
    case active, noImports
    case importSuccessful(Context)
    case importFailed(Context)

    public enum Context: Equatable {
        case text
        case file(fileName: String)
    }

    public var title: String {
        switch self {
        case .active:
            NSLocalizedString("OVERRIDES ACTIVE", comment: "")
        case .noImports, .importFailed:
            NSLocalizedString("NO OVERRIDES IMPORTED", comment: "")
        case .importSuccessful:
            NSLocalizedString("IMPORT SUCCESSFUL", comment: "")
        }
    }

    public var description: String {
        switch self {
        case .active, .noImports:
            ""
        case let .importFailed(context):
            switch context {
            case .file(let fileName):
                String(
                    format: NSLocalizedString("Import of %@ was unsuccessful, please try again.", comment: ""),
                    fileName
                )
            case .text:
                NSLocalizedString("Import of text was unsuccessful, please try again.", comment: "")
            }
        case let .importSuccessful(context):
            switch context {
            case .file(let fileName):
                String(
                    format: NSLocalizedString("Import of %@ was successful, overrides are now active.", comment: ""),
                    fileName
                )
            case .text:
                NSLocalizedString("Import of text was successful, overrides are now active.", comment: "")
            }
        }
    }
}
