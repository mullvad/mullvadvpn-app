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

// MARK: - Scope

public enum Scope: Sendable {
    /// A new instance on every resolve.
    case unique
    /// One instance that lives as long as someone holds a strong reference to it.
    /// Once the last reference is gone, the next resolve creates a new one. This only works for class types only.
    /// For non class types this acts like `unique`
    case shared
    /// One instance for the lifetime of the container. Resolving a non class types singleton returns a copy.
    case singleton
}

// MARK: - Container

public final class Container {
    public static let main = Container()

    /// Prefer `Container.main` in app code. Separate instances are useful in tests,
    /// where cached singletons and overrides must not leak between test cases.
    public init() {}

    // Recursive, because a recipe usually resolves its own dependencies.
    private let lock = NSRecursiveLock()
    private var overrides: [RecipeKey: Any] = [:]
    private var singletonInstances: [RecipeKey: Any] = [:]
    private var sharedInstances: [RecipeKey: WeakBox] = [:]

    /// A new instance on every resolve.
    public func unique<T>(key: String = #function, _ make: @escaping () -> T) -> Recipe<T> {
        recipe(.unique, key, make)
    }

    /// One instance while someone holds it; rebuilt after the last reference is gone. If used with non classes type this works the same as `unique`.
    public func shared<T>(key: String = #function, _ make: @escaping () -> T) -> Recipe<T> {
        recipe(.shared, key, make)
    }

    /// One instance for the lifetime of the container.
    public func singleton<T>(key: String = #function, _ make: @escaping () -> T) -> Recipe<T> {
        recipe(.singleton, key, make)
    }

    private func recipe<T>(_ scope: Scope, _ name: String, _ make: @escaping () -> T) -> Recipe<T> {
        Recipe(
            container: self,
            key: RecipeKey(
                name,
                T.self
            ), scope: scope, make: make)
    }

    // MARK: Internals

    fileprivate func override(_ key: RecipeKey, _ make: Any) {
        locked {
            overrides[key] = make
            evict(key)
        }
    }

    /// `build` receives the registered override (if any) and creates the instance.
    fileprivate func resolve<T>(
        _ key: RecipeKey,
        scope: Scope,
        build: (_ override: Any?) -> T
    ) -> T {
        locked {
            let override = overrides[key]

            switch scope {
            case .unique:
                return build(override)

            case .singleton:
                if let cached = singletonInstances[key] as? T { return cached }
                let instance = build(override)
                singletonInstances[key] = instance
                return instance

            case .shared:
                if let cached = sharedInstances[key]?.value as? T { return cached }
                let instance = build(override)
                sharedInstances[key] = WeakBox(instance as AnyObject)
                // Drop boxes whose instance is gone.
                sharedInstances = sharedInstances.filter { $0.value.value != nil }
                return instance
            }
        }
    }

    private func evict(_ key: RecipeKey) {
        singletonInstances.removeValue(forKey: key)
        sharedInstances.removeValue(forKey: key)
    }

    private func locked<T>(_ body: () -> T) -> T {
        lock.withLock(body)
    }
}

private struct RecipeKey: Hashable, Sendable {
    let name: String
    let type: ObjectIdentifier

    init(_ name: String, _ type: Any.Type) {
        self.name = name
        self.type = ObjectIdentifier(type)
    }
}

private final class WeakBox {
    weak var value: AnyObject?
    init(_ value: AnyObject) { self.value = value }
}

// MARK: - Recipe

public struct Recipe<T> {
    fileprivate let container: Container
    fileprivate let key: RecipeKey
    fileprivate let scope: Scope
    fileprivate var make: () -> T

    /// Resolves the dependency.
    public func callAsFunction() -> T {
        container.resolve(key, scope: scope) { override in
            ((override as? () -> T) ?? make)()
        }
    }

    /// Replaces the implementation at runtime (e.g. for previews).
    /// Cached instances for this key are dropped.
    public func override(_ make: @escaping () -> T) {
        container.override(key, make)
    }

    /// Declaration-time default for a given context, e.g. `.on(.preview) { MockAPI() }`.
    /// A runtime `override` still wins over this.
    public func on(_ context: RuntimeContext, _ make: @escaping () -> T) -> Recipe<T> {
        guard context.isActive else { return self }
        var copy = self
        copy.make = make
        return copy
    }
}
