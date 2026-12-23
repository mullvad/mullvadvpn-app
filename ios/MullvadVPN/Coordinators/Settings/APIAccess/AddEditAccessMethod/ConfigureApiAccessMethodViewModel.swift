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
import MullvadSettings
import MullvadTypes
import Services
import SwiftUI
import ViewModels
import iOSViews

@MainActor
protocol ConfigureApiAccessMethodViewModelProtocol: AnyObject, Observable {

    // MARK: - Data

    var originalAccessMethodViewModel: AccessMethodViewModel { get }
    var accessMethodViewModel: AccessMethodViewModel { get set }
    var hasChanges: Bool { get }
    var ciphers: [String] { get }
    var hasInvalidCipher: Bool { get }
    var canSubmit: Bool { get }
    var isTesting: Bool { get }

    // MARK: - State

    var testState: ApiAccessMethodTestState { get }
    var validationState: AccessMethodValidationState { get }

    // MARK: - Validation

    func hasError(for field: AccessMethodFieldValidationError.Field) -> AccessMethodFieldValidationError?
    func clearErrors(for fields: Set<AccessMethodFieldValidationError.Field>)

    // MARK: - Actions

    func save()
    func discard()
    func startTesting() async
    func cancelTesting() async
}

enum AccessMethodValidationState: Equatable {
    case valid
    case invalid(AccessMethodValidationError)
}

@Observable
@MainActor
final class ConfigureApiAccessMethodViewModel: ConfigureApiAccessMethodViewModelProtocol {

    // MARK: - State

    private(set) var testState: ApiAccessMethodTestState = .idle
    private(set) var validationState: AccessMethodValidationState = .valid

    // MARK: - Dependencies

    let interactor: EditAccessMethodInteractorProtocol
    let logger = Logger(label: "ConfigureApiAccessMethodViewModel")

    // MARK: - Data
    private(set) var originalAccessMethodViewModel: AccessMethodViewModel
    var accessMethodViewModel: AccessMethodViewModel

    var hasChanges: Bool {
        accessMethodViewModel != originalAccessMethodViewModel
    }

    var isTesting: Bool {
        testState == .testing
    }

    init(
        accessMethodViewModel: AccessMethodViewModel,
        interactor: EditAccessMethodInteractorProtocol
    ) {
        self.originalAccessMethodViewModel = accessMethodViewModel
        self.accessMethodViewModel = accessMethodViewModel
        self.interactor = interactor
    }

    var ciphers: [String] {
        interactor.shadowsocksCiphers
    }

    var hasInvalidCipher: Bool {
        interactor.hasMethodsWithInvalidCiphers
    }

    var canSubmit: Bool {
        do {
            _ = try accessMethodViewModel.intoPersistentAccessMethod(shadowsocksCiphers: ciphers)
            return true
        } catch let error as AccessMethodValidationError {
            return !error.fieldErrors.contains(where: { $0.kind == .emptyValue })
        } catch {
            return false
        }
    }

    // MARK: - Validation

    func hasError(
        for field: AccessMethodFieldValidationError.Field
    ) -> AccessMethodFieldValidationError? {
        guard case .invalid(let validationError) = validationState else {
            return nil
        }

        return validationError.fieldErrors.first { $0.field == field }
    }

    func clearErrors(
        for fields: Set<AccessMethodFieldValidationError.Field>
    ) {
        guard case .invalid(let validationError) = validationState else {
            return
        }

        let remainingErrors = validationError.fieldErrors.filter {
            !fields.contains($0.field)
        }

        validationState =
            remainingErrors.isEmpty
            ? .valid
            : .invalid(
                AccessMethodValidationError(fieldErrors: remainingErrors)
            )
    }

    // MARK: - Actions

    func save() {
        guard let method = validatedAccessMethod() else {
            return
        }

        interactor.save(method)
        originalAccessMethodViewModel = accessMethodViewModel
    }

    func discard() {
        accessMethodViewModel = originalAccessMethodViewModel
    }

    func startTesting() async {
        guard let method = validatedAccessMethod() else {
            return
        }
        testState = .testing
        do {
            try await interactor.test(method)
            testState = .reachable
        } catch {
            if !(error is CancellationError) {
                testState = .unreachable
            }
        }
    }

    func cancelTesting() async {
        await interactor.cancelTesting()
        testState = .idle
    }

    // MARK: - Private

    private func validatedAccessMethod() -> PersistentAccessMethod? {
        var fieldErrors: [AccessMethodFieldValidationError] = []

        if let error = validatedAccessMethodName() {
            fieldErrors.append(error)
        }

        var persistentAccessMethod: PersistentAccessMethod? = nil

        do {
            persistentAccessMethod = try intoPersistentAccessMethod()
        } catch let error as AccessMethodValidationError {
            fieldErrors.append(contentsOf: error.fieldErrors)
        } catch {
            logger.error(error: error)
        }

        validationState =
            fieldErrors.isEmpty
            ? .valid
            : .invalid(AccessMethodValidationError(fieldErrors: fieldErrors))

        return fieldErrors.isEmpty ? persistentAccessMethod : nil
    }

    private func intoPersistentAccessMethod() throws -> PersistentAccessMethod {
        return try accessMethodViewModel.intoPersistentAccessMethod(
            shadowsocksCiphers: ciphers
        )
    }

    private func validatedAccessMethodName() -> AccessMethodFieldValidationError? {
        do {
            let existingAccessMethods = try interactor.fetch(accessMethodViewModel.name)

            let isEditingExistingAccessMethod = existingAccessMethods.contains {
                $0.id == accessMethodViewModel.id
            }

            guard !isEditingExistingAccessMethod else {
                return nil
            }

            let context: AccessMethodFieldValidationError.Context =
                accessMethodViewModel.method == .socks5 ? .socks : .shadowsocks

            return AccessMethodFieldValidationError(kind: .invalidName, field: .name, context: context)
        } catch {
            return nil
        }
    }
}
