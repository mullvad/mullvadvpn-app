//
//  AlertPresenter+Router.swift
//  MullvadVPN
//
//  Copyright © 2026 Mullvad VPN AB. All rights reserved.
//

import Routing
import iOSViews

struct AlertMetadata {
    let presentation: AlertPresentation
    let context: Presenting
}

extension AlertPresenter {
    /// Creates a presenter that routes alerts through the application router of the given context.
    init(context: any Presenting) {
        self.init(
            present: { [weak context] presentation, animated in
                guard let context else { return }

                context.applicationRouter?.presentAlert(
                    route: .alert(presentation.id),
                    animated: animated,
                    metadata: AlertMetadata(presentation: presentation, context: context)
                )
            },
            dismiss: { [weak context] presentation, animated in
                context?.applicationRouter?.dismiss(.alert(presentation.id), animated: animated)
            }
        )
    }
}

extension ApplicationRouter {
    func presentAlert(route: RouteType, animated: Bool, metadata: AlertMetadata) {
        present(route, animated: animated, metadata: metadata)
    }
}
