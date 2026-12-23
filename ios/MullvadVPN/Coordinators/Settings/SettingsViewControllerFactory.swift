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
import MullvadREST
import MullvadSettings
import Routing
import Services
import SwiftUI
import UIKit
import ViewModels
import iOSViews

@MainActor
final class SettingsViewControllerFactory {
    /// The result of creating a child representing a route.
    enum MakeChildResult {
        /// View controller that should be pushed into navigation stack.
        case viewController(UIViewController)

        /// Child coordinator that should be added to the children hierarchy.
        /// The child is responsive for presenting itself.
        case childCoordinator(SettingsChildCoordinator)

        /// Failure to produce a child.
        case failed
    }

    private let interactorFactory: SettingsInteractorFactory
    private let accessMethodRepository: AccessMethodRepositoryProtocol
    private let proxyConfigurationTester: ProxyConfigurationTesterProtocol
    private let breadcrumbsProvider: BreadcrumbsProvider
    private let ipOverrideRepository: IPOverrideRepository
    private let relaySelectorWrapper: RelaySelectorWrapper

    private let navigationController: UINavigationController
    private let alertPresenter: AlertPresenter
    private var appPreferences: AppPreferencesDataSource
    private let problemReportViewModel: ProblemReportViewModel

    var didUpdateNotificationSettings: ((NotificationSettings) -> Void)?
    var didCompleteMigrationWizard: ((Bool) -> Void)?

    init(
        interactorFactory: SettingsInteractorFactory,
        accessMethodRepository: AccessMethodRepositoryProtocol,
        proxyConfigurationTester: ProxyConfigurationTesterProtocol,
        breadcrumbsProvider: BreadcrumbsProvider,
        ipOverrideRepository: IPOverrideRepository,
        navigationController: UINavigationController,
        alertPresenter: AlertPresenter,
        relaySelectorWrapper: RelaySelectorWrapper,
        appPreferences: AppPreferencesDataSource,
        problemReportViewModel: ProblemReportViewModel
    ) {
        self.interactorFactory = interactorFactory
        self.accessMethodRepository = accessMethodRepository
        self.proxyConfigurationTester = proxyConfigurationTester
        self.breadcrumbsProvider = breadcrumbsProvider
        self.ipOverrideRepository = ipOverrideRepository
        self.navigationController = navigationController
        self.relaySelectorWrapper = relaySelectorWrapper
        self.alertPresenter = alertPresenter
        self.appPreferences = appPreferences
        self.problemReportViewModel = problemReportViewModel
    }

    func makeRoute(for route: SettingsNavigationRoute) -> MakeChildResult {
        switch route {
        case .root:
            // Handled in SettingsCoordinator.
            .failed
        case .faq:
            // Handled separately and presented as a modal.
            .failed
        case .language:
            // Handled separately and presented settings.
            .failed
        case .vpnSettings:
            makeVPNSettingsViewCoordinator()
        case .problemReport:
            makeProblemReportViewController()
        case .apiAccess:
            makeAPIAccessCoordinator()
        case .changelog:
            makeChangelogCoordinator()
        case .multihop:
            makeMultihopCoordinator()
        case .daita:
            makeDAITASettingsCoordinator()
        case .notificationSettings:
            makeNotificationSettingsCoordinator()
        case .includeAllNetworks:
            makeIncludeAllNetworksSettingsCoordinator()
        case .migratedSettings:
            makeMigratedSettingsCoordinator()
        }
    }

    private func makeVPNSettingsViewCoordinator() -> MakeChildResult {
        return .childCoordinator(
            VPNSettingsCoordinator(
                navigationController: navigationController,
                interactorFactory: interactorFactory,
                ipOverrideRepository: ipOverrideRepository,
                route: .settings(.vpnSettings)
            ))
    }

