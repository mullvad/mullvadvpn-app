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
import MullvadLogging
import MullvadREST
import MullvadSettings
import Operations
import Routing
import Services
import SwiftUI
import UIKit
import ViewModels
import iOSViews

/// Top-level settings coordinator.
final class SettingsCoordinator: Coordinator, Presentable, Presenting, UINavigationControllerDelegate, Sendable {
    private let logger = Logger(label: "SettingsNavigationCoordinator")

    private var currentRoute: SettingsNavigationRoute?
    nonisolated(unsafe) private var modalRoute: SettingsNavigationRoute?
    private let interactorFactory: SettingsInteractorFactory
    private let accessMethodRepository: AccessMethodRepositoryProtocol
    private let appPreferences: AppPreferencesDataSource
    private let relaySelectorWrapper: RelaySelectorWrapper
    private let breadcrumbsProvider: BreadcrumbsProvider
    private var viewControllerFactory: SettingsViewControllerFactory?
    private let problemReportViewModel: ProblemReportViewModel
    private var alertPresenter: AlertPresenter?

    var didUpdateNotificationSettings: ((NotificationSettings) -> Void)? {
        didSet {
            viewControllerFactory?.didUpdateNotificationSettings = { [weak self] newValue in
                guard let self else { return }
                didUpdateNotificationSettings?(newValue)
            }
        }
    }

    var didCompleteMigrationWizard: ((Bool) -> Void)? {
        didSet {
            viewControllerFactory?.didCompleteMigrationWizard = { [weak self] hasCompletedMigrationWizard in
                guard let self else { return }
                didCompleteMigrationWizard?(hasCompletedMigrationWizard)
            }
        }
    }

    let navigationController: UINavigationController

    var presentedViewController: UIViewController {
        navigationController
    }

    /// Event handler invoked when navigating bebtween child routes within the horizontal stack.
    var willNavigate:
        (
            (
                _ coordinator: SettingsCoordinator,
                _ from: SettingsNavigationRoute?,
                _ to: SettingsNavigationRoute
            ) -> Void
        )?

    /// Event handler invoked when coordinator and its view hierarchy should be dismissed.
    nonisolated(unsafe) var didFinish: (@Sendable (SettingsCoordinator) -> Void)?

    /// Designated initializer.
    /// - Parameters:
    ///   - navigationController: a navigation controller that the coordinator will be managing.
    ///   - interactorFactory: an instance of a factory that produces interactors for the child routes.
    init(
        navigationController: UINavigationController,
        interactorFactory: SettingsInteractorFactory,
        accessMethodRepository: AccessMethodRepositoryProtocol,
        proxyConfigurationTester: ProxyConfigurationTesterProtocol,
        ipOverrideRepository: IPOverrideRepository,
        appPreferences: AppPreferencesDataSource,
        relaySelectorWrapper: RelaySelectorWrapper,
        problemReportViewModel: ProblemReportViewModel,
        breadcrumbsProvider: BreadcrumbsProvider
    ) {
        self.navigationController = navigationController
        self.interactorFactory = interactorFactory
        self.accessMethodRepository = accessMethodRepository
        self.relaySelectorWrapper = relaySelectorWrapper
        self.appPreferences = appPreferences
        self.problemReportViewModel = problemReportViewModel
        self.breadcrumbsProvider = breadcrumbsProvider

        super.init()

        alertPresenter = AlertPresenter(context: self)

        viewControllerFactory = SettingsViewControllerFactory(
            interactorFactory: interactorFactory,
            accessMethodRepository: accessMethodRepository,
            proxyConfigurationTester: proxyConfigurationTester,
            breadcrumbsProvider: breadcrumbsProvider,
            ipOverrideRepository: ipOverrideRepository,
            navigationController: navigationController,
            alertPresenter: AlertPresenter(context: self),
            relaySelectorWrapper: relaySelectorWrapper,
            appPreferences: appPreferences,
            problemReportViewModel: problemReportViewModel
        )
    }

    /// Start the coordinator fllow.
    /// - Parameter initialRoute: the initial route to display.
    func start(initialRoute: SettingsNavigationRoute? = nil) {
        navigationController.navigationBar.prefersLargeTitles = true
        navigationController.delegate = self

        push(from: makeChild(for: .root), animated: false)
        if let initialRoute, initialRoute != .root {
            push(from: makeChild(for: initialRoute), animated: false)
        }
    }

    // MARK: - Navigation

    /// Request navigation to the specific route.
    ///
    /// - Parameters:
    ///   - route: the route to present.
    ///   - animated: whether transition should be animated.
    ///   - completion: a completion handler, typically called immediately for horizontal navigation and
    func navigate(
        to route: SettingsNavigationRoute,
        animated: Bool,
        completion: (@Sendable @MainActor () -> Void)? = nil
    ) {
        switch route {
        case .root:
            popToRoot(animated: animated)
            completion?()

        case .faq:
            guard modalRoute == nil else {
                completion?()
                return
            }

            modalRoute = route

            logger.debug("Show modal \(route)")

            let safariCoordinator = SafariCoordinator(url: ApplicationConfiguration.faqAndGuidesURL())
            safariCoordinator.didFinish = { [weak self] in
                self?.modalRoute = nil
            }

            presentChild(safariCoordinator, animated: animated, completion: completion)

        case .language:
            logger.debug("Show App's settings for \(route)")

            showDisconnectWarningAlert {
                if let url = URL(string: UIApplication.openSettingsURLString) {
                    if UIApplication.shared.canOpenURL(url) {
                        UIApplication.shared.open(url, options: [:], completionHandler: nil)
                    }
                }
            }

        default:
            // Ignore navigation if the route is already presented.
            guard currentRoute != route else {
                completion?()
                return
            }

            let child = makeChild(for: route)

            // Pop to root first, then push the child.
            if navigationController.viewControllers.count > 1 {
                popToRoot(animated: animated)
            }
            push(from: child, animated: animated)

            completion?()
        }
    }

