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
import MullvadREST
import MullvadSettings
import Services

public final class VPNSettingsInteractor {
    public let tunnelManager: TunnelManager
    private var tunnelObserver: TunnelObserver?
    private let relayCacheTracker: RelayCacheTracker

    public var tunnelSettingsDidChange: ((LatestTunnelSettings) -> Void)?

    public var tunnelSettings: LatestTunnelSettings {
        tunnelManager.settings
    }

    public var cachedRelays: CachedRelays? {
        try? relayCacheTracker.getCachedRelays()
    }

    public init(tunnelManager: TunnelManager, relayCacheTracker: RelayCacheTracker) {
        self.tunnelManager = tunnelManager
        self.relayCacheTracker = relayCacheTracker

        let tunnelObserver =
            TunnelBlockObserver(didUpdateTunnelSettings: { [weak self] _, newSettings in
                self?.tunnelSettingsDidChange?(newSettings)
            })
        self.tunnelObserver = tunnelObserver
        tunnelManager.addObserver(tunnelObserver)
    }

    public func updateSettings(_ changes: [TunnelSettingsUpdate]) {
        tunnelManager.updateSettings(changes)
    }
}
