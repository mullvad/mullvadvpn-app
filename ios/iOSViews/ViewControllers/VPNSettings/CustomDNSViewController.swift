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
import MullvadSettings
import SwiftUI
import UIKit
import ViewModels

public class CustomDNSViewController: UITableViewController {
    private let interactor: VPNSettingsInteractor
    private var dataSource: CustomDNSDataSource?
    private let alertPresenter: AlertPresenter
    private let editButton = AppButton(style: .default)

    public override var preferredStatusBarStyle: UIStatusBarStyle {
        .lightContent
    }

    public init(interactor: VPNSettingsInteractor, alertPresenter: AlertPresenter) {
        self.interactor = interactor
        self.alertPresenter = alertPresenter

        super.init(style: .grouped)
    }

    public required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    public override func viewDidLoad() {
        super.viewDidLoad()

        tableView.setAccessibilityIdentifier(.dnsSettingsTableView)
        tableView.backgroundColor = .secondaryColor
        tableView.separatorColor = .secondaryColor
        tableView.rowHeight = UITableView.automaticDimension
        tableView.estimatedRowHeight = 60
        tableView.estimatedSectionHeaderHeight = tableView.estimatedRowHeight

        let editButtonTopMargin: CGFloat = 8
        let editButtonBottomMargin: CGFloat = 24
        let footerView = UIView(
            frame: .init(
                x: 0,
                y: 0,
                width: tableView.frame.width,
                height: UIMetrics.Button.minimumTappableAreaSize.height + editButtonTopMargin + editButtonBottomMargin
            ))
        footerView.addConstrainedSubviews([editButton]) {
            editButton.pinEdgesToSuperview(
                .init([
                    .top(editButtonTopMargin),
                    .leading(UIMetrics.contentInsets.left),
                    .bottom(editButtonBottomMargin),
                    .trailing(UIMetrics.contentInsets.right),
                ]))
        }
        footerView.backgroundColor = .secondaryColor
        tableView.tableFooterView = footerView

        dataSource = CustomDNSDataSource(tableView: tableView)
        dataSource?.delegate = self

        navigationItem.title = NSLocalizedString("DNS settings", comment: "")

        interactor.tunnelSettingsDidChange = { [weak self] newSettings in
            self?.dataSource?.update(from: newSettings)
        }
        dataSource?.update(from: interactor.tunnelSettings)

        tableView.tableHeaderView = UIView(
            frame: CGRect(
                origin: .zero,
                size: CGSize(width: 0, height: UIMetrics.TableView.emptyHeaderHeight)
            ))

        editButton.setAccessibilityIdentifier(.dnsSettingsEditButton)
        editButton.addTarget(self, action: #selector(didPressEditButton), for: .touchUpInside)
        setEditButtonTitle()
    }

    public override func setEditing(_ editing: Bool, animated: Bool) {
        super.setEditing(editing, animated: animated)

        dataSource?.setEditing(editing, animated: animated)

        navigationItem.setHidesBackButton(editing, animated: animated)
        if navigationItem.rightBarButtonItem != editButtonItem {
            navigationItem.rightBarButtonItem?.isHidden = editing
        }

        // Disable swipe to dismiss when editing
        isModalInPresentation = editing
    }

    @objc private func didPressEditButton() {
        setEditing(!isEditing, animated: true)
        setEditButtonTitle()
    }

    private func setEditButtonTitle() {
        if isEditing {
            editButton.setTitle(NSLocalizedString("Done", comment: ""), for: .normal)
        } else {
            editButton.setTitle(NSLocalizedString("Edit", comment: ""), for: .normal)
        }
    }

    private func showInfo(with message: NSAttributedString) {
        let presentation = AlertPresentation(
            id: "vpn-settings-content-blockers-alert",
            icon: .info,
            attributedMessage: message,
            buttons: [
                AlertAction(
                    title: NSLocalizedString("Got it!", comment: ""),
                    style: .default
                )
            ]
        )

        alertPresenter.showAlert(presentation: presentation, animated: true)
    }
}

extension CustomDNSViewController: @preconcurrency DNSSettingsDataSourceDelegate {
    func didChangeViewModel(_ viewModel: VPNSettingsViewModel) {
        interactor.updateSettings([.dnsSettings(viewModel.asDNSSettings())])
    }

    func showInfo(for item: VPNSettingsInfoButtonItem) {
        showInfo(
            with: NSAttributedString(
                markdownString: item.description,
                options: MarkdownStylingOptions(font: .preferredFont(forTextStyle: .body))
            ))
    }
}

struct DNSView: UIViewControllerRepresentable {
    typealias UIViewControllerType = CustomDNSViewController

    let settingsInteractor: VPNSettingsInteractor
    let alertPresenter: AlertPresenter

    func makeUIViewController(context: Context) -> CustomDNSViewController {
        CustomDNSViewController(interactor: settingsInteractor, alertPresenter: alertPresenter)
    }

    func updateUIViewController(_ uiViewController: CustomDNSViewController, context: Context) {
        // No-op
    }
}
