// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

public protocol TextFormatting {
    func format(_ text: String) -> String
}

extension GroupedTextFormatter {
    public struct FormatterConfiguration: Sendable {
        var allowedInput: AllowedInput
        var groupSeparator: Character
        var groupSize: UInt8
        var maxGroups: UInt8

        public init(
            allowedInput: AllowedInput,
            groupSeparator: Character,
            groupSize: UInt8,
            maxGroups: UInt8
        ) {
            self.allowedInput = allowedInput
            self.groupSeparator = groupSeparator
            self.groupSize = groupSize
            self.maxGroups = maxGroups
        }
    }

    public enum AllowedInput: Sendable {
        case numeric
        case alphanumeric(isUpperCase: Bool)
    }
}

public struct GroupedTextFormatter: Sendable, TextFormatting {
    let configuration: FormatterConfiguration

    public init(configuration: FormatterConfiguration) {
        self.configuration = configuration
    }

    private var maximumCharacters: Int {
        Int(configuration.groupSize * configuration.maxGroups)
    }

    public func format(_ text: String) -> String {
        let filteredText = filterAllowedCharacters(text)
        let normalizedText = normalize(filteredText)
        return splitIntoGroups(normalizedText)
    }

    private func filterAllowedCharacters(_ input: String) -> String {
        return switch configuration.allowedInput {
        case .numeric:
            input.filter { character in
                character.isNumber
            }
        case .alphanumeric:
            input.filter { character in
                character.isLetter || character.isNumber
            }
        }
    }

    func normalize(_ input: String) -> String {
        switch configuration.allowedInput {
        case .numeric:
            input
        case .alphanumeric(let isUpperCase):
            isUpperCase ? input.uppercased() : input.lowercased()
        }
    }

    private func splitIntoGroups(_ input: String) -> String {
        guard !input.isEmpty else { return "" }
        let size = Int(configuration.groupSize)
        let maximumCharacters = Int(configuration.groupSize * configuration.maxGroups)
        let text = String(input.prefix(maximumCharacters))

        return stride(from: 0, to: text.count, by: size)
            .map { start in
                let from = text.index(text.startIndex, offsetBy: start)
                let to =
                    text.index(from, offsetBy: Swift.min(size, text.count - start), limitedBy: text.endIndex)
                    ?? text.endIndex
                return String(text[from..<to])

            }
            .joined(separator: "\(configuration.groupSeparator)")
    }
}

extension GroupedTextFormatter {
    public static let accountNumber = GroupedTextFormatter(
        configuration: .init(
            allowedInput: .numeric,
            groupSeparator: " ",
            groupSize: 4,
            maxGroups: 4
        )
    )
}
