//
//  RustGotaTunAdapter.swift
//  PacketTunnel
//
//  Created by Emīls on 2026-08-13.
//  Copyright © 2026 Mullvad VPN AB. All rights reserved.
//

import Foundation
import MullvadLogging
import MullvadRustRuntime
import PacketTunnelCore

/// GotaTun adapter backed by the Rust FFI via the UniFFI-generated `GotaTunTunnel`.
///
/// This is the single boundary that maps `PacketTunnelCore`'s FFI-agnostic
/// `GotaTunConfig` to the UniFFI-generated `MullvadRustRuntime.GotaTunConfig` and
/// bridges the generated `GotaTunCallback` to the domain `GotaTunCallbackHandler`,
/// keeping `PacketTunnelCore` decoupled from the FFI layer.
/// Each instance manages a single connection attempt.
final class RustGotaTunAdapter: GotaTunAdapterProtocol, @unchecked Sendable {
    private let logger = Logger(label: "RustGotaTunAdapter")
    private var tunnel: GotaTunTunnel?

    func startTunnel(config: GotaTunConfig, callbackHandler: GotaTunCallbackHandler) throws {

        do {
            tunnel = try GotaTunTunnel.start(
                config: config,
                callback: CallbackProxy(callbackHandler)
            )
        } catch let error as GotaTunFfiError {
            throw error.toGotaTunError()
        }

        logger.debug("Tunnel started via GotaTunTunnel")
    }

    func stopTunnel() {
        tunnel?.stop()
        tunnel = nil
    }

    func recycleUdpSockets() {
        tunnel?.recycleUdpSockets()
    }

    func suspendTunnel() {
        tunnel?.suspend()
    }

    func wakeTunnel() {
        tunnel?.wake()
    }

    deinit {
        stopTunnel()
    }
}

private final class CallbackProxy: GotaTunCallback {
    private let handler: GotaTunCallbackHandler

    init(_ handler: GotaTunCallbackHandler) {
        self.handler = handler
    }

    func onTransportSelected(transport: GotaTunTransport) {
        handler.onTransportSelected(transport)
    }

    func onConnected() {
        handler.onConnected()
    }

    func onTimeout() {
        handler.onTimeout()
    }

    func onError(error: GotaTunFfiError) {
        handler.onError(error.toGotaTunError())
    }
}

extension GotaTunFfiError {
    func toGotaTunError() -> GotaTunError {
        switch self {
        case .InvalidConfig(let description):
            return .invalidConfig(description)
        case .BindSockets(let description):
            return .bindSockets(description)
        case .PqNegotiation(let description):
            return .pqNegotiation(description)
        case .Internal(let description):
            return .internalError(description)
        }
    }
}