    private func makeProblemReportViewController() -> MakeChildResult {
        problemReportViewModel.prepareForReuse()
        let viewController = UIHostingController(
            rootView: ProblemReportView(
                viewModel: problemReportViewModel
            ).navigationBarBackButtonHidden(true)
        )
        // For reasons known only to the SwiftUI gods, the hosting view's `backgroundColor` is
        // `.white` by default. Which is not a problem, except during navigation transitions,
        // where the SwiftUI view is scaled down, jarringly exposing the white backing.
        // This is mitigated by explicitly setting the colour here.
        viewController.view.backgroundColor = UIColor.secondaryColor
        viewController.navigationItem.leftBarButtonItem = UIBarButtonItem.mullvadBackButton(
            navigationController: navigationController)
        return .viewController(
            viewController
        )
    }

    private func makeAPIAccessCoordinator() -> MakeChildResult {
        return .childCoordinator(
            ListAccessMethodCoordinator(
                navigationController: navigationController,
                accessMethodRepository: accessMethodRepository,
                proxyConfigurationTester: proxyConfigurationTester,
                breadcrumbsProvider: breadcrumbsProvider,
                route: .settings(.apiAccess)
            ))
    }

    private func makeChangelogCoordinator() -> MakeChildResult {
        return .childCoordinator(
            ChangeLogCoordinator(
                route: .settings(.changelog),
                navigationController: navigationController,
                viewModel: ChangeLogViewModel(changeLogReader: ChangeLogReader())
            )
        )
    }

    private func makeMultihopCoordinator() -> MakeChildResult {
        let viewModel = MultihopTunnelSettingsViewModel(tunnelManager: interactorFactory.tunnelManager)
        let coordinator = MultihopSettingsCoordinator(
            navigationController: navigationController,
            route: .settings(.multihop),
            viewModel: viewModel
        )

        return .childCoordinator(coordinator)
    }

    private func makeDAITASettingsCoordinator() -> MakeChildResult {
        let viewModel = DAITATunnelSettingsViewModel(tunnelManager: interactorFactory.tunnelManager)
        let coordinator = DAITASettingsCoordinator(
            navigationController: navigationController,
            route: .settings(.daita),
            viewModel: viewModel
        )

        return .childCoordinator(coordinator)
    }

    private func makeNotificationSettingsCoordinator() -> MakeChildResult {
        let coordinator = NotificationSettingsCoordinator(
            navigationController: navigationController,
            viewModel: NotificationSettingsViewModel(settings: appPreferences.notificationSettings)
        )
        coordinator.didUpdateNotificationSettings = { [weak self] _, newValue in
            guard let self else { return }
            appPreferences.notificationSettings = newValue
            didUpdateNotificationSettings?(newValue)
        }

        return .childCoordinator(coordinator)
    }

    private func makeIncludeAllNetworksSettingsCoordinator() -> MakeChildResult {
        let viewModel = IncludeAllNetworksSettingsViewModelImpl(
            tunnelManager: interactorFactory.tunnelManager,
            appPreferences: appPreferences
        )
        let coordinator = IncludeAllNetworksSettingsCoordinator(
            navigationController: navigationController,
            route: .settings(.includeAllNetworks),
            viewModel: viewModel
        )

        return .childCoordinator(coordinator)
    }

    private func makeMigratedSettingsCoordinator() -> MakeChildResult {
        guard var preMigrationSettings = appPreferences.migratedSettingsState.preMigrationSettings,
            let migrationResult = try? MultihopMigrationTrackerFactory.make(relaySelectorWrapper).run(
                input: &preMigrationSettings)
        else {
            return .failed
        }

        let viewModel = SettingsMigrationWizardViewModel(
            tunnelManager: interactorFactory.tunnelManager,
            output: migrationResult)

        let coordinator = SettingsMigrationWizardCoordinator(
            navigationController: navigationController,
            route: .settings(.migratedSettings),
            viewModel: viewModel)

        coordinator.didFinish = { [weak self] coordinator, hasCompletedMigrationWizard in
            guard let self else { return }
            coordinator.removeFromParent()
            navigationController.popToRootViewController(animated: true)
            didCompleteMigrationWizard?(hasCompletedMigrationWizard)
        }
        return .childCoordinator(coordinator)
    }
}
