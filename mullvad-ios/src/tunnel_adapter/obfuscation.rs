use std::{
    io,
    net::{Ipv4Addr, Ipv6Addr, SocketAddr},
    sync::Arc,
};

use gotatun::{
    udp::{UdpTransportFactory, UdpTransportFactoryParams, socket::UdpSocket},
    x25519::StaticSecret,
};
use talpid_net::bypass::NoopBypass;
use talpid_types::net::ObfuscationType;
use tokio::sync::Mutex;
use tunnel_obfuscation::{
    create_transport,
    gotatun_transport::{
        MaybeObfuscatingRecv, MaybeObfuscatingSend, MaybeObfuscatingTransportFactory,
        RunningObfuscation,
    },
};

use crate::tunnel_adapter::params::ObfuscationKind;

use super::BoundUdpTransports;
use super::params::{ObfuscationParameters, TunnelParameters};

/// The ingress device's UDP transport: the pre-bound socket, obfuscated in place.
///
/// The obfuscation is held the way [`BoundUdpTransports`] holds the socket beneath it: a device
/// reads either only when it binds, so both are replaced by suspending the device, swapping, and
/// waking it.
#[derive(Clone)]
pub struct ObfuscatingTransports {
    udp: BoundUdpTransports,
    obfuscation: Arc<Mutex<Option<RunningObfuscation>>>,
    /// The relay this addresses. See [`MaybeObfuscatingTransportFactory`].
    peer_endpoint: SocketAddr,
}

impl ObfuscatingTransports {
    pub fn new(
        udp: BoundUdpTransports,
        obfuscation: Option<RunningObfuscation>,
        peer_endpoint: SocketAddr,
    ) -> Self {
        Self {
            udp,
            obfuscation: Arc::new(Mutex::new(obfuscation)),
            peer_endpoint,
        }
    }

    /// Replace the obfuscation. The device uses it from its next bind on.
    pub async fn replace(&self, obfuscation: Option<RunningObfuscation>) {
        *self.obfuscation.lock().await = obfuscation;
    }
}

impl UdpTransportFactory for ObfuscatingTransports {
    type Send = MaybeObfuscatingSend<UdpSocket>;
    type Recv = MaybeObfuscatingRecv<UdpSocket>;

    async fn bind(
        &mut self,
        params: &UdpTransportFactoryParams,
    ) -> io::Result<(Self::Send, Self::Recv)> {
        let obfuscation = self.obfuscation.lock().await.clone();
        MaybeObfuscatingTransportFactory::new(self.udp.clone(), obfuscation, self.peer_endpoint)
            .bind(params)
            .await
    }
}

pub enum ObfuscationProxyError {
    InvalidQuicToken(String),
    LocalSocketError(tunnel_obfuscation::Error),
}

impl std::fmt::Display for ObfuscationProxyError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            ObfuscationProxyError::InvalidQuicToken(msg) => write!(f, "Invalid QUIC token: {msg}"),
            ObfuscationProxyError::LocalSocketError(msg) => write!(f, "Local socket error: {msg}"),
        }
    }
}

/// Create the obfuscation that reaches the ingress relay. It is used by the temporary devices
/// that negotiate ephemeral peers, and then reused by the tunnel devices.
/// Returns `None` if obfuscation is off.
pub async fn create_obfuscation(
    params: &TunnelParameters,
) -> Result<Vec<RunningObfuscation>, ObfuscationProxyError> {
    let settings = obfuscation_settings(params)?;
    log::info!(
        "Obfuscating the traffic towards {:?} with one of the following: {}",
        params.ingress_peer().endpoints,
        settings
            .iter()
            .map(|settings| obfuscation_type(&settings))
            .map(|t| format!("{t}"))
            .collect::<Vec<_>>()
            .join(", ")
    );

    let mut obfuscation = Vec::new();
    for settings in settings {
        obfuscation.push(match settings {
            // LWO obfuscates each datagram in place, over the socket of the device.
            tunnel_obfuscation::Settings::Lwo(settings) => RunningObfuscation::Lwo(settings),
            settings => RunningObfuscation::Transport(
                create_transport(Arc::new(NoopBypass), &settings)
                    .await
                    .map_err(ObfuscationProxyError::LocalSocketError)?,
            ),
        });
    }
    Ok(obfuscation)
}

