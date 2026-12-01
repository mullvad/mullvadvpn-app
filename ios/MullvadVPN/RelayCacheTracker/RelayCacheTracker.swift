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
import MullvadREST
import MullvadTypes
import Operations
import UIKit
import Network

protocol RelayCacheTrackerProtocol: RelayCacheTrackerProviding {
    func startPeriodicUpdates()
    func stopPeriodicUpdates()
    func updateRelays(completionHandler: ((sending Result<RelaysFetchResult, Error>) -> Void)?) -> Cancellable
    func fetchRelays(completionHandler: ((sending Result<RelaysFetchResult, Error>) -> Void)?) -> Cancellable
    func getNextUpdateDate() -> Date
    func refreshCachedRelays() throws
}

final class RelayCacheTracker: RelayCacheTrackerProtocol, @unchecked Sendable {
    /// Relay update interval.
    static let relayUpdateInterval: Duration = .hours(1)

    /// Tracker log.
    private let logger = Logger(label: "RelayCacheTracker")

    /// Relay cache.
    private let cache: RelayCacheProtocol

    private let backgroundTaskProvider: BackgroundTaskProviding

    /// Lock used for synchronization.
    private let relayCacheLock = NSLock()

    /// Internal operation queue.
    private let operationQueue = AsyncOperationQueue.makeSerial()

    /// A timer source used for periodic updates.
    private var timerSource: DispatchSourceTimer?

    /// A flag that indicates whether periodic updates are running.
    private var isPeriodicUpdatesEnabled = false

    /// API proxy.
    private let apiProxy: APIQuerying

    /// Memory cache.
    private var cachedRelays: CachedRelays?

    init(relayCache: RelayCacheProtocol, backgroundTaskProvider: BackgroundTaskProviding, apiProxy: APIQuerying) {
        self.backgroundTaskProvider = backgroundTaskProvider
        self.apiProxy = apiProxy
        cache = relayCache

        do {
            cachedRelays = try cache.read()
            try hotfixRelaysThatDoNotHaveFeatures()
            if let cachedRelays {
                for wg in cachedRelays.relays.wireguard.relays {
                    if wg.shadowsocksExtraAddrIn?.contains(where: { IPv6Address($0) != nil }) == false {
                        print("🦀 node without IPv6 shadowsocks: \(wg.hostname)")
                    }
                }
            }

            #if NEVER_IN_PRODUCTION
                // If relay list is empty with no digest, fetch on next run loop (non-production builds only)
                // Deferred to avoid circular initialization issues with API client
                if let cachedRelays, cachedRelays.relays.isEmpty, cachedRelays.digest == nil {
                    DispatchQueue.main.async { [weak self] in
                        self?.logger.debug("Relay list is empty, triggering immediate fetch.")
                        _ = self?.updateRelays(completionHandler: nil)
                    }
                }
            #endif
        } catch {
            logger.error(
                error: error,
                message: "Failed to read the relay cache during initialization."
            )

            _ = updateRelays(completionHandler: nil)
        }
    }

