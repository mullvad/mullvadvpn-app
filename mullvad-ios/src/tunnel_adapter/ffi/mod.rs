//! uniffi FFI for the iOS tunnel adapter.
//!
//! Swift builds a [`GotaTunConfig`] record (with [`GotaTunPeer`] and
//! [`GotaTunObfuscation`]) and constructs a [`GotaTunTunnel`] object, passing a
//! foreign-implemented [`GotaTunCallback`]. All validation/parsing happens in
//! [`GotaTunTunnel::start`]; the object owns the running [`IosTunnelAdapter`] and
//! stops it on drop.

use std::sync::Arc;

use ipnetwork::IpNetwork;
use tunnel_obfuscation::multiplexer::Transport;

use crate::type_bridges::{UniIpv4Addr, UniIpv6Addr, UniSocketAddr};

use super::{
    BoundUdpTransports, IosTunnelAdapter, ObfuscationProxyError, PeerParameters,
    TunnelCallbackHandler, TunnelError, TunnelParameters,
    params::{TransportKind, TransportParameters},
};
use talpid_tunnel_config_client::negotiation::NegotiationError;

/// A WireGuard peer (entry or exit).
#[derive(uniffi::Record)]
pub struct GotaTunPeer {
    /// Peer's WireGuard public key (32 bytes).
    pub public_key: Vec<u8>,
    /// Peer endpoint.
    pub endpoints: Vec<UniSocketAddr>,
}

/// Full tunnel configuration.
#[derive(uniffi::Record)]
pub struct GotaTunConfig {
    /// File descriptor for the tunnel.
    pub tunnel_fd: i32,
    /// WireGuard private key (32 bytes).
    pub private_key: Vec<u8>,
    /// Tunnel interface IPv4 address (e.g. "10.64.0.2").
    pub ipv4_address: UniIpv4Addr,
    /// Tunnel interface IPv6 address.
    pub ipv6_address: UniIpv6Addr,
    /// Tunnel MTU.
    pub mtu: u16,
    /// Exit peer (always present).
    pub exit_peer: GotaTunPeer,
    /// Entry peer for multihop, or `None` for singlehop.
    pub entry_peer: Option<GotaTunPeer>,
    /// Gateway IPv4 address used for connectivity pings (e.g. "10.64.0.1").
    pub ipv4_gateway: UniIpv4Addr,
    /// How long to wait for the tunnel to establish connectivity (seconds).
    pub establish_timeout_secs: u32,
    /// Enable post-quantum key exchange.
    pub enable_pq: bool,
    /// Enable DAITA.
    pub enable_daita: bool,
    /// Transport methods for the ingress relay. Can be direct or obfuscated.
    pub transports: Vec<GotaTunTransport>,
}

/// Obfuscation method applied to the ingress relay connection.
#[derive(uniffi::Record)]
pub struct GotaTunTransport {
    endpoint: UniSocketAddr,
    kind: GotaTunTransportKind,
}
#[derive(uniffi::Enum)]
pub enum GotaTunTransportKind {
    Direct,
    UdpOverTcp,
    Shadowsocks,
    Quic { hostname: String, token: String },
    Lwo { server_public_key: Vec<u8> },
}
impl From<&Transport> for GotaTunTransport {
    fn from(transport: &Transport) -> Self {
        use tunnel_obfuscation::Settings;
        match transport {
            Transport::Direct(endpoint) => GotaTunTransport {
                endpoint: UniSocketAddr(*endpoint),
                kind: GotaTunTransportKind::Direct,
            },
            Transport::Obfuscated(Settings::Udp2Tcp(settings)) => GotaTunTransport {
                endpoint: UniSocketAddr(settings.peer),
                kind: GotaTunTransportKind::Direct,
            },
            Transport::Obfuscated(Settings::Shadowsocks(settings)) => GotaTunTransport {
                endpoint: UniSocketAddr(settings.shadowsocks_endpoint),
                kind: GotaTunTransportKind::Shadowsocks,
            },
            Transport::Obfuscated(Settings::Quic(settings)) => GotaTunTransport {
                endpoint: UniSocketAddr(settings.quic_endpoint()),
                kind: GotaTunTransportKind::Quic {
                    hostname: settings.hostname().to_string(),
                    token: settings.auth_token().to_string(),
                },
            },
            Transport::Obfuscated(Settings::Lwo(settings)) => GotaTunTransport {
                endpoint: UniSocketAddr(settings.server_addr),
                kind: GotaTunTransportKind::Lwo {
                    server_public_key: settings.server_public_key.as_bytes().to_vec(),
                },
            },
        }
    }
}