fn obfuscation_type(settings: &tunnel_obfuscation::Settings) -> ObfuscationType {
    match settings {
        tunnel_obfuscation::Settings::Udp2Tcp(_) => ObfuscationType::Udp2Tcp,
        tunnel_obfuscation::Settings::Shadowsocks(_) => ObfuscationType::Shadowsocks,
        tunnel_obfuscation::Settings::Quic(_) => ObfuscationType::Quic,
        tunnel_obfuscation::Settings::Lwo(_) => ObfuscationType::Lwo,
    }
}

/// The settings of the obfuscator that reaches the ingress relay.
/// Returns `None` if obfuscation is off.
pub fn obfuscation_settings(
    params: &TunnelParameters,
) -> Result<Vec<tunnel_obfuscation::Settings>, ObfuscationProxyError> {
    let ingress_endpoint = params.ingress_peer().endpoints[0];

    let mut all_settings = Vec::new();
    for obfuscation in &params.obfuscation {
        let settings = match &obfuscation.parameters {
            ObfuscationKind::Off => continue,
            ObfuscationKind::UdpOverTcp => {
                tunnel_obfuscation::Settings::Udp2Tcp(tunnel_obfuscation::udp2tcp::Settings {
                    peer: ingress_endpoint,
                })
            }
            ObfuscationKind::Shadowsocks => {
                let wg_ep = localhost_wg_endpoint(ingress_endpoint);
                tunnel_obfuscation::Settings::Shadowsocks(
                    tunnel_obfuscation::shadowsocks::Settings {
                        shadowsocks_endpoint: ingress_endpoint,
                        wireguard_endpoint: wg_ep,
                    },
                )
            }
            ObfuscationKind::Quic { hostname, token } => {
                let wg_ep = localhost_wg_endpoint(ingress_endpoint);
                let token = token
                    .parse::<tunnel_obfuscation::quic::AuthToken>()
                    .map_err(ObfuscationProxyError::InvalidQuicToken)?;
                tunnel_obfuscation::Settings::Quic(tunnel_obfuscation::quic::Settings::new(
                    ingress_endpoint,
                    hostname.clone(),
                    token,
                    wg_ep,
                ))
            }
            ObfuscationKind::Lwo { server_public_key } => {
                // Placeholder client key: every user of these settings overrides it with the key
                // of the device the obfuscation is for, via `with_client_public_key`.
                let device_public_key =
                    gotatun::x25519::PublicKey::from(&StaticSecret::from(params.private_key));
                tunnel_obfuscation::Settings::Lwo(tunnel_obfuscation::lwo::Settings {
                    server_addr: ingress_endpoint,
                    client_public_key: talpid_types::net::wireguard::PublicKey::from(
                        device_public_key.to_bytes(),
                    )
                    .into(),
                    server_public_key: talpid_types::net::wireguard::PublicKey::from(
                        *server_public_key,
                    ),
                    version: talpid_types::net::obfuscation::LwoVersion::V1,
                })
            }
        };
        all_settings.push(settings);
    }
    Ok(all_settings)
}

fn localhost_wg_endpoint(peer: SocketAddr) -> SocketAddr {
    if peer.is_ipv4() {
        SocketAddr::from((Ipv4Addr::LOCALHOST, 51820))
    } else {
        SocketAddr::from((Ipv6Addr::LOCALHOST, 51820))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn localhost_wg_endpoint_matches_family() {
        assert_eq!(
            localhost_wg_endpoint("1.2.3.4:51820".parse().unwrap()),
            SocketAddr::from((Ipv4Addr::LOCALHOST, 51820))
        );
        assert_eq!(
            localhost_wg_endpoint("[2001:db8::1]:51820".parse().unwrap()),
            SocketAddr::from((Ipv6Addr::LOCALHOST, 51820))
        );
    }
}
