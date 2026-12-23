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
import UIKit
import ViewModels

class SettingsDNSTextCell: SettingsCell, UITextFieldDelegate {
    var isValidInput = true {
        didSet {
            updateCellAppearance(animated: false)
        }
    }

    let textField = CustomTextField()

    var onTextChange: ((SettingsDNSTextCell) -> Void)?
    var onReturnKey: ((SettingsDNSTextCell) -> Void)?

    override init(style: UITableViewCell.CellStyle, reuseIdentifier: String?) {
        super.init(style: style, reuseIdentifier: reuseIdentifier)

        textField.font = .mullvadSmall
        textField.adjustsFontForContentSizeCategory = true
        textField.backgroundColor = .clear
        textField.textColor = UIColor.TextField.textColor
        textField.textMargins = UIMetrics.SettingsCell.textFieldContentInsets
        textField.placeholder = NSLocalizedString("Enter IP", comment: "")
        textField.setAccessibilityIdentifier(.dnsSettingsEnterIPAddressTextField)
        textField.cornerRadius = 0
        textField.keyboardType = .numbersAndPunctuation
        textField.returnKeyType = .done
        textField.autocorrectionType = .no
        textField.smartInsertDeleteType = .no
        textField.smartDashesType = .no
        textField.smartQuotesType = .no
        textField.spellCheckingType = .no
        textField.autocapitalizationType = .none
        textField.delegate = self

        NotificationCenter.default.addObserver(
            self,
            selector: #selector(textDidChange),
            name: UITextField.textDidChangeNotification,
            object: textField
        )

        backgroundView?.backgroundColor = UIColor.TextField.backgroundColor
        contentView.addSubview(textField)

        contentView.addConstrainedSubviews([textField]) {
            textField.pinEdgesToSuperview()
        }

        updateCellAppearance(animated: false)
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override func prepareForReuse() {
        super.prepareForReuse()

        onTextChange = nil
        onReturnKey = nil

        textField.text = ""
        isValidInput = true
    }

    override func setEditing(_ editing: Bool, animated: Bool) {
        super.setEditing(editing, animated: animated)

        updateCellAppearance(animated: animated)
    }

    @objc func textDidChange() {
        onTextChange?(self)
    }

    private func updateCellAppearance(animated: Bool) {
        if animated {
            UIView.animate(withDuration: 0.25) {
                self.updateCellAppearance()
            }
        } else {
            updateCellAppearance()
        }
    }

    private func updateCellAppearance() {
        textField.isEnabled = isEditing

        if isEditing {
            textField.textMargins.left = UIMetrics.SettingsCell.textFieldContentInsets.left

            if isValidInput {
                textField.textColor = UIColor.TextField.textColor
            } else {
                textField.textColor = UIColor.TextField.invalidInputTextColor
            }

            backgroundView?.backgroundColor = UIColor.TextField.backgroundColor
        } else {
            textField.textMargins.left = UIMetrics.SettingsCell.textFieldNonEditingContentInsetLeft

            textField.textColor = .white
            backgroundView?.backgroundColor = UIColor.Cell.Background.indentationLevelZero
        }
    }

    // MARK: - UITextFieldDelegate

    func textFieldShouldReturn(_ textField: UITextField) -> Bool {
        onReturnKey?(self)
        return true
    }

    func textField(
        _ textField: UITextField,
        shouldChangeCharactersIn range: NSRange,
        replacementString string: String
    ) -> Bool {
        let ipv4AddressCharset = CharacterSet.ipv4AddressCharset
        let ipv6AddressCharset = CharacterSet.ipv6AddressCharset

        return [ipv4AddressCharset, ipv6AddressCharset].contains { charset in
            string.unicodeScalars.allSatisfy { scalar in
                charset.contains(scalar)
            }
        }
    }
}