/// Error returned when starting a tunnel.
#[derive(Debug, uniffi::Error)]
pub enum GotaTunFfiError {
    /// A field in the config was malformed (bad key length, unparsable address, ...).
    InvalidConfig(String),
    /// UDP sockets could not be bound, typically because no interface is available.
    BindSockets(String),
    /// Post-quantum key negotiation failed, typically a timeout or other retryable event
    PQNegotiation(String),
    /// An internal failure (e.g. the async runtime was unavailable).
    Internal(String),
}

impl std::fmt::Display for GotaTunFfiError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            GotaTunFfiError::InvalidConfig(msg) => write!(f, "invalid config: {msg}"),
            GotaTunFfiError::BindSockets(msg) => write!(f, "failed to bind UDP sockets: {msg}"),
            GotaTunFfiError::PQNegotiation(msg) => {
                write!(f, "post-quantum key negotiation failed: {msg}")
            }
            GotaTunFfiError::Internal(msg) => write!(f, "internal error: {msg}"),
        }
    }
}

impl std::error::Error for GotaTunFfiError {}

/// Callbacks from the tunnel adapter to Swift. Implemented on the Swift side and
/// invoked from Rust-owned threads. Each method fires at most once per adapter,
/// except `on_timeout`, which may fire after `on_connected` if connectivity drops.
#[uniffi::export(callback_interface)]
pub trait GotaTunCallback: Send + Sync + 'static {
    /// The tunnel can successfully connect using this transport.
    fn on_transport_selected(&self, transport: GotaTunTransport);
    /// The tunnel is connected and traffic flows.
    fn on_connected(&self);
    /// The pinger timed out.
    fn on_timeout(&self);
    /// A fatal error occurred.
    fn on_error(&self, error: GotaTunFfiError);
}

/// Bridges the foreign [`GotaTunCallback`] to the internal [`TunnelCallbackHandler`].
struct CallbackBridge(Box<dyn GotaTunCallback>);

impl TunnelCallbackHandler for CallbackBridge {
    fn on_connected(&self) {
        self.0.on_connected();
    }
    fn on_timeout(&self) {
        self.0.on_timeout();
    }
    fn on_error(&self, error: TunnelError) {
        let mapped_error = match &error {
            TunnelError::ObfuscationProxyError(ObfuscationProxyError::LocalSocketError(
                tunnel_obfuscation::Error::BindRemoteUdp(_)
                | tunnel_obfuscation::Error::ConnectRemoteUdp(_)
                | tunnel_obfuscation::Error::CreateQuicObfuscator(
                    tunnel_obfuscation::quic::Error::BindError(_),
                )
                | tunnel_obfuscation::Error::CreateUdp2TcpObfuscator(
                    tunnel_obfuscation::udp2tcp::Error::ConnectTcp(_)
                    | tunnel_obfuscation::udp2tcp::Error::CreateTcpSocket(_),
                ),
            ))
            | TunnelError::RebindUdpSocket(_)
            | TunnelError::ICMPSocketError(_) => GotaTunFfiError::BindSockets(format!("{error}")),
            TunnelError::NegotiatePQError(
                NegotiationError::Exchange(_) | NegotiationError::Timeout(_),
            ) => GotaTunFfiError::PQNegotiation(format!("{error}")),
            _ => GotaTunFfiError::Internal(format!("{error}")),
        };
        self.0.on_error(mapped_error);
    }

    fn on_transport_selected(&self, transport: &Transport) {
        self.0
            .on_transport_selected(GotaTunTransport::from(transport));
    }
}

/// A running GotaTun tunnel. Dropping it stops the tunnel (via
/// [`IosTunnelAdapter`]'s `Drop`); `stop` is exposed for deterministic teardown.
#[derive(uniffi::Object)]
pub struct GotaTunTunnel {
    adapter: IosTunnelAdapter,
}
#[uniffi::export]
impl GotaTunTunnel {
    /// Start a tunnel with the given TUN file descriptor, config, and callbacks.
    ///
    /// Validates and parses the config, then spawns the adapter. Exactly one of
    /// `on_connected`/`on_timeout`/`on_error` will be invoked on `callback`.
    #[uniffi::constructor]
    pub fn start(
        config: GotaTunConfig,
        callback: Box<dyn GotaTunCallback>,
    ) -> Result<Arc<Self>, GotaTunFfiError> {
        let params = build_tunnel_parameters(config)?;
        let runtime = crate::mullvad_ios_runtime().map_err(GotaTunFfiError::Internal)?;

        // Bind before returning, so a missing interface is reported to the caller instead of
        // arriving later as a callback that races the rest of startup.
        let udp = runtime
            .block_on(BoundUdpTransports::bind())
            .map_err(|e| GotaTunFfiError::BindSockets(e.to_string()))?;

        let handler: Arc<dyn TunnelCallbackHandler> = Arc::new(CallbackBridge(callback));
        let adapter = IosTunnelAdapter::start(runtime, params, udp, handler);
        Ok(Arc::new(Self { adapter }))
    }

