use ipnetwork::IpNetwork;
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr};
use talpid_types::net::{
    GenericTunnelOptions,
    obfuscation::{ObfuscatedTransports, TransportConfig},
    wireguard,
};
use tunnel_obfuscation::multiplexer::Transport;
use vec1::vec1;

/// Name to use for the tunnel device
#[cfg(target_os = "linux")]
pub(crate) const MULLVAD_INTERFACE_NAME: &str = "wg0-mullvad";

/// Config required to set up a single WireGuard tunnel
#[derive(Debug, Clone)]
pub struct Config {
    /// Contains tunnel endpoint specific config
    pub tunnel: wireguard::TunnelConfig,
    /// Entry peer
    pub entry_peer: wireguard::PeerConfig,
    /// Multihop exit peer
    pub exit_peer: Option<wireguard::PeerConfig>,
    /// IPv4 gateway
    pub ipv4_gateway: Ipv4Addr,
    /// IPv6 gateway
    pub ipv6_gateway: Option<Ipv6Addr>,
    /// Maximum transmission unit for the tunnel
    pub mtu: u16,
    /// Firewall mark
    // TODO: Should this be optional? Should it even be configurable?
    #[cfg(target_os = "linux")]
    pub fwmark: Option<u32>,
    /// Enable IPv6 routing rules
    #[cfg(target_os = "linux")]
    pub enable_ipv6: bool,
    /// Obfuscator config to be used for reaching the relay.
    pub obfuscator_config: ObfuscatedTransports,
    /// MTU including obfuscation overhead.
    pub obfuscation_mtu: u16,
    /// Enable quantum-resistant PSK exchange
    pub quantum_resistant: bool,
    /// Enable DAITA
    pub daita: bool,
    /// Networks routed into the tunnel device. Typically matches the union of all peers' allowed
    /// IPs.
    pub routes: Vec<IpNetwork>,
    /// Custom VPN configuration
    #[cfg(feature = "custom-vpn")]
    pub custom_vpn: Option<wireguard::CustomVpnConfig>,
}

/// Configuration errors
#[derive(thiserror::Error, Debug)]
pub enum Error {
    /// Supplied parameters don't contain a valid tunnel IP
    #[error("No valid tunnel IP")]
    InvalidTunnelIpError,

    /// Peer has no valid IPs
    #[error("Supplied peer has no valid IPs")]
    InvalidPeerIpError,
}

impl Config {
    /// Constructs a Config from parameters
    pub fn from_parameters(
        params: &wireguard::TunnelParameters,
        default_mtu: u16,
        obfuscation_mtu: u16,
    ) -> Result<Config, Error> {
        Self::new(
            &params.connection,
            &params.options,
            &params.generic_options,
            &params.obfuscation,
            default_mtu,
            obfuscation_mtu,
            #[cfg(feature = "custom-vpn")]
            params.custom_vpn.clone(),
        )
    }

    /// Constructs a new Config struct
    fn new(
        connection: &wireguard::ConnectionConfig,
        wg_options: &wireguard::TunnelOptions,
        generic_options: &GenericTunnelOptions,
        obfuscator_config: &ObfuscatedTransports,
        default_mtu: u16,
        obfuscation_mtu: u16,
        #[cfg(feature = "custom-vpn")] custom_vpn: Option<wireguard::CustomVpnConfig>,
    ) -> Result<Config, Error> {
        let mut tunnel = connection.tunnel.clone();

        let mtu = wg_options.mtu.unwrap_or(default_mtu);

        if tunnel.addresses.is_empty() {
            return Err(Error::InvalidTunnelIpError);
        }
        tunnel
            .addresses
            .retain(|ip| ip.is_ipv4() || generic_options.enable_ipv6);

        let ipv6_gateway = connection
            .ipv6_gateway
            .filter(|_opt| generic_options.enable_ipv6);

        let mut config = Config {
            tunnel,
            entry_peer: connection.peer.clone(),
            exit_peer: connection.exit_peer.clone(),
            ipv4_gateway: connection.ipv4_gateway,
            ipv6_gateway,
            mtu,
            #[cfg(target_os = "linux")]
            fwmark: connection.fwmark,
            #[cfg(target_os = "linux")]
            enable_ipv6: generic_options.enable_ipv6,
            obfuscator_config: obfuscator_config.to_owned(),
            obfuscation_mtu,
            quantum_resistant: wg_options.quantum_resistant,
            daita: wg_options.daita,
            routes: Vec::new(),
            #[cfg(feature = "custom-vpn")]
            custom_vpn,
        };

        for peer in config.peers_mut() {
            peer.allowed_ips
                .retain(|ip| ip.is_ipv4() || generic_options.enable_ipv6);
            if peer.allowed_ips.is_empty() {
                return Err(Error::InvalidPeerIpError);
            }
        }

        let routes: Vec<IpNetwork> = match &connection.routes {
            Some(routes) => routes
                .iter()
                .copied()
                .filter(|route| route.is_ipv4() || generic_options.enable_ipv6)
                .collect(),
            None => config
                .peers()
                .flat_map(|peer| peer.allowed_ips.iter())
                .copied()
                .collect(),
        };
        config.routes = routes;

        Ok(config)
    }

