// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import SwiftUI

// the outer DNSView, which handles modality
struct DNSView: View {

    // the inner View, which presents the content (currently a wrapped CustomDNSViewController)
    struct InnerDNSView: UIViewControllerRepresentable {
        typealias UIViewControllerType = CustomDNSViewController

        @Binding var isModal: Bool
        let settingsInteractor: VPNSettingsInteractor
        let alertPresenter: AlertPresenter

        func makeUIViewController(context: Context) -> CustomDNSViewController {
            CustomDNSViewController(
                interactor: settingsInteractor,
                alertPresenter: alertPresenter,
                setModal: { self.isModal = $0 }
            )
        }

        func updateUIViewController(_ uiViewController: CustomDNSViewController, context: Context) {
            // No-op
        }
    }

    @State var isModal: Bool = false
    let settingsInteractor: VPNSettingsInteractor
    let alertPresenter: AlertPresenter

    var body: some View {
        InnerDNSView(isModal: $isModal, settingsInteractor: settingsInteractor, alertPresenter: alertPresenter)
            .interactiveDismissDisabled(isModal)
    }
}
