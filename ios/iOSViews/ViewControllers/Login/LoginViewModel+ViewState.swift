//
//  LoginViewModel+ViewState.swift
//  iOSViews
//
//  Copyright © 2026 Mullvad VPN AB. All rights reserved.
//

import MullvadTypes
import SwiftUI
import ViewModels

extension LoginViewModel {
    var statusActivityState: StatusActivityView.State {
        switch loginState {
        case .failure:
            .failure
        case .success:
            .success
        case .authenticating:
            .activity
        case .default:
            .hidden
        }
    }

    var errorMessage: MessageView.Message? {
        switch loginState {
        case .failure(_, let error):
            .init(
                text: LocalizedStringKey(
                    (error as? DisplayError)?.displayErrorDescription ?? error.localizedDescription
                ),
                appearance: .error
            )
        case .authenticating, .default, .success:
            nil
        }
    }
}
