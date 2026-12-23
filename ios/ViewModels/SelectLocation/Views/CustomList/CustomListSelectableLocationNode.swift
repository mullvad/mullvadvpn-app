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

@Observable
public class CustomListSelectableLocationNode: LocationNode, @unchecked Sendable {
    public init(fromLocationNode locationNode: LocationNode) {
        super.init(
            name: locationNode.name,
            code: locationNode.code,
            locations: locationNode.locations,
            isActive: locationNode.isActive,
            parent: nil,
            children:
                locationNode.children
                .map {
                    CustomListSelectableLocationNode(
                        fromLocationNode: $0
                    )
                },
            showsChildren: locationNode.showsChildren,
        )
        children.forEach { $0.parent = self }
    }

    public convenience init(fromLocationNodes locationNodes: [LocationNode]) {
        self.init(fromLocationNode: RootLocationNode(children: locationNodes))
    }

    var customListAvailableChildren: [CustomListSelectableLocationNode] {
        children.compactMap { $0.asCustomListSelectableLocationNode }
    }

    private var isOriginOfSelectionChange = false

    public var isCustomListSelected: Bool = false {
        didSet {
            if oldValue != isCustomListSelected {
                validateTree()
            }
        }
    }

    private func validateTree() {
        defer { isOriginOfSelectionChange = false }
        isOriginOfSelectionChange = !root.flattened
            .compactMap {
                ($0.asCustomListSelectableLocationNode)?.isOriginOfSelectionChange
            }.contains(true)
        guard isOriginOfSelectionChange else { return }

        forEachDescendant {
            ($0.asCustomListSelectableLocationNode)?.isCustomListSelected = isCustomListSelected
        }

        forEachAncestor {
            let allChildrenSelected =
                $0.children
                .compactMap { $0.asCustomListSelectableLocationNode }
                .allSatisfy { $0.isCustomListSelected }

            if !allChildrenSelected {
                $0.asCustomListSelectableLocationNode?.isCustomListSelected = false
            }
        }
    }
}
