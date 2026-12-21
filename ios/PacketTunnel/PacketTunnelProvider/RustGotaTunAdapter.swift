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

    func startTunnel(config: PacketTunnelCore.GotaTunConfig, callbackHandler: GotaTunCallbackHandler) throws {
        let ffiConfig = Self.makeFfiConfig(config)

        do {
            tunnel = try GotaTunTunnel.start(
                tunFd: config.tunnelFd,
                config: ffiConfig,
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

    // MARK: - Mapping

    /// Build the UniFFI config from the domain config.
    private static func makeFfiConfig(_ config: PacketTunnelCore.GotaTunConfig) -> MullvadRustRuntime.GotaTunConfig {
        let exitPeer = GotaTunPeer(
            publicKey: config.exitPeerPublicKey,
            endpoints: config.exitPeerEndpoints
        )

        let entryPeer: GotaTunPeer? = {
            guard let key = config.entryPeerPublicKey, let endpoints = config.entryPeerEndpoints
            else { return nil }
            return GotaTunPeer(publicKey: key, endpoints: endpoints)
        }()

        return MullvadRustRuntime.GotaTunConfig(
            privateKey: config.privateKey,
            ipv4Address: config.ipv4Address,
            ipv6Address: config.ipv6Address,
            mtu: config.mtu,
            exitPeer: exitPeer,
            entryPeer: entryPeer,
            ipv4Gateway: config.ipv4Gateway,
            establishTimeoutSecs: config.establishTimeout,
            enablePq: config.isPostQuantum,
            enableDaita: config.isDaitaEnabled,
            transports: makeTransport(config, entryPeer ?? exitPeer)
        )
    }

    private static func makeTransport(
        _ config: PacketTunnelCore.GotaTunConfig,
        _ ingressPeer: GotaTunPeer
    ) -> [GotaTunTransport] {
        switch config.obfuscationMethod {
        case .off:
            return ingressPeer.endpoints.map { .init(endpoint: $0, kind: .direct) }
        case .udpOverTcp:
            return ingressPeer.endpoints.map { .init(endpoint: $0, kind: .udpOverTcp) }
        case .shadowsocks:
            return ingressPeer.endpoints.map { .init(endpoint: $0, kind: .shadowsocks) }
        case let .quic(hostname, token):
            return ingressPeer.endpoints.map {
                .init(
                    endpoint: $0,
                    kind: .quic(hostname: hostname, token: token)
                )
            }
        case .lwo:
            // LWO obfuscates the handshake with the ingress relay's key.
            return ingressPeer.endpoints.map {
                .init(endpoint: $0, kind: .lwo(serverPublicKey: config.entryPeerPublicKey ?? config.exitPeerPublicKey))
            }
        }
    }
}

private final class CallbackProxy: GotaTunCallback {
    private let handler: GotaTunCallbackHandler

    init(_ handler: GotaTunCallbackHandler) {
        self.handler = handler
    }

    func onTransportSelected(transport: GotaTunTransport) {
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
