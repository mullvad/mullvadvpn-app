// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import Routing
import SwiftUI
import UIKit
import ViewModels

/// A protocol that defines the relationship between the root container and its child controllers
@MainActor
protocol RootContainment {
    /// Return the preferred header bar style
    var preferredHeaderBarPresentation: HeaderBarPresentation { get }

    /// Return true if the view controller prefers header bar hidden
    var prefersHeaderBarHidden: Bool { get }

    /// Return true if the view controller prefers notification bar hidden
    var prefersNotificationBarHidden: Bool { get }

    /// Return true if the view controller prefers device info bar hidden
    var prefersDeviceInfoBarHidden: Bool { get }
}

extension RootContainment {
    var prefersNotificationBarHidden: Bool {
        true
    }

    var prefersDeviceInfoBarHidden: Bool {
        false
    }
}

public protocol RootContainerViewControllerDelegate: AnyObject, Sendable {
    func rootContainerViewControllerShouldShowAccount(
        _ controller: RootContainerViewController,
        animated: Bool
    )

    func rootContainerViewControllerShouldShowSettings(
        _ controller: RootContainerViewController,
        navigateTo route: SettingsNavigationRoute?,
        animated: Bool
    )

    func rootContainerViewSupportedInterfaceOrientations(_ controller: RootContainerViewController)
        -> UIInterfaceOrientationMask

    func rootContainerViewAccessibilityPerformMagicTap(_ controller: RootContainerViewController)
        -> Bool
}

/// A root container view controller
public class RootContainerViewController: UIViewController {
    public typealias CompletionHandler = () -> Void

    private var headerBarViewModel: HeaderBarViewModel?
    private var headerBarView: UIView?
    private var headerBarHeightConstraint: NSLayoutConstraint?
    private let transitionContainer = UIView(frame: UIScreen.main.bounds)
    private var presentationContainerAccountButton: UIButton?
    private var presentationContainerSettingsButton: UIButton?
    private var configuration = RootConfiguration(showsAccountButton: false)

    private(set) var headerBarHidden = false
    private(set) var overrideHeaderBarHidden: Bool?

    public private(set) var viewControllers = [UIViewController]()

    private var appearingController: UIViewController?
    private var disappearingController: UIViewController?
    private var interfaceOrientationMask: UIInterfaceOrientationMask?
    private var isNavigationBarHidden = false {
        didSet {
            guard let notificationController else {
                return
            }
            if isNavigationBarHidden {
                removeNotificationController(notificationController)
            } else {
                addNotificationController(notificationController)
            }
        }
    }

    var topViewController: UIViewController? {
        viewControllers.last
    }

    public var breadcrumbs: Set<Breadcrumb> = [] {
        didSet {
            headerBarViewModel?.breadcrumb = breadcrumbs.mostSevere
        }
    }

    public weak var delegate: RootContainerViewControllerDelegate?

    public override var childForStatusBarStyle: UIViewController? {
        topViewController
    }

    public override var childForStatusBarHidden: UIViewController? {
        topViewController
    }

    public override var shouldAutomaticallyForwardAppearanceMethods: Bool {
        false
    }

    public override var disablesAutomaticKeyboardDismissal: Bool {
        topViewController?.disablesAutomaticKeyboardDismissal
            ?? super
            .disablesAutomaticKeyboardDismissal
    }

    // MARK: - View lifecycle

    public override func viewDidLoad() {
        super.viewDidLoad()
        var margins = view.directionalLayoutMargins
        margins.leading = UIMetrics.contentLayoutMargins.leading
        margins.trailing = UIMetrics.contentLayoutMargins.trailing
        view.directionalLayoutMargins = margins

        definesPresentationContext = true

        addHeaderBarView()
        addTransitionView()
    }

    public override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()

