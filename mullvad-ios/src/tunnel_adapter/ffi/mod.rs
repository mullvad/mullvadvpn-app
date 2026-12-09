//! uniffi FFI for the iOS tunnel adapter.
//!
//! Swift builds a [`GotaTunConfig`] record (with [`GotaTunPeer`] and
//! [`GotaTunObfuscation`]) and constructs a [`GotaTunTunnel`] object, passing a
//! foreign-implemented [`GotaTunCallback`]. All validation/parsing happens in
//! [`GotaTunTunnel::start`]; the object owns the running [`IosTunnelAdapter`] and
//! stops it on drop.

use std::net::{Ipv4Addr, Ipv6Addr};
use std::sync::Arc;

use ipnetwork::IpNetwork;

use crate::tunnel_adapter::params::ObfuscationKind;

use super::{
    BoundUdpTransports, IosTunnelAdapter, ObfuscationProxyError, PeerParameters,
    TunnelCallbackHandler, TunnelError, TunnelParameters, params::ObfuscationParameters,
};
use talpid_tunnel_config_client::negotiation::NegotiationError;

/// A WireGuard peer (entry or exit).
#[derive(uniffi::Record)]
pub struct GotaTunPeer {
    /// Peer's WireGuard public key (32 bytes).
    pub public_key: Vec<u8>,
    /// Peer endpoint as "ip:port".
    pub endpoints: Vec<String>,
}

/// Full tunnel configuration.
#[derive(uniffi::Record)]
pub struct GotaTunConfig {
    /// WireGuard private key (32 bytes).
    pub private_key: Vec<u8>,
    /// Tunnel interface IPv4 address (e.g. "10.64.0.2").
    pub ipv4_address: String,
    /// Tunnel interface IPv6 address.
    pub ipv6_address: String,
    /// Tunnel MTU.
    pub mtu: u16,
    /// Exit peer (always present).
    pub exit_peer: GotaTunPeer,
    /// Entry peer for multihop, or `None` for singlehop.
    pub entry_peer: Option<GotaTunPeer>,
    /// Gateway IPv4 address used for connectivity pings (e.g. "10.64.0.1").
    pub ipv4_gateway: String,
    /// How long to wait for the tunnel to establish connectivity (seconds).
    pub establish_timeout_secs: u32,
    /// Enable post-quantum key exchange.
    pub enable_pq: bool,
    /// Enable DAITA.
    pub enable_daita: bool,
    /// Obfuscation method for the ingress relay.
    pub obfuscation: Vec<GotaTunObfuscation>,
}

/// Obfuscation method applied to the ingress relay connection.
#[derive(uniffi::Record)]
pub struct GotaTunObfuscation {
    endpoints: Vec<String>,
    kind: GotaTunObfuscationKind,
}
#[derive(uniffi::Enum)]
pub enum GotaTunObfuscationKind {
    Off,
    UdpOverTcp,
    Shadowsocks,
    Quic { hostname: String, token: String },
    Lwo { server_public_key: Vec<u8> },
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
}

