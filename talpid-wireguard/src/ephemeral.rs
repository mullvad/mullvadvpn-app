//! Reach the relays before the tunnel is opened, through temporary GotaTun devices, to negotiate
//! ephemeral peers.

use crate::{
    CloseMsg, Error, connectivity,
    gotatun::{
        TransportFactory, lwo_timer_params, multiplexer_transport_factory, transport_factory,
    },
    obfuscation::RunningObfuscation,
};
use std::{sync::Arc, time::Duration};
use talpid_net::bypass::SocketBypass;
use talpid_tunnel_config_client::negotiation::{
    self, Negotiables, NegotiatedPeers, NegotiationConfig, NegotiationError, Relay, Relays,
};
use talpid_types::net::{
    obfuscation::{LwoVersion, ObfuscatorConfig, TransportConfig},
    wireguard::{ConnectionConfig, PeerConfig, PublicKey, TunnelParameters},
};
use tunnel_obfuscation::multiplexer::MultiplexerTransport;

/// How long the TCP handshake with a config service may take, and how long the connection may
/// then go without receiving anything.
const TCP_TIMEOUT: Duration = Duration::from_secs(4);
/// How often to probe an idle TCP connection to a config service, so that the relay keeps sending
/// something while it prepares a response, and [`TCP_TIMEOUT`] only fires if the relay is gone.
const TCP_KEEP_ALIVE: Duration = Duration::from_secs(1);

/// A WireGuard session with the ingress relay.
pub type IngressSession = negotiation::IngressSession<TransportFactory>;

/// Open a session with the ingress relay of `config`, through `obfuscation`.
///
/// The session uses a temporary GotaTun device, whichever WireGuard implementation the tunnel uses,
/// so it does not depend on a tunnel device.
pub async fn open_ingress_session(
    negotiation_config: &NegotiationConfig,
    obfuscation: RunningObfuscation,
    bypass: &Arc<dyn SocketBypass>,
) -> Result<IngressSession, CloseMsg> {
    let transport = ingress_transport(
        obfuscation,
        bypass,
        &negotiation_config.private_key.public_key(),
    );
    open_ingress_session_with_transport(negotiation_config, transport).await
}

/// Open a session through a multiplexer that has not selected a transport yet.
pub async fn open_multiplexer_ingress_session(
    negotiation_config: &NegotiationConfig,
    transport: MultiplexerTransport,
) -> Result<IngressSession, CloseMsg> {
    let transport =
        multiplexer_transport_factory(transport, negotiation_config.relays.ingress().endpoint);
    open_ingress_session_with_transport(negotiation_config, transport).await
}

async fn open_ingress_session_with_transport(
    negotiation_config: &NegotiationConfig,
    transport: TransportFactory,
) -> Result<IngressSession, CloseMsg> {
    IngressSession::new(negotiation_config, transport)
        .await
        .map_err(|error| CloseMsg::SetupError(Error::EphemeralPeerNegotiationError(error)))
}

/// Complete a handshake with the ingress relay through `session`. This waits indefinitely.
pub async fn handshake(session: &IngressSession) -> Result<(), CloseMsg> {
    session
        .handshake()
        .await
        .map_err(|error| CloseMsg::SetupError(Error::EphemeralPeerNegotiationError(error)))
}

/// Negotiate ephemeral peers with the relays in `config`, starting with the ingress relay, which
/// is reached through `ingress`.
///
/// In multihop, the exit relay is reached through the entry relay, by temporary GotaTun devices
/// that reach the entry relay through `obfuscation`.
pub async fn negotiate_ephemeral_peers(
    negotiables: Negotiables,
    negotiation_config: &NegotiationConfig,
    retry_attempt: u32,
    ingress: IngressSession,
    obfuscation: RunningObfuscation,
    bypass: &Arc<dyn SocketBypass>,
) -> Result<NegotiatedPeers, CloseMsg> {
    let entry_transport =
        |client_public_key: &PublicKey| ingress_transport(obfuscation, bypass, client_public_key);

    negotiation::negotiate_ephemeral_peers_over(
        negotiation_config,
        negotiables,
        ingress,
        entry_transport,
    )
    .await
    .map_err(|error| match error {
        NegotiationError::Timeout(_) => {
            log::warn!(
                "Timeout while negotiating ephemeral peers \
                 (retry {retry_attempt}, handshake timeout {:?}, PQ={}, DAITA={})",
                negotiation_config.handshake_timeout,
                negotiables.post_quantum,
                negotiables.daita,
            );
            CloseMsg::EphemeralPeerNegotiationTimeout
        }
        error => CloseMsg::SetupError(Error::EphemeralPeerNegotiationError(error)),
    })
}

/// The transport of a temporary device with `client_public_key`, which reaches the ingress relay
/// the same way as the tunnel does.
fn ingress_transport(
    obfuscation: RunningObfuscation,
    bypass: &Arc<dyn SocketBypass>,
    client_public_key: &PublicKey,
) -> TransportFactory {
    let obfuscation = obfuscation.with_client_public_key(client_public_key.clone());
    transport_factory(false, obfuscation, Arc::clone(bypass))
}

/// Parameters for negotiating with the relays of `config`, on attempt `retry_attempt` to connect.
pub fn negotiation_config(
    TunnelParameters {
        connection,
        obfuscation,
        ..
    }: &TunnelParameters,
    retry_attempt: u32,
) -> Result<NegotiationConfig, CloseMsg> {
    // An unreachable relay should fail as fast as the connectivity check would.
    let handshake_timeout = connectivity::establish_timeout(retry_attempt);
    Ok(NegotiationConfig {
        private_key: connection.tunnel.private_key.clone(),
        tunnel_ipv4: connection.tunnel.tunnel_ipv4().ok_or(CloseMsg::SetupError(
            Error::WireguardConfigError(crate::config::Error::InvalidTunnelIpError),
        ))?,
        config_service_ip: connection.ipv4_gateway,
        relays: relays(connection),
        // Return LWO v2 timer params, if it's the _only_ transport.
        ingress_timer_params: match obfuscation.as_slice() {
            [config] => timer_params_if_lwo_v2(config),
            _ => None,
        },
        // A stalled exchange is caught by the TCP timeout.
        timeout: None,
        handshake_timeout,
        tcp_timeout: Some(TCP_TIMEOUT),
        tcp_keep_alive: Some(TCP_KEEP_ALIVE),
        // `Config` has a single private key, since some tunnels use one device for multihop.
        separate_exit_key: false,
    })
}

pub fn timer_params_if_lwo_v2(
    obfuscation: &TransportConfig,
) -> Option<gotatun::noise::TimerParams> {
    match obfuscation {
        TransportConfig::Obfuscation(ObfuscatorConfig::Lwo { version, .. })
            if version == &LwoVersion::V2 =>
        {
            Some(lwo_timer_params())
        }
        _ => None,
    }
}

/// The relays of `config` to negotiate ephemeral peers with.
fn relays(connection: &ConnectionConfig) -> Relays {
    let relay = |peer: &PeerConfig| Relay {
        public_key: peer.public_key.clone(),
        endpoint: peer.endpoint,
    };
    match &connection.exit_peer {
        None => Relays::Singlehop(relay(&connection.peer)),
        Some(exit_peer) => Relays::Multihop {
            entry: relay(&connection.peer),
            exit: relay(exit_peer),
        },
    }
}
