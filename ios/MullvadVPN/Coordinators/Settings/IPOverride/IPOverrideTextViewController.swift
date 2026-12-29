// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import UIKit

class IPOverrideTextViewController: UIViewController {
    private let interactor: IPOverrideInteractor
    private var textView = CustomTextView()

    private lazy var importButton: UIBarButtonItem = {
        return UIBarButtonItem(
            title: NSLocalizedString("Import", comment: ""),
            primaryAction: UIAction(handler: { [weak self] _ in
                Task {
                    await self?.interactor.import(text: self?.textView.text ?? "")
                }
                self?.dismiss(animated: true)
            })
        )
    }()

    init(interactor: IPOverrideInteractor) {
        self.interactor = interactor

        super.init(nibName: nil, bundle: nil)
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override func viewDidLoad() {
        super.viewDidLoad()

        view.backgroundColor = .secondaryColor

        navigationItem.title = NSLocalizedString("Import via text", comment: "")

        navigationItem.leftBarButtonItem = UIBarButtonItem.mullvadCancelButton(
            primaryAction: UIAction(handler: { [weak self] _ in
                self?.dismiss(animated: true)
            })
        )

        importButton.isEnabled = !textView.text.isEmpty
        navigationItem.rightBarButtonItem = importButton

        textView.becomeFirstResponder()
        textView.delegate = self
        textView.spellCheckingType = .no
        textView.autocorrectionType = .no
        textView.textColor = UIColor.label
        textView.font = UIFont.monospacedSystemFont(
            ofSize: UIFont.systemFont(ofSize: 14).pointSize,
            weight: .regular
        )

        view.addConstrainedSubviews([textView]) {
            textView.pinEdgesToSuperview(.all().excluding(.top))
            textView.topAnchor.constraint(equalTo: view.layoutMarginsGuide.topAnchor, constant: 0)
        }
    }
}

extension IPOverrideTextViewController: UITextViewDelegate {
    func textViewDidChange(_ textView: UITextView) {
        importButton.isEnabled = !textView.text.isEmpty
        isModalInPresentation = !textView.text.isEmpty
    }
}
