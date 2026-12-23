//
//  SettingsFieldValidationError.swift
//  ViewModels
//
//  Copyright © 2026 Mullvad VPN AB. All rights reserved.
//

import Foundation

public struct SettingsFieldValidationError: Error, Equatable {
    public var errorDescription: String?

    public init(errorDescription: String? = nil) {
        self.errorDescription = errorDescription
    }
}
