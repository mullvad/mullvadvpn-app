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
import MullvadTypes
import SwiftUI

@MainActor
public protocol ListCustomListsViewModel {
    var customLists: [CustomList] { get }
    var customListInteractor: CustomListInteractorProtocol { get }
    var multihopContext: MultihopContext { get }
    var customListsChanged: () -> Void { get }
}

@Observable
public class ListCustomListsViewModelImpl: ListCustomListsViewModel {
    public var customLists: [CustomList] = []

    public let customListInteractor: any CustomListInteractorProtocol
    public let multihopContext: MultihopContext
    public let customListsChanged: () -> Void

    public init(
        customListInteractor: any CustomListInteractorProtocol,
        multihopContext: MultihopContext,
        customListsChanged: @escaping () -> Void
    ) {
        self.customListInteractor = customListInteractor
        self.multihopContext = multihopContext
        self.customListsChanged = customListsChanged
        Task {
            self.customLists = customListInteractor.fetchAll()
        }
    }
}

public class MockListCustomListsViewModel: ListCustomListsViewModel {
    public init() {}

    public let customListsChanged: () -> Void = {}

    public let customLists: [CustomList] = [
        .init(name: "List 1", locations: []),
        .init(name: "List 2", locations: []),
    ]

    public let customListInteractor: any CustomListInteractorProtocol = MockCustomListInteractor()

    public let multihopContext: MultihopContext = .exit
}
