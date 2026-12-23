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
import Services

@MainActor
public class MultihopTunnelSettingsViewModel: ObservableObject {
    public enum ValidationError {
        case filters(state: MultihopState)
        case settings(state: MultihopState)
    }

    let tunnelManager: TunnelManager
    var tunnelObserver: TunnelObserver!

    public var didFailValidation: ((ValidationError) -> Void)?

    @Published public var automaticRoutingIsActive: Bool = false
    @Published public var multihopState: MultihopState {
        willSet(newValue) {
            guard newValue != multihopState else { return }
            tunnelManager.updateSettings([.multihop(newValue)])
        }
    }

    public required init(tunnelManager: TunnelManager) {
        self.tunnelManager = tunnelManager
        multihopState = tunnelManager.settings.tunnelMultihopState

        tunnelObserver = TunnelBlockObserver(
            didUpdateTunnelStatus: { [weak self] _, _ in
                Task { @MainActor [weak self] in
                    self?.updateAutomaticRoutingStatus()
                }
            },
            didUpdateTunnelSettings: { [weak self] _, newSettings in
                Task { @MainActor [weak self] in
                    self?.multihopState = newSettings.tunnelMultihopState
                    self?.updateAutomaticRoutingStatus()
                }
            }
        )

        self.tunnelManager.addObserver(tunnelObserver)
        updateAutomaticRoutingStatus()
    }

    public func evaluate(setting: MultihopState) {
        if filtersWillBeOverridden(setting) {
            didFailValidation?(.filters(state: setting))
            return
        } else if stateIsIncompatible(setting) {
            didFailValidation?(.settings(state: setting))
            return
        }

        multihopState = setting
    }

    func filtersWillBeOverridden(_ state: MultihopState) -> Bool {
        let validator = MultihopValidator(
            tunnelSettings: tunnelManager.settings,
            relaySelector: tunnelManager.relaySelector
        )
        return validator.stateWillOverrideFilters(state)
    }

    func stateIsIncompatible(_ state: MultihopState) -> Bool {
        let validator = MultihopValidator(
            tunnelSettings: tunnelManager.settings,
            relaySelector: tunnelManager.relaySelector
        )
        return validator.stateIsIncompatible(state)
    }

    private func updateAutomaticRoutingStatus() {
        automaticRoutingIsActive =
            tunnelManager.settings.automaticMultihopIsEnabled
            && tunnelManager.tunnelStatus.state.isMultihop
    }
}
