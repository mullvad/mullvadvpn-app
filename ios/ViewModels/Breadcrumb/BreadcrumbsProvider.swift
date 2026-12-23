// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import MullvadTypes

public protocol BreadcrumbsObserver: AnyObject {
    func didUpdateBreadcrumbs(_ breadcrumbs: Set<Breadcrumb>)
}

public final class BreadcrumbsBlockObserver: BreadcrumbsObserver, @unchecked Sendable {
    public typealias DidUpdateBreadcrumbsHandler = (Set<Breadcrumb>) -> Void

    private let didUpdateBreadcrumbsHandler: DidUpdateBreadcrumbsHandler?

    public init(didUpdateBreadcrumbsHandler: DidUpdateBreadcrumbsHandler?) {
        self.didUpdateBreadcrumbsHandler = didUpdateBreadcrumbsHandler
    }

    public func didUpdateBreadcrumbs(_ breadcrumbs: Set<Breadcrumb>) {
        didUpdateBreadcrumbsHandler?(breadcrumbs)
    }
}

@MainActor
public final class BreadcrumbsProvider: Sendable {
    public init() {}

    private let observerList = ObserverList<BreadcrumbsObserver>()
    public private(set) nonisolated(unsafe) var breadcrumbs: Set<Breadcrumb> = []

    public func add(breadcrumb: Breadcrumb) {
        breadcrumbs.insert(breadcrumb)
        observerList.notify {
            $0.didUpdateBreadcrumbs(breadcrumbs)
        }
    }

    public func remove(breadcrumb: Breadcrumb) {
        breadcrumbs.remove(breadcrumb)
        observerList.notify {
            $0.didUpdateBreadcrumbs(breadcrumbs)
        }
    }

    public func add(observer: BreadcrumbsObserver) {
        observerList.append(observer)
    }

    public func remove(observer: BreadcrumbsObserver) {
        observerList.remove(observer)
    }
}
