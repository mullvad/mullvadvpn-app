// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import DependencyContainer
import Foundation
import Testing

struct DependencyContainerTests {
    // Swift Testing runs tests in parallel, so each test gets its own container
    // instead of sharing (and overriding recipes on) `Container.main`.
    let container = Container()

    @Test func singletonsAreReused() {
        let first = container.singletonService()
        let second = container.singletonService()

        #expect(first.id == second.id)
    }

    @Test func uniquesAreUnique() {
        let first = container.interactor()
        let second = container.interactor()

        #expect(first !== second)
    }

    @Test func sharedsAreRebuildAfterLastRelease() {
        var firstId: String!
        do {
            let first = container.sharedService()
            let second = container.sharedService()
            firstId = first.id
            let secondId = second.id

            #expect(firstId == secondId)
        }
        let third = container.sharedService()

        #expect(firstId != third.id)
    }

    @Test func overridesWork() {
        let firstId = container.singletonService().id
        let mockId = UUID().uuidString
        container.singletonService.override {
            MockService(id: mockId)
        }
        let secondId = container.singletonService().id

        #expect(secondId == mockId)
        #expect(secondId != firstId)
    }

    // This is not really a feature, but expected behavior.
    @Test func sharedStructsActLikeUnique() {
        let first = container.sharedStructService()
        let second = container.sharedStructService()

        #expect(first.id != second.id)
    }
}

protocol Service {
    var id: String { get }
}

class LiveService: Service {
    let id = UUID().uuidString
}

class MockService: Service {
    var id: String

    init(id: String) {
        self.id = id
    }
}

class Interactor {
    let service: Service
    init(service: Service) {
        self.service = service
    }
}

struct StructService: Service {
    let id = UUID().uuidString
}

extension Container {
    var singletonService: Recipe<Service> {
        singleton { LiveService() }
    }
    var interactor: Recipe<Interactor> {
        unique {
            Interactor(service: self.singletonService())
        }
    }
    var sharedService: Recipe<Service> {
        shared {
            LiveService()
        }
    }

    var sharedStructService: Recipe<Service> {
        shared {
            StructService()
        }
    }
}
