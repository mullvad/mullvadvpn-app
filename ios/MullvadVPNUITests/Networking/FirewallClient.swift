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
import SystemConfiguration
import UIKit
import XCTest

class FirewallClient: TestRouterAPIClient, @unchecked Sendable {
    let testDeviceIdentifier = Bundle(for: FirewallClient.self).infoDictionary?["TestDeviceIdentifier"] as! String

    lazy var sessionIdentifier = {
        guard let uuid = UUID(uuidString: self.testDeviceIdentifier)?.uuidString else {
            fatalError("Check your test device identifier in the Info.plist")
        }
        return "urn:uuid:" + uuid
    }()
    /// Create a new rule associated to the device under test
    public func createRule(_ firewallRule: FirewallRule) {
        let createRuleURL = TestRouterAPIClient.baseURL.appendingPathComponent("rule")

        var request = URLRequest(url: createRuleURL)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")

        let dataDictionary: [String: Any] = [
            "label": sessionIdentifier,
            "from": firewallRule.fromIPAddress,  // Deprecated, replaced by "src"
            "to": firewallRule.toIPAddress,  // Deprecated, replaced by "dst"
            "src": firewallRule.fromIPAddress,
            "dst": firewallRule.toIPAddress,
            "block_all_except_dst": firewallRule.inverted,
            "protocols": firewallRule.protocolsAsStringArray(),
        ]

        nonisolated(unsafe) var requestError: Error?
        nonisolated(unsafe) var requestResponse: URLResponse?
        let completionHandlerInvokedExpectation = XCTestExpectation(
            description: "Completion handler for the request is invoked"
        )

        do {
            let jsonData = try JSONSerialization.data(withJSONObject: dataDictionary)
            request.httpBody = jsonData

            let dataTask = URLSession.shared.dataTask(with: request) { _, response, error in
                requestError = error
                requestResponse = response
                completionHandlerInvokedExpectation.fulfill()
            }

            dataTask.resume()

            let waitResult = XCTWaiter.wait(for: [completionHandlerInvokedExpectation], timeout: 5)

            if waitResult != .completed {
                XCTFail("Failed to create firewall rule - timeout")
            } else {
                if let response = requestResponse as? HTTPURLResponse {
                    if response.statusCode != 201 {
                        XCTFail(
                            "Failed to create firewall rule - unexpected response status code \(response.statusCode)"
                        )
                    }
                }

                if let error = requestError {
                    XCTFail("Failed to create firewall rule - encountered error \(error.localizedDescription)")
                }
            }
        } catch {
            XCTFail("Failed to create firewall rule - couldn't serialize JSON")
        }
    }

    /// Remove all firewall rules associated to this device under test
    public func removeRules() {
        let removeRulesURL = TestRouterAPIClient.baseURL.appendingPathComponent("remove-rules/\(sessionIdentifier)")

        var request = URLRequest(url: removeRulesURL)
        request.httpMethod = "DELETE"

        nonisolated(unsafe) var requestResponse: URLResponse?
        nonisolated(unsafe) var requestError: Error?
        let completionHandlerInvokedExpectation = XCTestExpectation(
            description: "Completion handler for the request is invoked"
        )

        let dataTask = URLSession.shared.dataTask(with: request) { _, response, error in
            requestResponse = response
            requestError = error
            completionHandlerInvokedExpectation.fulfill()
        }

        dataTask.resume()

        /// Guarantee that failing to remove the firewall does not cancel the rest of a `tearDown` sequence
        XCTExpectFailure("Failed to remove firewall rules, next tests might not run as expected", options: .nonStrict())
        {
            let waitResult = XCTWaiter.wait(for: [completionHandlerInvokedExpectation], timeout: 5)

            if waitResult != .completed {
                XCTFail("Failed to remove firewall rules - timeout")
            } else {
                if let response = requestResponse as? HTTPURLResponse, response.statusCode != 200 {
                    XCTFail("Failed to remove firewall rules - unexpected server response")
                }

                if let error = requestError {
                    XCTFail("Failed to remove firewall rules - encountered error \(error.localizedDescription)")
                }
            }
        }
    }
}
