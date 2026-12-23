// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import MullvadTypes
import SwiftUI
import UIKit

public final class NotificationController: UIViewController {
    public let bannerView: UIView = {
        let bannerView = UIView()
        bannerView.translatesAutoresizingMaskIntoConstraints = false
        bannerView.isAccessibilityElement = true
        bannerView.backgroundColor = nil
        return bannerView
    }()

    private var showBannerConstraint: NSLayoutConstraint?
    private var hideBannerConstraint: NSLayoutConstraint?

    private(set) var showsBanner = false
    private var lastNotification: InAppNotificationDescriptor?

    public override func loadView() {
        view = NotificationContainerView(frame: UIScreen.main.bounds)
        view.clipsToBounds = true
    }

    public override func viewDidLoad() {
        super.viewDidLoad()

        showBannerConstraint = bannerView.topAnchor.constraint(equalTo: view.topAnchor)
        hideBannerConstraint = bannerView.bottomAnchor.constraint(equalTo: view.topAnchor)

        view.addSubview(bannerView)

        let verticalConstraint = showsBanner ? showBannerConstraint : hideBannerConstraint
        NSLayoutConstraint.activate([
            verticalConstraint!,
            bannerView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            bannerView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
        ])
    }

    public override func viewWillLayoutSubviews() {
        if let notification = lastNotification {
            displayNotification(notification)
        }
    }

    public override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        updateAccessibilityFrame()
    }

    private func setBannerVisibility(_ isVisible: Bool, animated: Bool, completion: (() -> Void)? = nil) {
        guard showsBanner != isVisible else {
            completion?()
            return
        }

        showsBanner = isVisible

        if isVisible {
            // Make sure to lay out the banner before animating its appearance to
            // avoid undesired horizontal expansion animation.
            view.layoutIfNeeded()

            hideBannerConstraint?.isActive = false
            showBannerConstraint?.isActive = true
        } else {
            showBannerConstraint?.isActive = false
            hideBannerConstraint?.isActive = true
        }

        if animated {
            let timing = UISpringTimingParameters(
                dampingRatio: 0.7,
                initialVelocity: CGVector(dx: 0, dy: 1)
            )
            let animator = UIViewPropertyAnimator(duration: 0.8, timingParameters: timing)
            animator.isInterruptible = false
            animator.addAnimations {
                self.view.layoutIfNeeded()
            }
            animator.addCompletion { _ in
                completion?()
            }
            animator.startAnimation()
        } else {
            view.layoutIfNeeded()
            completion?()
        }
    }

    //MARK: management of hosted SwiftUI views/controllers

    private var notificationHostingController: UIViewController?

    private func addHostedNotificationView(_ view: InAppBannerView) {
        let hc = UIHostingController(rootView: view)
        hc.view.translatesAutoresizingMaskIntoConstraints = false
        addChild(hc)
        bannerView.addConstrainedSubviews([hc.view]) {
            hc.view.pinEdgesToSuperview()
        }
        hc.view.backgroundColor = nil
        hc.didMove(toParent: self)
        self.notificationHostingController = hc
    }

    private func removeHostedNotificationView() {
        if let lastNotificationHostingController = self.notificationHostingController {
            lastNotificationHostingController.willMove(toParent: nil)
            lastNotificationHostingController.view.removeFromSuperview()
            lastNotificationHostingController.removeFromParent()
        }
    }

    //MARK: ---

    private func displayNotification(_ notification: InAppNotificationDescriptor) {
        removeHostedNotificationView()
        addHostedNotificationView(InAppBannerView.fromNotification(notification))
    }

    public func setNotification(_ notification: InAppNotificationDescriptor, animated: Bool) {
        guard lastNotification != notification else { return }
        lastNotification = notification
        displayNotification(notification)

        // Do not emit the .layoutChanged unless the banner is focused to avoid capturing
        // the voice over focus.
        if bannerView.accessibilityElementIsFocused() {
            UIAccessibility.post(notification: .layoutChanged, argument: bannerView)
        }
    }

    public func setNotifications(_ notifications: [InAppNotificationDescriptor], animated: Bool) {
        let nextNotification = notifications.first

        if let notification = nextNotification {
            setNotification(notification, animated: showsBanner)
            setBannerVisibility(true, animated: true)
        } else {
            lastNotification = nil
            setBannerVisibility(false, animated: animated)
        }
    }

    private func updateAccessibilityFrame() {
        let layoutFrame = bannerView.layoutMarginsGuide.layoutFrame
        bannerView.accessibilityFrame = UIAccessibility.convertToScreenCoordinates(
            layoutFrame,
            in: view
        )
    }
}
