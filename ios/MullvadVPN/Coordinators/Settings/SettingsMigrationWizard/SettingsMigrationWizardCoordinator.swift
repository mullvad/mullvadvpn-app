// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import Logging
import MullvadSettings
import Routing
import SwiftUI
import ViewModels
import iOSViews

class SettingsMigrationWizardCoordinator: Coordinator, SettingsChildCoordinator, Presentable, Presenting {
    private let logger = Logger(label: "SettingsMigrationWizardCoordinator")
    private let navigationController: UINavigationController
    private let viewModel: SettingsMigrationWizardViewModel
    private let route: AppRoute

    var presentedViewController: UIViewController {
        navigationController
    }

    var didFinish: ((SettingsMigrationWizardCoordinator, Bool) -> Void)?

    init(
        navigationController: UINavigationController,
        route: AppRoute,
        viewModel: SettingsMigrationWizardViewModel
    ) {
        self.navigationController = navigationController
        self.route = route
        self.viewModel = viewModel
        super.init()
    }

    func start(animated: Bool) {
        let view = SettingsMigrationWizardView(viewModel: viewModel) {
            [weak self] in
            guard let self else { return }
            logger.info("the migrated settings wizard has completed")
            didFinish?(self, true)
        }

        let host = UIHostingController(rootView: view)
        host.view.setAccessibilityIdentifier(.settingsMigrationCompleteView)
        host.navigationItem.largeTitleDisplayMode = .never
        customiseNavigation(on: host)

        navigationController.pushViewController(host, animated: animated)
    }

    private func customiseNavigation(on viewController: UIViewController) {
        if route == .settingsMigrationWizard {
            let closeButton = UIBarButtonItem(
                image: .Buttons.close,
                primaryAction: UIAction(handler: { [weak self] _ in
                    guard let self else { return }
                    didFinish?(self, false)
                })
            )
            viewController.navigationItem.leftBarButtonItem = closeButton
        }
    }
}