    /// Derive [crate::obfuscation::ObfuscationSettings] from the current config state.
    ///
    /// This is computed on demand so that it always reflects the current
    /// private key (which may change during ephemeral peer negotiation).
    pub fn obfuscation_settings(&self) -> crate::obfuscation::ObfuscationSettings {
        crate::obfuscation::settings_from_config(
            self.tunnel.private_key.public_key(),
            self.entry_peer.public_key.clone(),
            &self.obfuscator_config,
            self.obfuscation_mtu,
        )
    }

    /// Return whether the config connects to an exit peer from another remote peer.
    pub fn is_multihop(&self) -> bool {
        self.exit_peer.is_some()
    }

    /// Return whether ephemeral peers are negotiated when the tunnel is set up.
    pub fn negotiates_ephemeral_peers(&self) -> bool {
        self.quantum_resistant || self.daita
    }

    /// Return this config, using the ephemeral `private_key` and the PSKs negotiated with the
    /// entry and exit relays.
    pub fn with_ephemeral_keys(
        mut self,
        private_key: wireguard::PrivateKey,
        entry_psk: Option<wireguard::PresharedKey>,
        exit_psk: Option<wireguard::PresharedKey>,
    ) -> Self {
        self.tunnel.private_key = private_key;
        self.entry_peer.psk = entry_psk;
        if let Some(exit_peer) = &mut self.exit_peer {
            exit_peer.psk = exit_psk;
        }
        self
    }

    /// Return this config, reaching the entry relay only through `transport`.
    ///
    /// This is the single obfuscator of `transport`, or no obfuscation at all if it is direct.
    pub fn with_transport(mut self, transport: &Transport) -> Self {
        // TODO: Here, we transition from multiplexing to a single transport.
        // The `self.entry_peer.endpoint` value before this point is meaningless and `obfuscator_config`
        // must now be a single value. Consider refactoring `Config` into separate types for these states.
        match transport {
            Transport::Direct(endpoint) => {
                self.entry_peer.endpoint = *endpoint;
                self.obfuscator_config =
                    ObfuscatedTransports(vec1![TransportConfig::Direct(*endpoint)]);
            }
            Transport::Obfuscated(settings) => {
                let obfuscator_config = crate::obfuscation::config_from_single_settings(settings);
                self.obfuscator_config =
                    ObfuscatedTransports(vec1![TransportConfig::Obfuscation(obfuscator_config)]);
            }
        }
        self
    }

    /// Return the IPv4 address of the tunnel, if it has one.
    pub fn tunnel_ipv4(&self) -> Option<Ipv4Addr> {
        self.tunnel.addresses.iter().find_map(|ip| match ip {
            IpAddr::V4(ipv4_addr) => Some(*ipv4_addr),
            IpAddr::V6(..) => None,
        })
    }

    /// Return the IPv6 address of the tunnel, if it has one.
    pub fn tunnel_ipv6(&self) -> Option<Ipv6Addr> {
        self.tunnel.addresses.iter().find_map(|ip| match ip {
            IpAddr::V6(ipv6_addr) => Some(*ipv6_addr),
            IpAddr::V4(..) => None,
        })
    }

    /// Return the exit peer. `exit_peer` if it is set, otherwise `entry_peer`.
    pub fn exit_peer(&self) -> &wireguard::PeerConfig {
        self.exit_peer.as_ref().unwrap_or(&self.entry_peer)
    }

    /// Return the exit peer. `exit_peer` if it is set, otherwise `entry_peer`.
    pub fn exit_peer_mut(&mut self) -> &mut wireguard::PeerConfig {
        self.exit_peer.as_mut().unwrap_or(&mut self.entry_peer)
    }

    /// Return an iterator over all peers.
    pub fn peers(&self) -> impl Iterator<Item = &wireguard::PeerConfig> {
        self.exit_peer
            .as_ref()
            .into_iter()
            .chain(std::iter::once(&self.entry_peer))
    }

    /// Return a mutable iterator over all peers.
    pub fn peers_mut(&mut self) -> impl Iterator<Item = &mut wireguard::PeerConfig> {
        self.exit_peer
            .as_mut()
            .into_iter()
            .chain(std::iter::once(&mut self.entry_peer))
    }

    /// Return the networks routed into the tunnel device.
    pub fn get_tunnel_destinations(&self) -> impl Iterator<Item = IpNetwork> + '_ {
        self.routes.iter().copied()
    }
}
