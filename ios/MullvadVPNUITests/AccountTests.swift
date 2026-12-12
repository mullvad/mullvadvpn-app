// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import XCTest

class AccountTests: LoggedOutUITestCase {
    func testCreateAccount() throws {
        LoginPage(app)
            .tapCreateAccountButton()
            .tryConfirmAccountCreation()
            .waitForAccountCreation()

        // Verify welcome page is shown and get account number from it
        let accountNumber = WelcomePage(app).getAccountNumber()

        mullvadAPIWrapper.deleteAccount(accountNumber)
    }

    func testCreateAccountWithLastUsedAccount() throws {
        // Setup
        let temporaryAccountNumber = createTemporaryAccountWithoutTime()

        // Teardown
        addTeardownBlock {
            self.mullvadAPIWrapper.deleteAccount(temporaryAccountNumber)
        }

        login(accountNumber: temporaryAccountNumber)

        OutOfTimePage(app)

        HeaderBar(app)
            .tapAccountButton()

        AccountPage(app)
            .tapLogOutButton()

        LoginPage(app)
            .tapCreateAccountButton()
            .confirmAccountCreation()
            .waitForAccountCreation()

        // Verify welcome page is shown and get account number from it
        let accountNumber = WelcomePage(app).getAccountNumber()

        self.mullvadAPIWrapper.deleteAccount(accountNumber)
    }

    func testDeleteAccount() throws {
        let accountNumber = createTemporaryAccountWithoutTime()
        login(accountNumber: accountNumber)

        OutOfTimePage(app)

        HeaderBar(app)
            .tapAccountButton()

        AccountPage(app)
            .tapToolbarMenuButton()
            .tapDeleteAccountButton()

        AccountDeletionPage(app)
            .tapTextField()
            .enterText(String(accountNumber.suffix(4)))
            .tapDeleteAccountButton()

        // Attempt to login with deleted account and verify that it fails
        LoginPage(app)
            .tapAccountNumberTextField()
            .enterText(accountNumber)
            .tapAccountNumberSubmitButton()
            .verifyFailIconShown()
    }

    func testCanNotRemoveCurrentDevice() throws {
        // Setup
        let temporaryAccountNumber = createTemporaryAccountWithoutTime()

        // Teardown
        addTeardownBlock {
            self.mullvadAPIWrapper.deleteAccount(temporaryAccountNumber)
        }

        login(accountNumber: temporaryAccountNumber)

        OutOfTimePage(app)

        HeaderBar(app)
            .tapAccountButton()

        AccountPage(app)
            .tapDeviceManagementButton()

        DeviceManagementPage(app)
            .verifyCurrentDeviceExists()
            .verifyCurrentDeviceCannotBeRemoved()
    }

    func testRemoveOtherDevice() throws {
        let otherDevicesCount = 2
        // Setup
        let temporaryAccountNumber = createTemporaryAccountWithoutTime()
        mullvadAPIWrapper.addDevices(otherDevicesCount, account: temporaryAccountNumber)

        // Teardown
        addTeardownBlock {
            self.mullvadAPIWrapper.deleteAccount(temporaryAccountNumber)
        }

        login(accountNumber: temporaryAccountNumber)

        OutOfTimePage(app)

        HeaderBar(app)
            .tapAccountButton()

        AccountPage(app)
            .tapDeviceManagementButton()

        DeviceManagementPage(app)
            .waitForDeviceList()
            .verifyRemovableDeviceCount(otherDevicesCount)
            .tapRemoveDeviceButton(cellIndex: 1)

        DeviceManagementLogOutDeviceConfirmationAlert(app)
            .tapYesLogOutDeviceButton()

        DeviceManagementPage(app)
            .waitForDeviceList()
            .waitForNoLoading()
            .verifyRemovableDeviceCount(otherDevicesCount - 1)
    }

    /// Verify logging in works. Will retry x number of times since login request sometimes time out.
    func testLogin() throws {
        let hasTimeAccountNumber = getAccountWithTime()

        addTeardownBlock {
            self.deleteTemporaryAccountWithTime(accountNumber: hasTimeAccountNumber)
        }

        login(accountNumber: hasTimeAccountNumber)

        HeaderBar(app)
            .verifyDeviceLabelShown()
    }

    func testLoginWithIncorrectAccountNumber() throws {
        LoginPage(app)
            .tapAccountNumberTextField()
            .enterText("0000000000000000")
            .tapAccountNumberSubmitButton()
            .verifyFailIconShown()
            .waitForPageToBeShown()  // Verify still on login page
    }

    func testLoginToAccountWithTooManyDevices() throws {
        // Setup
        let temporaryAccountNumber = createTemporaryAccountWithoutTime()
        mullvadAPIWrapper.addDevices(5, account: temporaryAccountNumber)

        // Teardown
        addTeardownBlock {
            self.mullvadAPIWrapper.deleteAccount(temporaryAccountNumber)
        }

        login(accountNumber: temporaryAccountNumber)

        HeaderBar(app)
            .verifyDeviceLabelShown()

        // And then taken to out of time page because this account don't have any time added to it
        OutOfTimePage(app)
    }

    func testLogOut() throws {
        let newAccountNumber = createTemporaryAccountWithoutTime()
        login(accountNumber: newAccountNumber)
        XCTAssertEqual(try mullvadAPIWrapper.getDevices(newAccountNumber).count, 1, "Account has one device")

        HeaderBar(app)
            .tapAccountButton()

        AccountPage(app)
            .tapLogOutButton()

        LoginPage(app)

        XCTAssertEqual(try mullvadAPIWrapper.getDevices(newAccountNumber).count, 0, "Account has 0 devices")
        mullvadAPIWrapper.deleteAccount(newAccountNumber)
    }

    func testTimeLeft() throws {
        let hasTimeAccountNumber = getAccountWithTime()

        addTeardownBlock {
            self.deleteTemporaryAccountWithTime(accountNumber: hasTimeAccountNumber)
        }

        login(accountNumber: hasTimeAccountNumber)

        let accountExpiry = try mullvadAPIWrapper.getAccountExpiry(hasTimeAccountNumber)

        HeaderBar(app)
            .tapAccountButton()

        AccountPage(app)
            .verifyPaidUntil(accountExpiry)
    }

    func testOutOfTime() throws {
        let newAccountNumber = createTemporaryAccountWithoutTime()

        addTeardownBlock {
            self.deleteTemporaryAccountWithoutTime(
                accountNumber: newAccountNumber
            )
        }

        login(accountNumber: newAccountNumber)

        HeaderBar(app)
            .tapAccountButton()

        AccountPage(app)
            .verifyOutOfTime()
    }

    func testAddTimeInWelcomeViewProceeds() throws {
        LoginPage(app)
            .tapCreateAccountButton()
            .tryConfirmAccountCreation()
            .waitForAccountCreation()

        // Verify welcome page is shown and get account number from it
        let accountNumber = WelcomePage(app).getAccountNumber()

        // Teardown
        addTeardownBlock {
            self.mullvadAPIWrapper.deleteAccount(accountNumber)
        }

        addTime(accountNumber: accountNumber, days: 1)

        // Verify the app fetches the latest account data with added time
        // and proceeds.
        SetUpAccountCompletedPage(app)
    }
}