    // MARK: - UINavigationControllerDelegate

    func navigationController(
        _ navigationController: UINavigationController,
        willShow viewController: UIViewController,
        animated: Bool
    ) {
        /*
         Navigation controller calls this delegate method on `viewWillAppear`, for instance during cancellation
         of interactive dismissal of a modally presented settings navigation controller, so it's important that we
         ignore repeating routes.
         */
        guard let route = route(for: viewController), currentRoute != route else { return }

        logger.debug(
            "Navigate from \(currentRoute.map { "\($0)" } ?? "none") -> \(route)"
        )

        willNavigate?(self, currentRoute, route)

        currentRoute = route

        // Release child coordinators when moving to root.
        if case .root = route {
            releaseChildren()
        }
    }

    private func showDisconnectWarningAlert(completion: @escaping () -> Void) {
        // Show alert if network is down or tunnel is not secured.
        guard
            interactorFactory.tunnelManager.tunnelStatus.state != .error(.offline)
                && interactorFactory.tunnelManager.tunnelStatus.state.isSecured
        else {
            completion()
            return
        }

        let presentation = AlertPresentation(
            id: "settings-disconnect-warning-alert",
            icon: .alert,
            message: [
                NSLocalizedString(
                    "Changing language requires restarting the VPN connection, which will disconnect "
                        + "you and briefly expose your traffic. To prevent this, manually enable "
                        + "Airplane Mode and turn off Wi-Fi before continuing.", comment: ""),
                NSLocalizedString("Would you like to continue?", comment: ""),
            ].joinedParagraphs(lineBreaks: 1),
            buttons: [
                AlertAction(
                    title: NSLocalizedString("Cancel", comment: ""),
                    style: .default
                ),
                AlertAction(
                    title: NSLocalizedString("Yes, continue", comment: ""),
                    style: .destructive,
                    handler: completion
                ),
            ]
        )

        alertPresenter?.showAlert(presentation: presentation, animated: true)
    }

    // MARK: - Route handling

    /// Pop to root route.
    /// - Parameter animated: whether to animate the transition.
    private func popToRoot(animated: Bool) {
        navigationController.popToRootViewController(animated: animated)
        releaseChildren()
    }

    /// Push the child into navigation stack.
    /// - Parameters:
    ///   - result: the result of creating a child representing a route.
    ///   - animated: whether to animate the transition.
    private func push(from result: SettingsViewControllerFactory.MakeChildResult, animated: Bool) {
        switch result {
        case let .viewController(vc):
            navigationController.pushViewController(vc, animated: animated)

        case let .childCoordinator(child):
            addChild(child)
            child.start(animated: animated)

        case .failed:
            break
        }
    }

    /// Release all child coordinators conforming to ``SettingsChildCoordinator`` protocol.
    private func releaseChildren() {
        childCoordinators.forEach { coordinator in
            if coordinator is SettingsChildCoordinator {
                coordinator.removeFromParent()
            }
        }
    }

    // MARK: - Route mapping

    /// Produce a view controller or a child coordinator representing the route.
    /// - Parameter route: the route for which to request the new view controller or child coordinator.
    /// - Returns: a result of creating a child for the route.
    private func makeChild(for route: SettingsNavigationRoute) -> SettingsViewControllerFactory.MakeChildResult {
        if route == .root {
            return .viewController(makeRootViewController())
        } else {
            return viewControllerFactory?.makeRoute(for: route) ?? .failed
        }
    }

    private func makeRootViewController() -> UIViewController {
        let viewModel = SettingsViewModel(
            tunnelManager: interactorFactory.tunnelManager,
            appPreferences: appPreferences,
            breadcrumbsProvider: breadcrumbsProvider
        )
        let view = SettingsView(viewModel: viewModel) { [weak self] route in
            self?.navigate(to: route, animated: true)
        }

        let host = UIHostingController(rootView: view)
        host.navigationItem.title = NSLocalizedString("Settings", comment: "")
        let doneButton = UIBarButtonItem.mullvadDoneButton(
            primaryAction: UIAction(handler: { [weak self] _ in
                guard let self else { return }
                didFinish?(self)
            })
        )
        doneButton.setAccessibilityIdentifier(.settingsDoneButton)
        host.navigationItem.rightBarButtonItem = doneButton

        return host
    }

    /// Map the view controller to the individual route.
    /// - Parameter viewController: an instance of a view controller within the navigation stack.
    /// - Returns: a route upon success, otherwise `nil`.
    private func route(for viewController: UIViewController) -> SettingsNavigationRoute? {
        switch viewController {
        case is UIHostingController<SettingsView>:
            return .root
        case is UIHostingController<SettingsDAITAView<DAITATunnelSettingsViewModel>>:
            return .daita
        case is UIHostingController<SettingsMultihopView>:
            return .multihop
        case is UIHostingController<VPNSettingsNavigationView>:
            return .vpnSettings
        case is UIHostingController<IncludeAllNetworksSettingsView<IncludeAllNetworksSettingsViewModelImpl>>:
            return .includeAllNetworks
        case is UIHostingController<ListAccessMethodView>:
            return .apiAccess
        case is UIHostingController<NotificationSettingsView<NotificationSettingsViewModel>>:
            return .notificationSettings
        case is UIHostingController<ChangeLogView<ChangeLogViewModel>>:
            return .changelog
        case is UIHostingController<ProblemReportView>:
            return .problemReport
        default:
            return nil
        }
    }
}
