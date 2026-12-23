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
import MullvadSettings

public final class TunnelBlockObserver: TunnelObserver, @unchecked Sendable {
    public typealias DidLoadConfigurationHandler = (TunnelManager) -> Void
    public typealias DidUpdateTunnelStatusHandler = (TunnelManager, TunnelStatus) -> Void
    public typealias DidUpdateDeviceStateHandler = (
        _ tunnelManager: TunnelManager,
        _ deviceState: DeviceState,
        _ previousDeviceState: DeviceState
    ) -> Void
    public typealias DidUpdateTunnelSettingsHandler = (TunnelManager, LatestTunnelSettings) -> Void
    public typealias DidFailWithErrorHandler = (TunnelManager, Error) -> Void

    private let didLoadConfiguration: DidLoadConfigurationHandler?
    private let didUpdateTunnelStatus: DidUpdateTunnelStatusHandler?
    private let didUpdateDeviceState: DidUpdateDeviceStateHandler?
    private let didUpdateTunnelSettings: DidUpdateTunnelSettingsHandler?
    private let didFailWithError: DidFailWithErrorHandler?

    public init(
        didLoadConfiguration: DidLoadConfigurationHandler? = nil,
        didUpdateTunnelStatus: DidUpdateTunnelStatusHandler? = nil,
        didUpdateDeviceState: DidUpdateDeviceStateHandler? = nil,
        didUpdateTunnelSettings: DidUpdateTunnelSettingsHandler? = nil,
        didFailWithError: DidFailWithErrorHandler? = nil
    ) {
        self.didLoadConfiguration = didLoadConfiguration
        self.didUpdateTunnelStatus = didUpdateTunnelStatus
        self.didUpdateDeviceState = didUpdateDeviceState
        self.didUpdateTunnelSettings = didUpdateTunnelSettings
        self.didFailWithError = didFailWithError
    }

    public func tunnelManagerDidLoadConfiguration(_ manager: TunnelManager) {
        didLoadConfiguration?(manager)
    }

    public func tunnelManager(_ manager: TunnelManager, didUpdateTunnelStatus tunnelStatus: TunnelStatus) {
        didUpdateTunnelStatus?(manager, tunnelStatus)
    }

    public func tunnelManager(
        _ manager: TunnelManager,
        didUpdateDeviceState deviceState: DeviceState,
        previousDeviceState: DeviceState
    ) {
        didUpdateDeviceState?(manager, deviceState, previousDeviceState)
    }

    public func tunnelManager(_ manager: TunnelManager, didUpdateTunnelSettings tunnelSettings: LatestTunnelSettings) {
        didUpdateTunnelSettings?(manager, tunnelSettings)
    }

    public func tunnelManager(_ manager: TunnelManager, didFailWithError error: Error) {
        didFailWithError?(manager, error)
    }
}