    /// This method updates the cached relay to include "feature" information
    ///
    /// This is a hotfix meant to upgrade clients shipped with 2025.6 or before that did not have
    /// feature information in their representation of `ServerRelay`.
    /// If a version <= 2025.6 is installed less than an hour before a new upgrade,
    /// no servers will be shown in locations when filtering for relays requiring a certain feature.
    ///
    /// > Info: `relayCacheLock` does not need to be accessed here, this method should be ran from `init` only.
    private func hotfixRelaysThatDoNotHaveFeatures() throws {
        guard let cachedRelays else { return }
        let featurePropertyMissing = cachedRelays.relays.wireguard.relays.first { $0.features != nil } == nil
        // If the cached relays already have daita information, this fix is not necessary
        guard featurePropertyMissing else { return }

        let preBundledRelays = try cache.readPrebundledRelays().relays
        let preBundledFeatureRelays = preBundledRelays.wireguard.relays.filter { $0.features != nil }
        var cachedRelaysWithFixedFeatures = cachedRelays.relays.wireguard.relays

        // For each relay with features in the prebundled relays, find the corresponding relay
        // in the cache by matching relay hostnames and update it.
        for index in 0..<cachedRelaysWithFixedFeatures.endIndex {
            let relay = cachedRelaysWithFixedFeatures[index]
            preBundledFeatureRelays.forEach {
                if $0.hostname == relay.hostname {
                    cachedRelaysWithFixedFeatures[index] = relay.override(features: $0.features)
                }
            }
        }

        let wireguard = REST.ServerWireguardTunnels(
            ipv4Gateway:
                cachedRelays.relays.wireguard.ipv4Gateway,
            ipv6Gateway: cachedRelays.relays.wireguard.ipv6Gateway,
            portRanges: cachedRelays.relays.wireguard.portRanges,
            relays: cachedRelaysWithFixedFeatures,
            shadowsocksPortRanges: cachedRelays.relays.wireguard.shadowsocksPortRanges
        )

        let updatedRelays = REST.ServerRelaysResponse(
            locations: cachedRelays.relays.locations,
            wireguard: wireguard,
            bridge: cachedRelays.relays.bridge
        )

        let updatedRawRelayData = try REST.Coding.makeJSONEncoder().encode(updatedRelays)
        let updatedCachedRelays = try StoredRelays(
            digest: cachedRelays.digest,
            timestamp: cachedRelays.timestamp,
            rawData: updatedRawRelayData,
            updatedAt: cachedRelays.updatedAt
        )

        try cache.write(record: updatedCachedRelays)
        self.cachedRelays = CachedRelays(
            digest: cachedRelays.digest,
            timestamp: cachedRelays.timestamp,
            relays: updatedRelays,
            updatedAt: cachedRelays.updatedAt
        )
    }

    func startPeriodicUpdates() {
        relayCacheLock.withLock {
            guard !isPeriodicUpdatesEnabled else { return }

            logger.debug("Start periodic relay updates.")

            isPeriodicUpdatesEnabled = true

            let nextUpdate = _getNextUpdateDate()

            scheduleRepeatingTimer(startTime: .now() + nextUpdate.timeIntervalSinceNow)
        }
    }

    func stopPeriodicUpdates() {
        relayCacheLock.withLock {
            guard isPeriodicUpdatesEnabled else { return }

            logger.debug("Stop periodic relay updates.")

            isPeriodicUpdatesEnabled = false

            timerSource?.cancel()
            timerSource = nil
        }
    }

    func updateRelays(completionHandler: ((sending Result<RelaysFetchResult, Error>) -> Void)? = nil)
        -> Cancellable
    {
        performUpdate(shouldThrottle: true, completionHandler: completionHandler)
    }

    func fetchRelays(completionHandler: ((sending Result<RelaysFetchResult, Error>) -> Void)? = nil)
        -> Cancellable
    {
        performUpdate(shouldThrottle: false, completionHandler: completionHandler)
    }

    func updateRelays() async throws -> RelaysFetchResult {
        try await withCheckedThrowingContinuation { continuation in
            _ = self.updateRelays { result in
                continuation.resume(with: result)
            }
        }
    }

    func fetchRelays() async throws -> RelaysFetchResult {
        try await withCheckedThrowingContinuation { continuation in
            _ = self.fetchRelays { result in
                continuation.resume(with: result)
            }
        }
    }

    func getCachedRelays() throws -> CachedRelays {
        try relayCacheLock.withLock {
            if let cachedRelays {
                return cachedRelays
            } else {
                throw NoCachedRelaysError()
            }
        }
    }

    func refreshCachedRelays() throws {
        let newCachedRelays = try cache.read()

        relayCacheLock.withLock {
            cachedRelays = newCachedRelays
        }
    }

