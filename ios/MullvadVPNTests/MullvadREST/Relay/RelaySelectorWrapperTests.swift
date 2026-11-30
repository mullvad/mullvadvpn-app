// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import MullvadMockData
import XCTest

@testable import MullvadREST
@testable import MullvadSettings
@testable import MullvadTypes

class RelaySelectorWrapperTests: XCTestCase {
    let multihopWithDaitaConstraints = RelayConstraints(
        entryLocations: .only(UserSelectedRelays(locations: [.country("es")])),  // Relay with DAITA.
        exitLocations: .only(UserSelectedRelays(locations: [.country("us")]))
    )

    let multihopWithoutDaitaConstraints = RelayConstraints(
        entryLocations: .only(UserSelectedRelays(locations: [.country("se")])),  // Relay without DAITA.
        exitLocations: .only(UserSelectedRelays(locations: [.country("us")]))
    )

    let singlehopWithoutDaitaConstraints = RelayConstraints(
        exitLocations: .only(UserSelectedRelays(locations: [.country("se")]))  // Relay without DAITA.
    )

    let singlehopWithDaitaConstraints = RelayConstraints(
        exitLocations: .only(UserSelectedRelays(locations: [.country("es")]))  // Relay with DAITA.
    )

    var relayCache: RelayCache!
    override func setUpWithError() throws {
        let fileCache = MockFileCache(
            initialState: .exists(
                try StoredRelays(
                    rawData: try REST.Coding.makeJSONEncoder().encode(ServerRelaysResponseStubs.sampleRelays),
                    updatedAt: .distantPast
                ))
        )

        relayCache = RelayCache(fileCache: fileCache)
    }

    func testSelectRelayWithMultihopNever() throws {
        let wrapper = RelaySelectorWrapper(relayCache: relayCache)

        let settings = LatestTunnelSettings(
            relayConstraints: singlehopWithoutDaitaConstraints,
            tunnelMultihopState: .never,
            daita: DAITASettings(daitaState: .off)
        )

        let selectedRelays = try wrapper.selectRelays(tunnelSettings: settings, connectionAttemptCount: 0)
        XCTAssertNil(selectedRelays.entry)
    }

    func testSelectRelayWithMultihopAlways() throws {
        let wrapper = RelaySelectorWrapper(relayCache: relayCache)

        let settings = LatestTunnelSettings(
            relayConstraints: multihopWithDaitaConstraints,
            tunnelMultihopState: .always,
            daita: DAITASettings(daitaState: .off)
        )

        let selectedRelays = try wrapper.selectRelays(tunnelSettings: settings, connectionAttemptCount: 0)
        XCTAssertNotNil(selectedRelays.entry)
    }

    func testCanSelectRelayWithMultihopAlwaysAndDaitaOn() throws {
        let wrapper = RelaySelectorWrapper(relayCache: relayCache)

        let settings = LatestTunnelSettings(
            relayConstraints: multihopWithDaitaConstraints,
            tunnelMultihopState: .always,
            daita: DAITASettings(daitaState: .on)
        )

        XCTAssertNoThrow(try wrapper.selectRelays(tunnelSettings: settings, connectionAttemptCount: 0))
    }

    func testCannotSelectRelayWithMultihopAlwaysDaitaOn() throws {
        let wrapper = RelaySelectorWrapper(relayCache: relayCache)

        let settings = LatestTunnelSettings(
            relayConstraints: multihopWithoutDaitaConstraints,
            tunnelMultihopState: .always,
            daita: DAITASettings(daitaState: .on)
        )

        XCTAssertThrowsError(try wrapper.selectRelays(tunnelSettings: settings, connectionAttemptCount: 0))
    }

    func testCanSelectRelayWithMultihopNeverAndDaitaOn() throws {
        let wrapper = RelaySelectorWrapper(relayCache: relayCache)

        let settings = LatestTunnelSettings(
            relayConstraints: singlehopWithDaitaConstraints,
            tunnelMultihopState: .never,
            daita: DAITASettings(daitaState: .on)
        )

        let selectedRelays = try wrapper.selectRelays(tunnelSettings: settings, connectionAttemptCount: 0)
        XCTAssertNotNil(selectedRelays.exit)
    }