        updateHeaderBarSafeAreaTopIfNeeded()
    }

    public override func viewSafeAreaInsetsDidChange() {
        super.viewSafeAreaInsetsDidChange()

        updateHeaderBarSafeAreaTopIfNeeded()
    }

    public override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)

        if let childController = topViewController {
            beginChildControllerTransition(childController, isAppearing: true, animated: animated)
        }
    }

    public override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)

        if let childController = topViewController {
            endChildControllerTransition(childController)
        }
    }

    public override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)

        if let childController = topViewController {
            beginChildControllerTransition(childController, isAppearing: false, animated: animated)
        }
    }

    public override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)

        if let childController = topViewController {
            endChildControllerTransition(childController)
        }
    }

    // MARK: - Autorotation

    public override var shouldAutorotate: Bool {
        true
    }

    public override var supportedInterfaceOrientations: UIInterfaceOrientationMask {
        interfaceOrientationMask ?? super.supportedInterfaceOrientations
    }

    // MARK: - Public

    public func setViewControllers(
        _ newViewControllers: [UIViewController],
        animated: Bool,
        completion: CompletionHandler? = nil
    ) {
        // Fetch the initial orientation mask
        if interfaceOrientationMask == nil {
            updateInterfaceOrientation(attemptRotateToDeviceOrientation: false)
        }

        setViewControllersInternal(
            newViewControllers,
            isUnwinding: false,
            animated: animated,
            completion: completion
        )
    }

    public func pushViewController(
        _ viewController: UIViewController,
        animated: Bool,
        completion: CompletionHandler? = nil
    ) {
        var newViewControllers = viewControllers.filter { $0 != viewController }
        newViewControllers.append(viewController)

        setViewControllersInternal(
            newViewControllers,
            isUnwinding: false,
            animated: animated,
            completion: completion
        )
    }

    func popToViewController(
        _ controller: UIViewController,
        animated: Bool,
        completion: CompletionHandler? = nil
    ) {
        guard let index = viewControllers.firstIndex(of: controller) else { return }

        let newViewControllers = Array(viewControllers[...index])

        setViewControllersInternal(
            newViewControllers,
            isUnwinding: true,
            animated: animated,
            completion: completion
        )
    }

    func popViewController(animated: Bool, completion: CompletionHandler? = nil) {
        guard viewControllers.count > 1 else { return }

        var newViewControllers = viewControllers
        newViewControllers.removeLast()

        setViewControllersInternal(
            newViewControllers,
            isUnwinding: true,
            animated: animated,
            completion: completion
        )
    }

    func popToRootViewController(animated: Bool, completion: CompletionHandler? = nil) {
        if let rootController = viewControllers.first, viewControllers.count > 1 {
            setViewControllersInternal(
                [rootController],
                isUnwinding: true,
                animated: animated,
                completion: completion
            )
        }
    }

    /// Request the root container to query the top controller for the new header bar style
    public func updateHeaderBarAppearance() {
        updateHeaderBarStyleFromChildPreferences(animated: UIView.areAnimationsEnabled)
    }

    public func updateHeaderDeviceHiddenAppearance() {
        updateDeviceInfoBarHiddenFromChildPreferences()
    }

    func updateHeaderBarHiddenAppearance() {
        updateHeaderBarHiddenFromChildPreferences(animated: UIView.areAnimationsEnabled)
    }

    /// Request to display settings controller
    func showAccount(animated: Bool) {
        delegate?.rootContainerViewControllerShouldShowAccount(
            self,
            animated: animated
        )
    }

    /// Request to display settings controller
    func showSettings(navigateTo route: SettingsNavigationRoute? = nil, animated: Bool) {
        delegate?.rootContainerViewControllerShouldShowSettings(
            self,
            navigateTo: route,
            animated: animated
        )
    }

    func setOverrideHeaderBarHidden(_ isHidden: Bool?, animated: Bool) {
        overrideHeaderBarHidden = isHidden

        if let isHidden {
            setHeaderBarHidden(isHidden, animated: animated)
        } else {
            updateHeaderBarHiddenFromChildPreferences(animated: animated)
        }
    }

    // MARK: - Accessibility

    public override func accessibilityPerformMagicTap() -> Bool {
        delegate?.rootContainerViewAccessibilityPerformMagicTap(self)
            ?? super
            .accessibilityPerformMagicTap()
    }

    // MARK: - Private

    private func addTransitionView() {
        let constraints = [
            transitionContainer.topAnchor.constraint(equalTo: headerBarView!.bottomAnchor),
            transitionContainer.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            transitionContainer.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            transitionContainer.bottomAnchor.constraint(equalTo: view.bottomAnchor),
        ]

        transitionContainer.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(transitionContainer)

        NSLayoutConstraint.activate(constraints)
    }

    private func addHeaderBarView() {
        let headerBarViewModel = HeaderBarViewModel(
            rootConfiguration: configuration,
            headerBarPresentation: .default,
            breadcrumb: nil
        )

        let hostingController = UIHostingController(rootView: HeaderBarView(viewModel: headerBarViewModel))

        let headerBarView = hostingController.view!
        headerBarView.translatesAutoresizingMaskIntoConstraints = false
        headerBarView.insetsLayoutMarginsFromSafeArea = false
        headerBarView.setAccessibilityIdentifier(.headerBarView)

        self.headerBarViewModel = headerBarViewModel
        self.headerBarView = headerBarView
        headerBarHeightConstraint = headerBarView.heightAnchor.constraint(equalToConstant: 0)

        let constraints = [
            headerBarView.topAnchor.constraint(equalTo: view.topAnchor),
            headerBarView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            headerBarView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            headerBarHeightConstraint!,
        ]

        headerBarViewModel.onAccountTap = handleAccountButtonTap
        headerBarViewModel.onSettingsTap = handleSettingsButtonTap

        headerBarViewModel.onHeightChange = { [weak self] height in
            if self?.headerBarHeightConstraint?.constant != height {
                self?.headerBarHeightConstraint?.constant = height
            }
        }

        view.addSubview(headerBarView)
        NSLayoutConstraint.activate(constraints)
    }

    @objc private func handleAccountButtonTap() {
        showAccount(animated: true)
    }

    @objc private func handleSettingsButtonTap() {
        showSettings(animated: true)
    }

    private func setViewControllersInternal(
        _ newViewControllers: [UIViewController],
        isUnwinding: Bool,
        animated: Bool,
        completion: CompletionHandler? = nil
    ) {
        assert(
            Set(newViewControllers).count == newViewControllers.count,
            "All view controllers in root container controller must be distinct"
        )

        guard viewControllers != newViewControllers else {
            completion?()
            return
        }

        // Dot not handle appearance events when the container itself is not visible
        let shouldHandleAppearanceEvents = view.window != nil

        // Animations won't run when the container is not visible, so prevent them
        let shouldAnimate = animated && shouldHandleAppearanceEvents

        let sourceViewController = topViewController
        let targetViewController = newViewControllers.last

        let viewControllersToAdd = newViewControllers.filter { !viewControllers.contains($0) }
        let viewControllersToRemove = viewControllers.filter { !newViewControllers.contains($0) }

        // hide in-App notificationBanner when the container decides to keep it invisible
        isNavigationBarHidden = (targetViewController as? RootContainment)?.prefersNotificationBarHidden ?? false

        configureViewControllers(
            viewControllersToAdd: viewControllersToAdd,
            newViewControllers: newViewControllers,
            targetViewController: targetViewController,
            viewControllersToRemove: viewControllersToRemove
        )

        beginTransition(
            shouldHandleAppearanceEvents: shouldHandleAppearanceEvents,
            targetViewController: targetViewController,
            shouldAnimate: shouldAnimate,
            sourceViewController: sourceViewController
        )

        let finishTransition = { [weak self] in
            self?.onTransitionEnd(
                shouldHandleAppearanceEvents: shouldHandleAppearanceEvents,
                sourceViewController: sourceViewController,
                targetViewController: targetViewController,
                viewControllersToAdd: viewControllersToAdd,
                viewControllersToRemove: viewControllersToRemove
            )

            completion?()
        }

        let alongSideAnimations = { [weak self] in
            guard let self else { return }

            updateHeaderBarStyleFromChildPreferences(animated: shouldAnimate)
            updateHeaderBarHiddenFromChildPreferences(animated: shouldAnimate)
            updateNotificationBarHiddenFromChildPreferences()
            updateDeviceInfoBarHiddenFromChildPreferences()
        }

        if shouldAnimate {
            CATransaction.begin()
            CATransaction.setCompletionBlock {
                finishTransition()
            }

            animateTransition(
                sourceViewController: sourceViewController,
                newViewControllers: newViewControllers,
                targetViewController: targetViewController,
                isUnwinding: isUnwinding,
                alongSideAnimations: alongSideAnimations
            )

            CATransaction.commit()
        } else {
            alongSideAnimations()
            finishTransition()
        }
    }

    private func animateTransition(
        sourceViewController: UIViewController?,
        newViewControllers: [UIViewController],
        targetViewController: UIViewController?,
        isUnwinding: Bool,
        alongSideAnimations: () -> Void
    ) {
        let transition = CATransition()
        transition.duration = 0.35
        transition.type = .push

        // Pick the animation movement direction
        let sourceIndex = sourceViewController.flatMap { newViewControllers.firstIndex(of: $0) }
        let targetIndex = targetViewController.flatMap { newViewControllers.firstIndex(of: $0) }

        switch (sourceIndex, targetIndex) {
        case let (.some(lhs), .some(rhs)):
            transition.subtype = lhs > rhs ? .fromLeft : .fromRight
        case (.none, .some):
            transition.subtype = isUnwinding ? .fromLeft : .fromRight
        default:
            transition.subtype = .fromRight
        }

        transitionContainer.layer.add(transition, forKey: "transition")
        alongSideAnimations()
    }

    private func onTransitionEnd(
        shouldHandleAppearanceEvents: Bool,
        sourceViewController: UIViewController?,
        targetViewController: UIViewController?,
        viewControllersToAdd: [UIViewController],
        viewControllersToRemove: [UIViewController]
    ) {
        /*
         Finish transition appearance.
         Note this has to be done before the call to `didMove(to:)` or `removeFromParent()`
         otherwise `endAppearanceTransition()` will fire `didMove(to:)` twice.
         */
        if shouldHandleAppearanceEvents {
            if let targetViewController,
                sourceViewController != targetViewController
            {
                self.endChildControllerTransition(targetViewController)
            }

            if let sourceViewController,
                sourceViewController != targetViewController
            {
                self.endChildControllerTransition(sourceViewController)
            }
        }

        // Notify the added controllers that they finished a transition into the container
        for child in viewControllersToAdd {
            child.didMove(toParent: self)
        }

        // Remove the controllers that transitioned out of the container
        // The call to removeFromParent() automatically calls child.didMove()
        for child in viewControllersToRemove {
            child.view.removeFromSuperview()
            child.removeFromParent()
        }

        // Remove the source controller from view hierarchy
        if sourceViewController != targetViewController {
            sourceViewController?.view.removeFromSuperview()
        }

        self.updateInterfaceOrientation(attemptRotateToDeviceOrientation: true)
        self.updateAccessibilityElementsAndNotifyScreenChange()
    }

    private func configureViewControllers(
        viewControllersToAdd: [UIViewController],
        newViewControllers: [UIViewController],
        targetViewController: UIViewController?,
        viewControllersToRemove: [UIViewController]
    ) {
        // Add new child controllers. The call to addChild() automatically calls child.willMove()
        // Children have to be registered in the container for Storyboard unwind segues to function
        // properly, however the child controller views don't have to be added immediately, and
        // appearance methods have to be handled manually.
        for child in viewControllersToAdd {
            addChild(child)
        }

        // Make sure that all new view controllers have loaded their views
        // This is important because the unwind segue calls the unwind action which may rely on
        // IB outlets to be set at that time.
        for newViewController in newViewControllers {
            newViewController.loadViewIfNeeded()
        }

        // Add the destination view into the view hierarchy
        if let targetView = targetViewController?.view {
            addChildView(targetView)
        }

        // Notify the controllers that they will transition out of the container
        for child in viewControllersToRemove {
            child.willMove(toParent: nil)
        }

        viewControllers = newViewControllers
    }

    private func beginTransition(
        shouldHandleAppearanceEvents: Bool,
        targetViewController: UIViewController?,
        shouldAnimate: Bool,
        sourceViewController: UIViewController?
    ) {
        if shouldHandleAppearanceEvents {
            if let sourceViewController,
                sourceViewController != targetViewController
            {
                beginChildControllerTransition(
                    sourceViewController,
                    isAppearing: false,
                    animated: shouldAnimate
                )
            }
            if let targetViewController,
                sourceViewController != targetViewController
            {
                beginChildControllerTransition(
                    targetViewController,
                    isAppearing: true,
                    animated: shouldAnimate
                )
            }
            setNeedsStatusBarAppearanceUpdate()
        }
    }

    /// Keeps the header bar's top inset in sync with the view's safe area. The header bar is a
    /// SwiftUI view hosted edge-to-edge (it ignores the safe area itself so its background can
    /// extend behind the status bar), so it needs this value pushed in explicitly rather than
    /// relying on SwiftUI's own safe-area-avoidance.
    private func updateHeaderBarSafeAreaTopIfNeeded() {
        let safeAreaTop = view.safeAreaInsets.top

        if headerBarViewModel?.safeAreaTop != safeAreaTop {
            headerBarViewModel?.safeAreaTop = safeAreaTop
        }
    }

    private func addChildView(_ childView: UIView) {
        childView.translatesAutoresizingMaskIntoConstraints = true
        childView.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        childView.frame = transitionContainer.bounds

        transitionContainer.addSubview(childView)
    }

    private func setHeaderBarPresentation(_ presentation: HeaderBarPresentation, animated: Bool) {
        let action = {
            self.headerBarViewModel?.headerBarPresentation = presentation
        }

        if animated {
            withAnimation(.linear(duration: 0.25)) {
                action()
            }
        } else {
            action()
        }
    }

    private func setHeaderBarHidden(_ hidden: Bool, animated: Bool) {
        headerBarHidden = hidden

        let action = {
            self.headerBarView?.alpha = hidden ? 0 : 1
        }

        if animated {
            withAnimation(.linear(duration: 0.25)) {
                action()
            }
        } else {
            action()
        }
    }

    private func updateHeaderBarStyleFromChildPreferences(animated: Bool) {
        if let conforming = topViewController as? RootContainment {
            setHeaderBarPresentation(conforming.preferredHeaderBarPresentation, animated: animated)
        }
    }

    private func updateDeviceInfoBarHiddenFromChildPreferences() {
        if let conforming = topViewController as? RootContainment {
            headerBarViewModel?.showDeviceInfo = !conforming.prefersDeviceInfoBarHidden
        }
    }

    private func updateNotificationBarHiddenFromChildPreferences() {
        if let notificationController,
            let conforming = topViewController as? RootContainment
        {
            if conforming.prefersNotificationBarHidden {
                removeNotificationController(notificationController)
            } else {
                addNotificationController(notificationController)
            }
        }
    }

    private func updateHeaderBarHiddenFromChildPreferences(animated: Bool) {
        guard overrideHeaderBarHidden == nil else { return }

        if let conforming = topViewController as? RootContainment {
            setHeaderBarHidden(conforming.prefersHeaderBarHidden, animated: animated)
        }
    }

    private func updateInterfaceOrientation(attemptRotateToDeviceOrientation: Bool) {
        let newSupportedOrientations = delegate?
            .rootContainerViewSupportedInterfaceOrientations(self)

        if interfaceOrientationMask != newSupportedOrientations {
            interfaceOrientationMask = newSupportedOrientations

            // Tell UIKit to update the interface orientation
            if attemptRotateToDeviceOrientation {
                setNeedsUpdateOfSupportedInterfaceOrientations()
            }
        }
    }

    private func beginChildControllerTransition(
        _ controller: UIViewController,
        isAppearing: Bool,
        animated: Bool
    ) {
        if appearingController != controller, isAppearing {
            appearingController = controller
            controller.beginAppearanceTransition(isAppearing, animated: animated)
        }

        if disappearingController != controller, !isAppearing {
            disappearingController = controller
            controller.beginAppearanceTransition(isAppearing, animated: animated)
        }
    }

    private func endChildControllerTransition(_ controller: UIViewController) {
        if controller == appearingController {
            appearingController = nil
            controller.endAppearanceTransition()
        }

        if controller == disappearingController {
            disappearingController = nil
            controller.endAppearanceTransition()
        }
    }

    private func updateAccessibilityElementsAndNotifyScreenChange() {
        // Update accessibility elements to define the correct navigation order: header bar, content
        // view.
        view.accessibilityElements = [headerBarView, topViewController?.view].compactMap { $0 }

        // Tell accessibility that the significant part of screen was changed.
        UIAccessibility.post(notification: .screenChanged, argument: nil)
    }

    // MARK: - Notification controller support

    /**
     An instance of notification controller presented within container.
     */
    public var notificationController: NotificationController? {
        didSet {
            guard oldValue != notificationController else { return }

            oldValue.flatMap { removeNotificationController($0) }
            notificationController.flatMap { addNotificationController($0) }
        }
    }

    private func addNotificationController(_ notificationController: NotificationController) {
        guard let notificationView = notificationController.view else { return }

        addChild(notificationController)
        view.addSubview(notificationView)
        notificationController.didMove(toParent: self)

        view.addConstrainedSubviews([notificationView]) {
            notificationView.pinEdgesTo(transitionContainer.safeAreaLayoutGuide)
        }
    }

    private func removeNotificationController(_ notificationController: NotificationController) {
        notificationController.willMove(toParent: nil)
        notificationController.view.removeFromSuperview()
        notificationController.removeFromParent()
    }
}

/// A UIViewController extension that gives view controllers an access to root container
extension UIViewController {
    var rootContainerController: RootContainerViewController? {
        var current: UIViewController? = self
        let iterator = AnyIterator { () -> UIViewController? in
            current = current?.parent
            return current
        }

        return iterator.first { $0 is RootContainerViewController } as? RootContainerViewController
    }

    func setNeedsHeaderBarStyleAppearanceUpdate() {
        rootContainerController?.updateHeaderBarAppearance()
    }

    func setNeedsHeaderBarHiddenAppearanceUpdate() {
        rootContainerController?.updateHeaderBarHiddenAppearance()
    }
}

extension RootContainerViewController {
    public func update(configuration: RootConfiguration) {
        self.configuration = configuration
        presentationContainerAccountButton?.isHidden = !configuration.showsAccountButton
        headerBarViewModel?.rootConfiguration = configuration
    }
}
