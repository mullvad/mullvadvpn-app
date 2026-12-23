// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import Interactors
import MullvadMockData
import MullvadSettings
import Services
import SwiftUI
import ViewModels
import iOSViews

#Preview {
    NavigationView {
        ListAccessMethodView(
            factory: AccessMethodViewModelFactory(
                repository: AccessMethodRepository(
                    shadowsocksCiphers: ["a", "b", "c"],
                    settingsStore: InMemorySettingsStore<SettingNotFound>()
                ),
                proxyConfigurationTester: ProxyConfigurationTester(apiProxy: APIProxyStub()),
                breadcrumbsProvider: BreadcrumbsProvider()),
        )
        .preferredColorScheme(.dark)
    }
}
