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
import MullvadREST
import XCTest

class PartnerAPIClient {
    let baseURL = URL(string: "https://partner.stagemole.eu/v1/")!

    lazy var accessToken: String = {
        guard let token = Bundle(for: BaseUITestCase.self).infoDictionary?["PartnerApiToken"] as? String else {
            fatalError("Failed to retrieve partner API token from config")
        }
        return token
    }()

    /// Add time to an account
    /// - Parameters:
    ///   - accountNumber: Account number
    ///   - days: Number of days to add. Needs to be between 1 and 31.
    func addTime(accountNumber: String, days: Int) -> Date {
        let jsonResponse = sendRequest(
            method: "POST",
            endpoint: "accounts/\(accountNumber)/extend",
            jsonObject: ["days": "\(days)"]
        )

        guard let newExpiryString = jsonResponse["new_expiry"] as? String else {
            XCTFail("Failed to read new account expiry from response")
            return Date()
        }

        let dateFormatter = ISO8601DateFormatter()
        guard let newExpiryDate = dateFormatter.date(from: newExpiryString) else {
            XCTFail("Failed to create Date object from date string")
            return Date()
        }

        return newExpiryDate
    }

    func createAccount() -> String {
        let jsonResponse = sendRequest(method: "POST", endpoint: "accounts", jsonObject: nil)

        guard let accountNumber = jsonResponse["id"] as? String else {
            XCTFail("Failed to read created account number")
            return String()
        }

        return accountNumber
    }

    func deleteAccount(accountNumber: String) {
        _ = sendRequest(method: "DELETE", endpoint: "accounts/\(accountNumber)", jsonObject: nil)
    }

    private func sendRequest(method: String, endpoint: String, jsonObject: [String: Any]?) -> [String: Any] {
        var request = URLRequest(url: baseURL.appendingPathComponent(endpoint))
        request.setValue("Basic \(accessToken)", forHTTPHeaderField: "Authorization")
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpMethod = method

        if let jsonObject {
            do {
                request.httpBody = try JSONSerialization.data(withJSONObject: jsonObject)
            } catch {
                XCTFail("Failed to serialize JSON object")
                return [:]
            }
        }

        let retryStrategy = REST.RetryStrategy.default
        let delayIterator = retryStrategy.makeDelayIterator()

        var lastError: Error?
        for attempt in 0...retryStrategy.maxRetryCount {
            do {
                if let result = try attemptRequest(request) {
                    return result
                }
                lastError = URLError(.cannotParseResponse)
            } catch {
                lastError = error
            }

            guard attempt < retryStrategy.maxRetryCount else { break }

            if let delay = delayIterator.next() {
                Thread.sleep(forTimeInterval: delay / .seconds(1))
            }
        }

        XCTFail(
            "\(method) \(endpoint) failed after \(retryStrategy.maxRetryCount + 1) attempt(s): "
                + "\(lastError.map { "\($0)" } ?? "unknown error")"
        )
        return [:]
    }

    private func attemptRequest(_ request: URLRequest) throws -> [String: Any]? {
        let completionHandlerInvokedExpectation = XCTestExpectation(
            description: "Completion handler for the request is invoked"
        )
        nonisolated(unsafe) var result: Result<(Data, URLResponse), Error>?

        let dataTask = URLSession.shared.dataTask(with: request) { data, response, error in
            defer { completionHandlerInvokedExpectation.fulfill() }
            if let data, let response {
                result = .success((data, response))
            } else {
                result = .failure(error ?? URLError(.unknown))
            }
        }
        dataTask.resume()

        // URLSession times the request out on its own; the extra margin only guards against
        // the completion handler never being invoked.
        let waitResult = XCTWaiter().wait(
            for: [completionHandlerInvokedExpectation],
            timeout: request.timeoutInterval + 5
        )
        guard waitResult == .completed, let result else {
            dataTask.cancel()
            throw URLError(.timedOut)
        }

        let (data, response) = try result.get()

        guard
            let response = response as? HTTPURLResponse,
            200...204 ~= response.statusCode
        else {
            print("Response error: \(response.description)")
            throw URLError(.badServerResponse)
        }

        return if data.isEmpty {
            [:]
        } else {
            try JSONSerialization.jsonObject(with: data) as? [String: Any]
        }
    }
}
