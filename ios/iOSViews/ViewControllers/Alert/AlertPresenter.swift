// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import Foundation

/// Presents and dismisses alerts on behalf of views.
///
/// The view layer only knows how to describe an alert. How it ends up on screen (e.g. through the
/// application router) is injected by whoever creates the presenter.
@MainActor
public struct AlertPresenter {
    private let present: @MainActor (AlertPresentation, Bool) -> Void
    private let dismiss: @MainActor (AlertPresentation, Bool) -> Void

    public init(
        present: @escaping @MainActor (AlertPresentation, Bool) -> Void,
        dismiss: @escaping @MainActor (AlertPresentation, Bool) -> Void
    ) {
        self.present = present
        self.dismiss = dismiss
    }

    public func showAlert(presentation: AlertPresentation, animated: Bool) {
        present(presentation, animated)
    }

    public func dismissAlert(presentation: AlertPresentation, animated: Bool) {
        dismiss(presentation, animated)
    }
}
