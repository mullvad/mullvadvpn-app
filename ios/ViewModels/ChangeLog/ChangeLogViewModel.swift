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
import MullvadLogging
import SwiftUI

public protocol ChangeLogViewModelProtocol: ObservableObject {
    var changeLog: ChangeLogModel? { get }
    func getLatestChanges()
}

public class ChangeLogViewModel: ChangeLogViewModelProtocol {
    private let logger = Logger(label: "ChangeLogViewModel")
    private let changeLogReader: ChangeLogReaderProtocol

    @Published public var changeLog: ChangeLogModel?

    public init(changeLogReader: ChangeLogReaderProtocol) {
        self.changeLogReader = changeLogReader
    }

    public func getLatestChanges() {
        do {
            changeLog = ChangeLogModel(title: Bundle.main.productVersion, changes: try changeLogReader.read())
        } catch {
            logger.error(error: error, message: "Cannot read change log from bundle.")
        }
    }
}

public class MockChangeLogViewModel: ChangeLogViewModelProtocol {
    public init() {}

    @Published public var changeLog: ChangeLogModel?
    public func getLatestChanges() {
        changeLog = ChangeLogModel(
            title: "2025.1",
            changes: [
                "Introduced a dark mode for better accessibility and user experience.",
                "Added two-factor authentication (2FA) for all user accounts.",
            ])
    }
}
