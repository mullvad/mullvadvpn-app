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

public enum AccessibilityIdentifier: Equatable {
    // Buttons
    case addAccessMethodButton
    case accessMethodAddButton
    case accessMethodTestButton
    case accessMethodConfirmDeleteButton
    case accountButton
    case accessMethodUnreachableCancelButton
    case accessMethodUnreachableSaveButton
    case agreeButton
    case alertOkButton
    case appLogsDoneButton
    case appLogsShareButton
    case applyFilterButton
    case cancelButton
    case continueWithLoginButton
    case collapseButton
    case expandButton
    case loginButton
    case createAccountButton
    case createAccountConfirmationButton
    case createAccountCancelButton
    case removeLastUsedAccountButton
    case cancelRemoveLastUsedAccountButton
    case deleteButton
    case deviceCellRemoveButton
    case disconnectButton
    case reconnectButton
    case revokedDeviceLoginButton
    case dnsSettingsEditButton
    case infoButton
    case deviceManagementButton
    case copyButton
    case learnAboutPrivacyButton
    case logOutDeviceConfirmButton
    case logOutDeviceCancelButton
    case loginBarButton
    case loginTextFieldButton
    case logoutButton
    case purchaseButton
    case debugOptionsButton
    case restorePurchasesButton
    case connectButton
    case selectLocationButton
    case closeSearchButton
    case closeSelectLocationButton
    case settingsButton
    case startUsingTheAppButton
    case problemReportAppLogsButton
    case problemReportSendButton
    case problemReportFailureEditMessageButton
    case problemReportFailureViewLogsButton
    case problemReportFailureRetryButton
    case relayStatusCollapseButton
    case settingsDoneButton
    case addNewCustomListButton
    case editCustomListButton
    case saveCreateCustomListButton
    case confirmDeleteCustomListButton
    case cancelDeleteCustomListButton
    case customListLocationCheckmarkButton(String)
    case listCustomListDoneButton
    case selectLocationFilterPill
    case selectLocationEntryFilterButton
    case selectLocationExitFilterButton
    case relayFilterChipCloseButton
    case openPortSelectorMenuButton
    case cancelPurchaseListButton
    case selectLocationToolbarMenu
    case locationListItem(String)
    case entryLocationButton
    case exitLocationButton
    case recentConnectionsToggleButton
    case disableRecentConnectionsButton
    case recentListItem(String)
    case accountToolbarMenuButton
    case editCustomListListItem(String)

    // Cells
    case deviceCell
    case accessMethodDirectCell
    case accessMethodBridgesCell
    case accessMethodEncryptedDNSCell
    case accessMethodDomainFrontingCell
    case accessMethodProtocolSelectionCell
    case accessMethodType(String)
    case cipherMethodType(String)
    case vpnSettingsCell
    case dnsSettingsAddServerCell
    case dnsSettingsUseCustomDNSCell
    case preferencesCell
    case versionCell
    case problemReportCell
    case faqCell
    case apiAccessCell
    case relayFilterProviderCell
    case wireGuardPorts
    case wireGuardObfuscationCell
    case antiCensorship
    case udpOverTCPPortCell
    case quantumResistantTunnelCell
    case customListEditNameFieldCell
    case customListEditAddOrEditLocationCell
    case customListEditDeleteListCell
    case locationFilterOwnershipHeaderCell
    case locationFilterProvidersHeaderCell
    case ownershipMullvadOwnedCell
    case ownershipRentedCell
    case ownershipAnyCell
    case countryLocationCell
    case cityLocationCell
    case relayLocationCell
    case customListLocationCell
    case daitaConfirmAlertBackButton
    case daitaConfirmAlertEnableButton
    case obfuscationConfirmAlertEnableButton
    case multihopConfirmAlertEnableButton
    case includeAllNetworksNotificationsAlertEnableButton
    case includeAllNetworksNotificationsAlertDismissButton
    case includeAllNetworksNotificationsAlertSystemSettingsButton
    case includeAllNetworksFeatureAlertEnableButton
    case includeAllNetworksCell
    case migratedSettingsCell
    case navigationBackButton
    case multihopCell
    case daitaCell
    case daitaFilterPill
    case obfuscationFilterPill
    case ipv6FilterPill
    case languageCell
    case notificationSettingsCell
    case selectedSingleOption

    // Labels
    case accountPageDeviceNameLabel
    case addAccessMethodServerCell
    case addAccessMethodPortCell
    case addAccessMethodUsernameCell
    case addAccessMethodPasswordCell
    case addAccessMethodCipherCell
    case accountPagePaidUntilLabel
    case addAccessMethodTestStatusReachableLabel
    case addAccessMethodTestStatusTestingLabel
    case addAccessMethodTestStatusUnreachableLabel
    case headerDeviceNameLabel
    case connectionStatusConnectedLabel
    case connectionStatusConnectingLabel
    case connectionStatusNotConnectedLabel
    case welcomeAccountNumberLabel
    case connectionPanelDetailLabel
    case relayFilterChipLabel

