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
import MullvadSettings
import NetworkExtension
import Operations
import PacketTunnelCore

public class StartTunnelOperation: ResultOperation<Void>, @unchecked Sendable {
    typealias EncodeErrorHandler = (Error) -> Void

    private let interactor: TunnelInteractor
    private let logger = Logger(label: "StartTunnelOperation")

    init(
        dispatchQueue: DispatchQueue,
        interactor: TunnelInteractor,
        completionHandler: @escaping CompletionHandler
    ) {
        self.interactor = interactor

        super.init(
            dispatchQueue: dispatchQueue,
            completionQueue: dispatchQueue,
            completionHandler: completionHandler
        )
    }

    public override func main() {
        Task {
            guard case .loggedIn = await interactor.getDeviceState() else {
                finish(result: .failure(InvalidDeviceStateError()))
                return
            }

            switch await interactor.getTunnelStatus().state {
            case .disconnecting(.nothing):
                await interactor.updateTunnelStatus { tunnelStatus in
                    tunnelStatus = TunnelStatus()
                    tunnelStatus.state = .disconnecting(.reconnect)
                }
                finish(result: .success(()))

            case .disconnected, .pendingReconnect, .waitingForConnectivity:
                // Capture settings on internalQueue before entering async context.
                let settings = interactor.settings
                do {
                    try await makeTunnelProviderAndStartTunnel(settings: settings)
                    self.finish(result: .success(()))
                } catch {
                    self.finish(result: .failure(error))
                }

            default:
                finish(result: .success(()))
            }
        }
    }

    private func makeTunnelProviderAndStartTunnel(settings: LatestTunnelSettings) async throws {
        let tunnel = try await makeTunnelProvider(settings: settings)
        try await self.startTunnel(tunnel: tunnel, settings: settings)
    }

    private func startTunnel(tunnel: any TunnelProtocol, settings: LatestTunnelSettings) async throws {
        let selectedRelays = try? await interactor.selectRelays()
        var tunnelOptions = PacketTunnelOptions()

        do {
            if let selectedRelays {
                try tunnelOptions.setSelectedRelays(selectedRelays)
            }
        } catch {
            logger.error(
                error: error,
                message: "Failed to encode the selector result."
            )
        }

        await interactor.setTunnel(tunnel, shouldRefreshTunnelState: false)

        await interactor.updateTunnelStatus { tunnelStatus in
            tunnelStatus = TunnelStatus()
            tunnelStatus.state = .connecting(
                selectedRelays,
                isPostQuantum: settings.tunnelQuantumResistance.isEnabled,
                isDaita: settings.daita.isEnabled
            )
        }

        try await tunnel.start(options: tunnelOptions.rawOptions())
    }

    private func makeTunnelProvider(settings: LatestTunnelSettings) async throws -> any TunnelProtocol {
        let tunnel =
            if let persistentTunnel = await interactor.getPersistentTunnel() {
                persistentTunnel
            } else {
                await interactor.createNewTunnel()
            }

        let configuration = TunnelConfiguration(
            includeAllNetworks: settings.includeAllNetworks.includeAllNetworksIsEnabled,
            excludeLocalNetworks: settings.includeAllNetworks.localNetworkSharingIsEnabled
        )

        await tunnel.setConfiguration(configuration)
        try await tunnel.saveToPreferences()
        return tunnel
    }
}
