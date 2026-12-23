// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import MullvadREST
import Routing
import Services
import SwiftUI
import UIKit
import ViewModels
import iOSViews

final class WelcomeCoordinator: Coordinator, Poppable, Presenting {
    private let navigationController: RootContainerViewController
    private let storePaymentManager: StorePaymentManager
    private let tunnelManager: TunnelManager
    private let accountsProxy: RESTAccountHandling

    private var viewController: UIHostingController<WelcomeView>?

    var didFinish: (() -> Void)?
    var didLogout: ((String) -> Void)?

    var presentedViewController: UIViewController {
        navigationController
    }

    init(
        navigationController: RootContainerViewController,
        storePaymentManager: StorePaymentManager,
        tunnelManager: TunnelManager,
        accountsProxy: RESTAccountHandling
    ) {
        self.navigationController = navigationController
        self.storePaymentManager = storePaymentManager
        self.tunnelManager = tunnelManager
        self.accountsProxy = accountsProxy
    }

    func start(animated: Bool) {
        let paymentViewModel = PaymentViewModel(paymentManager: storePaymentManager)
        let welcomeViewModel = WelcomeViewModel(
            interactor: WelcomeInteractor(tunnelManager: tunnelManager)
        )

        welcomeViewModel.didAddMoreCredit = { [weak self] in
            self?.showSetupAccountCompleted()
        }

        let controller = UIHostingRootController(
            rootView: WelcomeView(
                welcomeViewModel: welcomeViewModel,
                paymentViewModel: paymentViewModel
            )
        )
        controller.view.setAccessibilityIdentifier(.welcomeView)
        viewController = controller

        navigationController.pushViewController(controller, animated: animated)
    }

    func showSetupAccountCompleted() {
        let coordinator = SetupAccountCompletedCoordinator(navigationController: navigationController)
        coordinator.didFinish = { [weak self] coordinator in
            coordinator.removeFromParent()
            self?.didFinish?()
        }
        addChild(coordinator)
        coordinator.start(animated: true)
    }

    func popFromNavigationStack(animated: Bool, completion: (() -> Void)?) {
        guard let viewController,
            let index = navigationController.viewControllers.firstIndex(of: viewController)
        else {
            completion?()
            return
        }
        navigationController.setViewControllers(
            Array(navigationController.viewControllers[0..<index]),
            animated: animated,
            completion: completion
        )
    }
}
