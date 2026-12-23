// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import UIKit

/// Custom navigation controller that applies the custom appearance to itself.
public class CustomNavigationController: UINavigationController {
    public override var childForStatusBarHidden: UIViewController? {
        topViewController
    }

    public override var childForStatusBarStyle: UIViewController? {
        topViewController
    }

    public override func viewDidLoad() {
        super.viewDidLoad()

        navigationBar.configureCustomAppearance()
        interactivePopGestureRecognizer?.delegate = self
    }

    public override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()

        // Navigation bar updates the prompt color on layout so we have to force our own appearance on each layout pass.
        navigationBar.overridePromptColor()
    }
}

extension CustomNavigationController: UIGestureRecognizerDelegate {
    public func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
        return viewControllers.count > 1
    }

    // To make it works also with ScrollView
    public func gestureRecognizer(
        _ gestureRecognizer: UIGestureRecognizer,
        shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer
    ) -> Bool {
        true
    }
}

extension UINavigationController {
    public func pushViewControllerAddingNavigationButtons(_ viewController: UIViewController, animated: Bool = true) {
        // Do not add a Back button if this will be the top view controller on the stack, with
        // nothing to go back to.
        if !viewControllers.isEmpty {
            viewController.navigationItem.hidesBackButton = true
            viewController.navigationItem.leftBarButtonItem = UIBarButtonItem.mullvadBackButton(
                navigationController: self)
        }
        self.pushViewController(viewController, animated: animated)
    }
}
