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

@Observable
public class LocationNode: @unchecked Sendable {
    public let name: String
    public var code: String
    public var locations: [RelayLocation]
    public var isActive: Bool
    public weak var parent: LocationNode?
    public var children: [LocationNode]
    public var showsChildren: Bool
    public var isConnected: Bool
    public var isSelected: Bool
    public var isExcluded: Bool
    var isOverridden: Bool

    public var id: String {
        [String(describing: type(of: self)), code].joined(separator: "_")
    }

    var isSearchable: Bool {
        true
    }

    public init(
        name: String,
        code: String,
        locations: [RelayLocation] = [],
        isActive: Bool = true,
        parent: LocationNode? = nil,
        children: [LocationNode] = [],
        showsChildren: Bool = false,
        isConnected: Bool = false,
        isSelected: Bool = false,
        isExcluded: Bool = false,
        isOverridden: Bool = false
    ) {
        self.name = name
        self.code = code
        self.locations = locations
        self.isActive = isActive
        self.parent = parent
        self.children = children
        self.showsChildren = showsChildren
        self.isConnected = isConnected
        self.isSelected = isSelected
        self.isExcluded = isExcluded
        self.isOverridden = isOverridden
    }

    /// Recursively copies a node, its parent and its descendants from another
    /// node (tree), with an optional custom root parent.
    func copy(withParent parent: LocationNode? = nil) -> LocationNode {
        let node = LocationNode(
            name: name,
            code: code,
            locations: locations,
            isActive: isActive,
            parent: parent,
            children: [],
            showsChildren: showsChildren,
            isConnected: isConnected,
            isSelected: false,  // explicitly set to false since it's a different node
            isExcluded: isExcluded,
            isOverridden: isOverridden
        )

        node.children = recursivelyCopyChildren(withParent: node)

        return node
    }
}

extension LocationNode {
    var root: LocationNode {
        parent?.root ?? self
    }

    public var asRecentLocationNode: RecentLocationNode? {
        self as? RecentLocationNode
    }
    public var asCustomListNode: CustomListLocationNode? {
        self as? CustomListLocationNode
    }
    public var asAutomaticLocationNode: AutomaticLocationNode? {
        self as? AutomaticLocationNode
    }
    public var asCustomListSelectableLocationNode: CustomListSelectableLocationNode? {
        self as? CustomListSelectableLocationNode
    }

    public var userSelectedRelays: UserSelectedRelays {
        var customListSelection: UserSelectedRelays.CustomListSelection?
        if let topmostNode = root.asCustomListNode {
            customListSelection = UserSelectedRelays.CustomListSelection(
                listId: topmostNode.customList.id,
                isList: topmostNode == self
            )
        }

        return UserSelectedRelays(
            locations: locations,
            customListSelection: customListSelection
        )
    }

    func countryFor(code: String) -> LocationNode? {
        self.code == code ? self : children.first(where: { $0.code == code })
    }

    func cityFor(codes: [String]) -> LocationNode? {
        let combinedCode = Self.combineNodeCodes(codes)
        return self.code == combinedCode ? self : children.first(where: { $0.code == combinedCode })
    }

    func hostFor(code: String) -> LocationNode? {
        self.code == code ? self : children.first(where: { $0.code == code })
    }

    func descendantNode(for codes: [String]) -> LocationNode? {
        let combinedCode = Self.combineNodeCodes(codes)
        return self.code == combinedCode ? self : children.compactMap { $0.descendantNode(for: codes) }.first
    }

    public func forEachDescendant(do callback: (LocationNode) -> Void) {
        children.forEach { child in
            callback(child)
            child.forEachDescendant(do: callback)
        }
    }

    func forEachAncestor(do callback: (LocationNode) -> Void) {
        if let parent = parent {
            callback(parent)
            parent.forEachAncestor(do: callback)
        }
    }

    static func combineNodeCodes(_ codes: [String]) -> String {
        codes.joined(separator: "-")
    }

    var flattened: [LocationNode] {
        [self] + children.flatMap { $0.flattened }
    }