    func getNextUpdateDate() -> Date {
        relayCacheLock.withLock {
            _getNextUpdateDate()
        }
    }

    // MARK: - Private

    private func performUpdate(
        shouldThrottle: Bool,
        completionHandler: ((sending Result<RelaysFetchResult, Error>) -> Void)? = nil
    ) -> Cancellable {
        let operation = ResultBlockOperation<RelaysFetchResult> { finish in
            let cachedRelays = try? self.getCachedRelays()

            if shouldThrottle, self.getNextUpdateDate() > Date() {
                finish(.success(.throttled))
                return AnyCancellable()
            }

            var sigsum: (String, Int64)? = nil
            if let cachedRelays, let digest = cachedRelays.digest, let timestamp = cachedRelays.timestamp {
                sigsum = (digest, timestamp)
            }
            return self.apiProxy.getRelays(sigsum: sigsum, retryStrategy: .noRetry) { result in
                // If the API gave us an okay but empty response we return it as not modified
                finish(self.handleResponse(result: result.map({ $0 ?? .notModified })))
            }
        }

        operation.addObserver(
            BackgroundObserver(
                backgroundTaskProvider: backgroundTaskProvider,
                name: "Update relays",
                cancelUponExpiration: true
            )
        )

        operation.completionQueue = .main
        operation.completionHandler = completionHandler

        operationQueue.addOperation(operation)

        return operation
    }

    private func _getNextUpdateDate() -> Date {
        let now = Date()

        guard let cachedRelays else {
            return now
        }

        #if NEVER_IN_PRODUCTION
            // Empty relays can always update immediately in non-production builds
            if cachedRelays.relays.isEmpty {
                return now
            }
        #endif

        let nextUpdate = cachedRelays.updatedAt.addingTimeInterval(Self.relayUpdateInterval.timeInterval)

        return max(nextUpdate, Date())
    }

    private func handleResponse(result: Result<REST.ServerRelaysCacheResponse, Error>)
        -> Result<RelaysFetchResult, Error>
    {
        result.tryMap { response -> RelaysFetchResult in
            switch response {
            case let .newContent(digest, timestamp, rawData):
                try self.storeResponse(digest: digest, timestamp: timestamp, rawData: rawData)

                return .newContent

            case .notModified:
                return .sameContent
            }
        }.inspectError { error in
            guard !error.isOperationCancellationError else { return }

            logger.error(
                error: error,
                message: "Failed to update relays."
            )
        }
    }

    private func storeResponse(digest: String?, timestamp: Int64?, rawData: Data) throws {
        let storedRelays = try StoredRelays(
            digest: digest,
            timestamp: timestamp,
            rawData: rawData,
            updatedAt: Date()
        )

        try cache.write(record: storedRelays)
        try refreshCachedRelays()
    }

    private func scheduleRepeatingTimer(startTime: DispatchWallTime) {
        let timerSource = DispatchSource.makeTimerSource()
        timerSource.setEventHandler { [weak self] in
            _ = self?.updateRelays(completionHandler: nil)
        }

        timerSource.schedule(
            wallDeadline: startTime,
            repeating: Self.relayUpdateInterval.timeInterval
        )
        timerSource.activate()

        self.timerSource = timerSource
    }
}

/// Type describing the result of an attempt to fetch the new relay list from server.
enum RelaysFetchResult: CustomStringConvertible {
    /// Request to update relays was throttled.
    case throttled

    /// Refreshed relays but the same content was found on remote.
    case sameContent

    /// Refreshed relays with new content.
    case newContent

    var description: String {
        switch self {
        case .throttled:
            return "throttled"
        case .sameContent:
            return "same content"
        case .newContent:
            return "new content"
        }
    }
}

struct NoCachedRelaysError: LocalizedError {
    var errorDescription: String? {
        "Relay cache is empty."
    }
}