    // Views
    case accessMethodProtocolPickerView
    case accessMethodProtocolCipherPickerView
    case accessMethodUnreachableAlert
    case accountView
    case addLocationsView
    case addAccessMethodScrollView
    case apiAccessView
    case apiAccessListView
    case alertContainerView
    case alertTitle
    case appLogsView
    case changeLogAlert
    case deviceManagementView
    case editAccessMethodView
    case headerBarView
    case loginView
    case outOfTimeView
    case termsOfServiceView
    case selectLocationView
    case selectLocationTableView
    case vpnSettingsTableView
    case connectionView
    case problemReportView
    case problemReportLogView
    case problemReportSendingView
    case problemReportSubmittedView
    case problemReportFailureView
    case revokedDeviceView
    case welcomeView
    case setUpAccountCompletedView
    case deleteAccountView
    case settingsContainerView
    case newCustomListView
    case customListEditTableView
    case listCustomListsView
    case listCustomListsTableView
    case editCustomListEditLocationsView
    case editCustomListEditLocationsTableView
    case relayFilterChipView
    case dnsSettingsTableView
    case multihopView
    case daitaView
    case notificationSettingsView
    case notificationPromptView
    case notificationPromptSkipButton
    case notificationPromptEnableButton
    case includeAllNetworksView
    case settingsMigrationCompleteView

    // Other UI elements
    case accessMethodEnableSwitch
    case accessMethodNameTextField
    case logOutSpinnerAlertView
    case connectionPanelInAddressRow
    case connectionPanelOutAddressRow
    case connectionPanelOutIpv6AddressRow
    case connectionPanelServerLabel
    case customSwitch
    case checkbox
    case customWireGuardPortTextField
    case dnsContentBlockersHeaderView
    case dnsSettingsEnterIPAddressTextField
    case loginStatusIconAuthenticating
    case loginStatusIconFailure
    case loginStatusIconSuccess
    case loginTextField
    case selectLocationSearchTextField
    case problemReportAppLogsTextView
    case problemReportEmailTextField
    case problemReportMessageTextView
    case deleteAccountTextField
    case socks5AuthenticationSwitch
    case statusImageView
    case deviceRemovalProgressView
    case settingsInfoView
    case actionBox

    // VPN settings
    case includeAllNetworks
    case localNetworkSharing
    case dnsSettings
    case ipOverrides
    case wireGuardCustomPort
    case wireGuardObfuscationAutomatic
    case wireGuardObfuscationPort
    case wireGuardObfuscationOff
    case wireGuardObfuscationUdpOverTcp
    case wireGuardObfuscationShadowsocks
    case wireGuardObfuscationQuic
    case wireGuardObfuscationLwo
    case wireGuardObfuscationUdpOverTcpPort
    case wireGuardObfuscationShadowsocksPort
    case wireGuardObfuscationLwoPort
    case wireGuardPort(UInt16?)
    case udpOverTcpObfuscationSettings

    // Custom DNS
    case blockAll
    case blockAdvertising
    case blockTracking
    case blockMalware
    case blockGambling
    case blockAdultContent
    case blockSocialMedia
    case useCustomDNS
    case addDNSServer
    case dnsServer
    case dnsServerInfo

    // DAITA
    case daitaSwitch
    case daitaPromptAlert

    // IAN
    case includeAllNetworksSwitch
    case includeAllNetworksPromptAlert
    case localNetworkSharingSwitch

    // Quantum resistance
    case quantumResistanceOff
    case quantumResistanceOn

    // IP version
    case ipVersionCell
    case ipVersionAutomatic
    case ipVersionIPv4
    case ipVersionIPv6

    // Multihop
    case multihopState(String)
    case multihopMenuPicker
    case multihopPromptAlert

    // WireGuard obfuscation settings
    case wireGuardObfuscationPortTable
    case wireGuardObfuscationUdpOverTcpTable
    case wireGuardObfuscationShadowsocksTable
    case wireGuardObfuscationLwoTable
    case wireGuardObfuscationIncompatibilityAlert

    // Feature indicators
    case obfuscationFeatureIndicator

    // Error
    case unknown

    // Notification settings
    case allNotificationSwitch
    case accountNotificationSwitch
    case connectionStatusNotificationSwitch
}

extension AccessibilityIdentifier {
    public var asString: String {
        "\(self)"
    }
}

extension UIAccessibilityIdentification {
    @MainActor
    public func setAccessibilityIdentifier(_ value: AccessibilityIdentifier?) {
        accessibilityIdentifier = value.map(\.asString)
    }
}