    var descendants: [LocationNode] {
        children.flatMap { $0.flattened }
    }

    func pathToRoot() -> [String] {
        var path: [String] = [name]
        forEachAncestor { locationNode in
            path.insert(NSLocalizedString(locationNode.name, comment: ""), at: 0)
        }
        return path
    }

    fileprivate func recursivelyCopyChildren(withParent parent: LocationNode) -> [LocationNode] {
        children.map { $0.copy(withParent: parent) }
    }
}

extension LocationNode: Hashable {
    public func hash(into hasher: inout Hasher) {
        hasher.combine(code)
    }

    public static func == (lhs: LocationNode, rhs: LocationNode) -> Bool {
        lhs.code == rhs.code
    }
}

extension LocationNode: Comparable {
    public static func < (lhs: LocationNode, rhs: LocationNode) -> Bool {
        // Sort using the current locale's collation rules (via `Locale.current`) rather than
        // raw Unicode scalar comparison.
        lhs.name.localizedStandardCompare(rhs.name) == .orderedAscending
    }
}

extension Array where Element == LocationNode {
    func forEachNode(_ body: (LocationNode) -> Void) {
        for element in self {
            body(element)
            element.children.forEachNode(body)
        }
    }
}

/// Proxy class for building and/or searching node trees.
class RootLocationNode: LocationNode, @unchecked Sendable {
    init(name: String = "", code: String = "", children: [LocationNode] = []) {
        super.init(name: name, code: code, children: children)
    }
}

public class CustomListLocationNode: LocationNode, @unchecked Sendable {
    public let customList: CustomList

    init(
        name: String,
        code: String,
        locations: [RelayLocation] = [],
        isActive: Bool = true,
        parent: LocationNode? = nil,
        children: [LocationNode] = [],
        showsChildren: Bool = false,
        customList: CustomList
    ) {
        self.customList = customList

        super.init(
            name: name,
            code: code,
            locations: locations,
            isActive: isActive,
            parent: parent,
            children: children,
            showsChildren: showsChildren,
            isOverridden: false
        )
    }

    /// Recursively copies a node, its parent and its descendants from another
    /// node (tree), with an optional custom root parent.
    override func copy(withParent parent: LocationNode? = nil) -> CustomListLocationNode {
        let node = CustomListLocationNode(
            name: name,
            code: code,
            locations: locations,
            isActive: isActive,
            parent: parent,
            children: [],
            showsChildren: showsChildren,
            customList: customList,
        )

        node.children = recursivelyCopyChildren(withParent: node)

        return node
    }
}

public class RecentLocationNode: LocationNode, @unchecked Sendable {
    public let locationInfo: [String]?

    init(
        name: String,
        code: String,
        locations: [RelayLocation] = [],
        isActive: Bool = true,
        parent: LocationNode? = nil,
        children: [LocationNode] = [],
        showsChildren: Bool = false,
        locationInfo: [String]?,
        isIPOverridden: Bool = false
    ) {
        self.locationInfo = locationInfo

        super.init(
            name: name,
            code: code,
            locations: locations,
            isActive: isActive,
            parent: parent,
            children: children,
            showsChildren: showsChildren,
            isOverridden: isIPOverridden
        )
    }
}

public class AutomaticLocationNode: LocationNode, @unchecked Sendable {
    public var locationInfo: [String]?

    override var isSearchable: Bool {
        false
    }

    public init(
        name: String = NSLocalizedString("Automatic", comment: ""),
        code: String = "automatic",
        isConnected: Bool = false,
        isSelected: Bool = false,
        locationInfo: [String]? = nil
    ) {
        self.locationInfo = locationInfo

        super.init(
            name: name,
            code: code,
            isConnected: isConnected,
            isSelected: isSelected
        )
    }

    override func copy(withParent parent: LocationNode? = nil) -> LocationNode {
        AutomaticLocationNode(
            name: name,
            code: code,
            isConnected: isConnected,
            isSelected: isSelected,
            locationInfo: locationInfo
        )
    }
}