    // If DAITA is enabled and no supported relays are found, we should try to find the nearest
    // available relay that supports DAITA and use it as entry in a multihop selection.
    func testCanSelectRelayWithMultihopWhenNeededDaitaOnThroughMultihop() throws {
        let wrapper = RelaySelectorWrapper(relayCache: relayCache)

        let settings = LatestTunnelSettings(
            relayConstraints: singlehopWithoutDaitaConstraints,
            tunnelMultihopState: .whenNeeded,
            daita: DAITASettings(daitaState: .on)
        )

        let selectedRelays = try wrapper.selectRelays(tunnelSettings: settings, connectionAttemptCount: 0)
        XCTAssertNotNil(selectedRelays.entry)
    }

    func testValidWireguardPortDoesNotThrow() throws {
        let wrapper = RelaySelectorWrapper(relayCache: relayCache)

        let settings = LatestTunnelSettings(
            relayConstraints: .init(
                port:
                    .only(
                        ServerRelaysResponseStubs.sampleRelays.wireguard.portRanges.first!.first!
                    )
            )
        )

        XCTAssertNoThrow(
            try wrapper
                .selectRelays(tunnelSettings: settings, connectionAttemptCount: 0)
        )
    }

    func testInvalidWireguardPortThrows() throws {
        let wrapper = RelaySelectorWrapper(relayCache: relayCache)

        var settings = LatestTunnelSettings(
            relayConstraints: .init(port: .only(1)),
            wireGuardObfuscation: .init(state: .automatic)
        )

        XCTAssertThrowsError(
            try wrapper
                .selectRelays(tunnelSettings: settings, connectionAttemptCount: 0)
        )

        settings = LatestTunnelSettings(
            relayConstraints: .init(port: .only(1)),
            wireGuardObfuscation: .init(state: .off)
        )

        XCTAssertThrowsError(
            try wrapper
                .selectRelays(tunnelSettings: settings, connectionAttemptCount: 0)
        )
    }

    func testInvalidWireguardPortDoesNotThrowWhenObfuscated() throws {
        let wrapper = RelaySelectorWrapper(relayCache: relayCache)

        var settings = LatestTunnelSettings(
            relayConstraints: .init(port: .only(1)),
            wireGuardObfuscation: .init(state: .quic)
        )

        XCTAssertNoThrow(
            try wrapper
                .selectRelays(tunnelSettings: settings, connectionAttemptCount: 0)
        )

        settings = LatestTunnelSettings(
            relayConstraints: .init(port: .only(1)),
            wireGuardObfuscation: .init(state: .udpOverTcp)
        )

        XCTAssertNoThrow(
            try wrapper
                .selectRelays(tunnelSettings: settings, connectionAttemptCount: 0)
        )

        settings = LatestTunnelSettings(
            relayConstraints: .init(port: .only(1)),
            wireGuardObfuscation: .init(state: .shadowsocks)
        )

        XCTAssertNoThrow(
            try wrapper
                .selectRelays(tunnelSettings: settings, connectionAttemptCount: 0)
        )
    }

    /// Reproduces a customer log where relay selection failed on the 3rd attempt (QUIC) as no entry relay supports it.
    func testAutomaticObfuscationWithMultihopFailsOnThirdAttemptWhenEntryLacksQuic() throws {
        let wrapper = RelaySelectorWrapper(relayCache: relayCache)

        let settings = LatestTunnelSettings(
            relayConstraints: RelayConstraints(
                entryLocations: .only(UserSelectedRelays(locations: [.country("es")])),  // No QUIC support.
                exitLocations: .only(UserSelectedRelays(locations: [.country("us")]))
            ),
            wireGuardObfuscation: WireGuardObfuscationSettings(state: .automatic),
            tunnelMultihopState: .always
        )

        for attempt in 0..<UInt(ObfuscationMethodSelector.obfuscationOrder.count) {
            XCTAssertNoThrow(
                try wrapper.selectRelays(tunnelSettings: settings, connectionAttemptCount: attempt),
                "Attempt \(attempt)"
            )
        }
    }
}