    /// Stop and tear down the tunnel. Safe to call multiple times.
    pub fn stop(&self) {
        self.adapter.stop();
    }

    /// Recycle UDP sockets after a network path change.
    pub fn recycle_udp_sockets(&self) {
        self.adapter.recycle_udp_sockets();
    }

    /// Suspend the tunnel (device sleep).
    pub fn suspend(&self) {
        self.adapter.suspend();
    }

    /// Wake the tunnel from suspension.
    pub fn wake(&self) {
        self.adapter.wake();
    }
}

fn key32(bytes: &[u8], what: &str) -> Result<[u8; 32], GotaTunFfiError> {
    bytes.try_into().map_err(|_| {
        GotaTunFfiError::InvalidConfig(format!("{what} must be 32 bytes, got {}", bytes.len()))
    })
}

/// The full IPv4 + IPv6 internet, used as the exit peer's allowed IPs.
fn catch_all_ips() -> Vec<IpNetwork> {
    vec!["0.0.0.0/0".parse().unwrap(), "::/0".parse().unwrap()]
}

fn build_peer(
    peer: &GotaTunPeer,
    allowed_ips: Vec<IpNetwork>,
) -> Result<PeerParameters, GotaTunFfiError> {
    let UniSocketAddr(endpoint) =
        peer.endpoints
            .first()
            .copied()
            .ok_or(GotaTunFfiError::InvalidConfig(
                "no endpoint address was given".to_string(),
            ))?;

    Ok(PeerParameters {
        public_key: key32(&peer.public_key, "peer public key")?,
        endpoint,
        allowed_ips,
    })
}

fn build_obfuscation(
    obfuscation: GotaTunTransport,
) -> Result<TransportParameters, GotaTunFfiError> {
    let endpoint = obfuscation.endpoint.0;
    Ok(match obfuscation.kind {
        GotaTunTransportKind::Direct => TransportParameters {
            endpoint,
            kind: TransportKind::Direct,
        },
        GotaTunTransportKind::UdpOverTcp => TransportParameters {
            endpoint,
            kind: TransportKind::UdpOverTcp,
        },
        GotaTunTransportKind::Shadowsocks => TransportParameters {
            endpoint,
            kind: TransportKind::Shadowsocks,
        },
        GotaTunTransportKind::Quic { hostname, token } => TransportParameters {
            endpoint,
            kind: TransportKind::Quic { hostname, token },
        },
        GotaTunTransportKind::Lwo { server_public_key } => TransportParameters {
            endpoint,
            kind: TransportKind::Lwo {
                server_public_key: key32(&server_public_key, "LWO server public key")?,
            },
        },
    })
}

fn build_tunnel_parameters(config: GotaTunConfig) -> Result<TunnelParameters, GotaTunFfiError> {
    // The exit peer carries all user traffic (full internet). In multihop the entry
    // peer only carries the exit relay's encrypted UDP, so its single allowed IP is
    // the exit endpoint's address (a host route).
    let exit_peer = build_peer(&config.exit_peer, catch_all_ips())?;
    let entry_peer = config
        .entry_peer
        .as_ref()
        .map(|peer| build_peer(peer, vec![IpNetwork::from(exit_peer.endpoint.ip())]))
        .transpose()?;

    let mut obfuscations = Vec::new();
    for obfuscation in config.transports {
        obfuscations.push(build_obfuscation(obfuscation)?);
    }

    Ok(TunnelParameters {
        tun_fd: config.tunnel_fd,
        private_key: key32(&config.private_key, "private key")?,
        ipv4_addr: config.ipv4_address.0,
        ipv6_addr: config.ipv6_address.0,
        mtu: config.mtu,
        exit_peer,
        entry_peer,
        ipv4_gateway: config.ipv4_gateway.0,
        establish_timeout_secs: config.establish_timeout_secs,
        enable_pq: config.enable_pq,
        enable_daita: config.enable_daita,
        transports: obfuscations,
    })
}