/// A running GotaTun tunnel. Dropping it stops the tunnel (via
/// [`IosTunnelAdapter`]'s `Drop`); `stop` is exposed for deterministic teardown.
#[derive(uniffi::Object)]
pub struct GotaTunTunnel {
    adapter: IosTunnelAdapter,
}
// pub fn check_route(address: SocketAddr) -> io::Result<()> {
//     let unspecified: IpAddr = match address {
//         SocketAddr::V4(_) => Ipv4Addr::UNSPECIFIED.into(),
//         SocketAddr::V6(_) => Ipv6Addr::UNSPECIFIED.into(),
//     };
//     std::net::UdpSocket::bind((unspecified, 0))?.connect(address)
// }
#[uniffi::export]
impl GotaTunTunnel {
    /// Start a tunnel with the given TUN file descriptor, config, and callbacks.
    ///
    /// Validates and parses the config, then spawns the adapter. Exactly one of
    /// `on_connected`/`on_timeout`/`on_error` will be invoked on `callback`.
    #[uniffi::constructor]
    pub fn start(
        tun_fd: i32,
        config: GotaTunConfig,
        callback: Box<dyn GotaTunCallback>,
    ) -> Result<Arc<Self>, GotaTunFfiError> {
        let params = build_tunnel_parameters(tun_fd, config)?;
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

fn parse<T>(value: &str, what: &str) -> Result<T, GotaTunFfiError>
where
    T: std::str::FromStr,
    T::Err: std::fmt::Display,
{
    value
        .parse()
        .map_err(|e| GotaTunFfiError::InvalidConfig(format!("invalid {what} '{value}': {e}")))
}

/// The full IPv4 + IPv6 internet, used as the exit peer's allowed IPs.
fn catch_all_ips() -> Vec<IpNetwork> {
    vec!["0.0.0.0/0".parse().unwrap(), "::/0".parse().unwrap()]
}

fn build_peer(
    peer: &GotaTunPeer,
    allowed_ips: Vec<IpNetwork>,
) -> Result<PeerParameters, GotaTunFfiError> {
    let mut endpoints = Vec::new();
    for endpoint in &peer.endpoints {
        endpoints.push(parse(endpoint, "peer endpoint")?);
    }
    Ok(PeerParameters {
        public_key: key32(&peer.public_key, "peer public key")?,
        endpoints,
        allowed_ips,
    })
}

fn build_obfuscation(
    obfuscation: GotaTunObfuscation,
) -> Result<ObfuscationParameters, GotaTunFfiError> {
    let kind = match obfuscation.kind {
        GotaTunObfuscationKind::Off => ObfuscationKind::Off,
        GotaTunObfuscationKind::UdpOverTcp => ObfuscationKind::UdpOverTcp,
        GotaTunObfuscationKind::Shadowsocks => ObfuscationKind::Shadowsocks,
        GotaTunObfuscationKind::Quic { hostname, token } => {
            ObfuscationKind::Quic { hostname, token }
        }
        GotaTunObfuscationKind::Lwo { server_public_key } => ObfuscationKind::Lwo {
            server_public_key: key32(&server_public_key, "LWO server public key")?,
        },
    };
    Ok(ObfuscationParameters {
        endpoints: obfuscation.endpoints,
        parameters: kind,
    })
}

fn build_tunnel_parameters(
    tun_fd: i32,
    config: GotaTunConfig,
) -> Result<TunnelParameters, GotaTunFfiError> {
    // The exit peer carries all user traffic (full internet). In multihop the entry
    // peer only carries the exit relay's encrypted UDP, so its single allowed IP is
    // the exit endpoint's address (a host route).
    let exit_peer = build_peer(&config.exit_peer, catch_all_ips())?;
    let entry_peer = config
        .entry_peer
        .as_ref()
        .map(|peer| {
            build_peer(
                peer,
                exit_peer
                    .endpoints
                    .iter()
                    .map(|endpoint| IpNetwork::from(endpoint.ip()))
                    .collect(),
            )
        })
        .transpose()?;

    let mut obfuscations = Vec::new();
    for obfuscation in config.obfuscation {
        obfuscations.push(build_obfuscation(obfuscation)?);
    }

    Ok(TunnelParameters {
        tun_fd,
        private_key: key32(&config.private_key, "private key")?,
        ipv4_addr: parse::<Ipv4Addr>(&config.ipv4_address, "IPv4 address")?,
        ipv6_addr: parse::<Ipv6Addr>(&config.ipv6_address, "IPv6 address")?,
        mtu: config.mtu,
        exit_peer,
        entry_peer,
        ipv4_gateway: parse::<Ipv4Addr>(&config.ipv4_gateway, "IPv4 gateway")?,
        establish_timeout_secs: config.establish_timeout_secs,
        enable_pq: config.enable_pq,
        enable_daita: config.enable_daita,
        obfuscation: obfuscations,
    })
}
