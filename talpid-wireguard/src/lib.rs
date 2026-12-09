//! Manage WireGuard tunnels.

#![deny(missing_docs)]

#[cfg(target_os = "linux")]
use crate::wireguard_kernel::nm_tunnel;

use self::config::Config;
#[cfg(windows)]
use futures::channel::mpsc;
use futures::channel::mpsc::UnboundedReceiver;
#[cfg(windows)]
use std::io;
use std::{
    net::IpAddr,
    path::Path,
    sync::{Arc, mpsc as sync_mpsc, mpsc::Sender},
    time::Duration,
};
#[cfg(not(target_os = "android"))]
use talpid_routing::{self, RequiredRoute};
use talpid_tunnel::{
    EventHook, TunnelArgs, TunnelEvent, TunnelMetadata, TunnelMonitorCommand,
    WIREGUARD_HEADER_SIZE, tun_provider,
};
use talpid_tunnel_config_client::negotiation::Negotiables;
use tunnel_obfuscation::{
    gotatun_transport::RunningObfuscation,
    multiplexer::{Transport, ip_udp_overhead},
};

use talpid_error::{BoxedError, ErrorExt};
use talpid_net::bypass::SocketBypass;
use talpid_types::net::wireguard::TunnelParameters;
use tokio::{sync::Mutex as AsyncMutex, task::JoinHandle};

#[cfg(feature = "custom-vpn")]
use {std::sync::Weak, tokio::sync::Mutex};

mod gotatun;

/// WireGuard config data-types
pub mod config;
mod connectivity;
#[cfg(feature = "custom-vpn")]
mod custom_vpn_stats;
mod ephemeral;
mod logging;
mod obfuscation;
mod stats;
#[cfg(target_os = "linux")]
pub(crate) mod wireguard_kernel;
#[cfg(windows)]
mod wireguard_nt;

#[cfg(not(target_os = "android"))]
mod mtu_detection;

type TunnelType = Box<dyn Tunnel>;

type Result<T> = std::result::Result<T, Error>;

/// Errors that can happen in the Wireguard tunnel monitor.
#[derive(thiserror::Error, Debug)]
pub enum Error {
    /// Failed to set up routing.
    #[error("Failed to setup routing")]
    SetupRoutingError(#[source] talpid_routing::Error),

    /// Tunnel timed out
    #[error("Tunnel timed out")]
    TimeoutError,

    /// Invalid WireGuard configuration
    #[error("Invalid WireGuard configuration")]
    WireguardConfigError(#[from] crate::config::Error),

    /// An interaction with a tunnel failed
    #[error("Tunnel failed")]
    TunnelError(#[from] TunnelError),

    /// Failed to run tunnel obfuscation
    #[error("Tunnel obfuscation failed")]
    ObfuscationError(#[source] tunnel_obfuscation::Error),

    /// Failed to set up connectivity monitor
    #[error("Connectivity monitor failed")]
    ConnectivityMonitorError(#[source] connectivity::Error),

    /// Failed while negotiating ephemeral peer
    #[error("Failed while negotiating ephemeral peer")]
    EphemeralPeerNegotiationError(
        #[source] talpid_tunnel_config_client::negotiation::NegotiationError,
    ),

    /// Failed to set up IP interfaces.
    #[cfg(windows)]
    #[error("Failed to set up IP interfaces")]
    IpInterfacesError,
}

impl Error {
    /// Return whether retrying the operation that caused this error is likely to succeed.
    pub fn is_recoverable(&self) -> bool {
        match self {
            Error::ObfuscationError(_) => true,
            Error::EphemeralPeerNegotiationError(_) => true,
            Error::TunnelError(TunnelError::RecoverableStartWireguardError(..)) => true,

            Error::SetupRoutingError(error) => error.is_recoverable(),

            #[cfg(target_os = "android")]
            Error::TunnelError(TunnelError::BypassError(_)) => true,

            #[cfg(windows)]
            Error::TunnelError(TunnelError::SetupTunnelDevice(_)) => true,

            _ => false,
        }
    }

    /// Get the inner tunnel device error, if there is one
    #[cfg(windows)]
    pub fn get_tunnel_device_error(&self) -> Option<&io::Error> {
        match self {
            Error::TunnelError(TunnelError::SetupTunnelDevice(tun_provider::Error::Io(error))) => {
                Some(error)
            }
            _ => None,
        }
    }
}

/// Spawns and monitors a wireguard tunnel
pub struct WireguardMonitor {
    runtime: tokio::runtime::Handle,
    /// Tunnel implementation
    tunnel: Arc<AsyncMutex<Option<TunnelType>>>,
    /// Callback to signal tunnel events
    event_hook: EventHook,
    close_msg_receiver: sync_mpsc::Receiver<CloseMsg>,
    pinger_stop_sender: connectivity::CancelToken,
}

#[cfg(not(target_os = "android"))]
/// Overrides the preference for the kernel module for WireGuard.
static FORCE_USERSPACE_WIREGUARD: std::sync::LazyLock<bool> = std::sync::LazyLock::new(|| {
    std::env::var("TALPID_FORCE_USERSPACE_WIREGUARD")
        .map(|v| v != "0")
        .unwrap_or(false)
});

#[cfg(not(target_os = "android"))]
/// Force the use of the kernel module for WireGuard. Causes a panic if features that require
/// userspace wireguard (i.e. GotaTun) are enabled, such as DAITA or any obfuscation.
static FORCE_KERNEL_WIREGUARD: std::sync::LazyLock<bool> = std::sync::LazyLock::new(|| {
    std::env::var("TALPID_FORCE_KERNEL_WIREGUARD")
        .map(|v| v != "0")
        .unwrap_or(false)
});

/// How long connecting to the ingress relay may take. Individual steps have their own timeouts.
/// The outer timeout is the total timeout for all steps (WG handshakes, multiplexer selection,
/// and ephemeral peer exchanges).
const INGRESS_CONNECT_TIMEOUT: Duration = Duration::from_secs(30);

impl WireguardMonitor {
    /// Starts a WireGuard tunnel with the given config
    #[cfg(not(target_os = "android"))]
    pub fn start(
        params: &TunnelParameters,
        args: TunnelArgs<'_>,
        _log_path: Option<&Path>,
    ) -> Result<WireguardMonitor> {
        // GotaTun applies every obfuscation method itself, so obfuscation requires it.
        let userspace_wireguard = params.use_userspace_wg()
            || !params.obfuscation.is_direct()
            || *FORCE_USERSPACE_WIREGUARD;
        assert!(
            !(*FORCE_KERNEL_WIREGUARD && userspace_wireguard),
            "Cannot force kernel WireGuard when userspace is required (DAITA, obfuscation, etc.)"
        );

        let (close_obfs_sender, close_obfs_listener) = sync_mpsc::channel();

        let bypass = obfuscation::create_socket_bypass(
            #[cfg(target_os = "linux")]
            params.connection.fwmark.unwrap_or_else(|| {
                log::error!("'fwmark' not set");
                0
            }),
        );

        // Do not reuse the tunnel adapter that the previous attempt left behind. This is a
        // precaution in case the interface gets broken in some way. Creating a new interface
        // is cheap compared to being unable to connect.
        #[cfg(target_os = "windows")]
        if args.retry_attempt > 0 {
            log::debug!("Creating a new tunnel adapter, since the previous attempt failed");
            args.tun_provider.lock().unwrap().close_adapter();
            wireguard_nt::close_cached_adapter();
        }

        #[cfg(target_os = "windows")]
        let (setup_done_tx, setup_done_rx) = mpsc::channel(0);

        let gateway = params.connection.ipv4_gateway;
        let (cancel_token, cancel_receiver) = connectivity::CancelToken::new();

        let monitor = WireguardMonitor {
            runtime: args.runtime.clone(),
            tunnel: Arc::new(AsyncMutex::new(None)),
            event_hook: args.event_hook.clone(),
            close_msg_receiver: close_obfs_listener,
            pinger_stop_sender: cancel_token,
        };

        let mut event_hook = args.event_hook.clone();
        let moved_tunnel = monitor.tunnel.clone();
        let runtime = args.runtime.clone();
        let tun_provider = args.tun_provider.clone();

        #[cfg(target_os = "windows")]
        let resource_dir = args.resource_dir.to_owned();
        let log_path = _log_path.map(Path::to_owned);
        let detect_mtu = params.options.mtu.is_none();
        let params = params.clone();
        let tunnel_fut = async move {
            let tunnel = moved_tunnel;

            let route_mtu = get_route_mtu(&params, &args.route_manager).await;

            let connection = tokio::time::timeout(
                INGRESS_CONNECT_TIMEOUT,
                connect_to_ingress(&params, args.retry_attempt, route_mtu, &bypass),
            )
            .await
            .unwrap_or_else(|_| {
                log::warn!(
                    "Failed to connect to the ingress relay within {INGRESS_CONNECT_TIMEOUT:?}"
                );
                Err(CloseMsg::EphemeralPeerNegotiationTimeout)
            })?;

            let IngressConnection {
                obfuscation,
                selected_obfuscation,
                negotiated_peers,
            } = connection;

            // TODO: Get endpoint from "obfuscation" instead, and remove "selected_obfuscation" from IngressConnection.
            let endpoint_addr = selected_obfuscation
                .obfuscation_endpoint()
                .endpoint
                .address
                .ip();
            let tunnel_mtu =
                calculate_tunnel_mtu(route_mtu, &params, userspace_wireguard, &obfuscation);

            // TODO: Create the config pointing to the selected obfuscation, as was done by `Config::with_transport`
            // OR: remove the peer endpoint from config and read it exclusively from the running transport
            // TODO: Make config with negotiated peers from the get go
            let mut config = Config::from_parameters(&params, tunnel_mtu)
                .map_err(|e| CloseMsg::SetupError(Error::WireguardConfigError(e)))?;
            let mut daita = None;
            if let Some(negotiated_peers) = negotiated_peers {
                config = config.with_ephemeral_keys(
                    negotiated_peers.private_key,
                    negotiated_peers.ingress_psk,
                    negotiated_peers.exit_psk,
                );
                daita = negotiated_peers.daita;
            };

            // Opening the tunnel blocks.
            let (opened_tunnel, metadata) = {
                let config = config.clone();
                let bypass = Arc::clone(&bypass);
                tokio::task::spawn_blocking(move || {
                    let tunnel = Self::open_tunnel(
                        runtime,
                        &config,
                        daita,
                        obfuscation,
                        #[cfg(target_os = "windows")]
                        &resource_dir,
                        tun_provider,
                        bypass,
                        #[cfg(target_os = "windows")]
                        setup_done_tx,
                        userspace_wireguard,
                        log_path.as_deref(),
                    )?;
                    Ok::<_, Error>(tunnel)
                })
                .await
                .expect("Failed to join the task that opens the tunnel")
                .map_err(CloseMsg::SetupError)?
            };
            *tunnel.lock().await = Some(opened_tunnel);

            #[cfg(windows)]
            if !userspace_wireguard {
                Self::wait_for_device_setup(setup_done_rx).await?;
            }

            event_hook
                .on_event(TunnelEvent::InterfaceUp(
                    metadata.clone(),
                    talpid_types::net::AllowedTunnelTraffic::All,
                ))
                .await;

            // Add non-default routes before establishing the tunnel.
            #[cfg(target_os = "linux")]
            args.route_manager
                .create_routing_rules(config.enable_ipv6)
                .await
                .map_err(Error::SetupRoutingError)
                .map_err(CloseMsg::SetupError)?;

            let routes =
                Self::get_pre_tunnel_routes(&metadata.interface, &config, userspace_wireguard)
                    .chain(Self::get_endpoint_route(endpoint_addr))
                    .collect();

            args.route_manager
                .add_routes(routes)
                .await
                .map_err(Error::SetupRoutingError)
                .map_err(CloseMsg::SetupError)?;

            let mut connectivity_monitor = connectivity::Check::new(
                gateway,
                #[cfg(any(target_os = "macos", target_os = "linux"))]
                metadata.interface.clone(),
                args.retry_attempt,
                cancel_receiver,
            )
            .map_err(Error::ConnectivityMonitorError)
            .map_err(CloseMsg::SetupError)?;

            if detect_mtu {
                let config = config.clone();
                let iface_name = metadata.interface.clone();
                tokio::task::spawn(async move {
                    if config.daita {
                        // TODO: For now, we assume the MTU during the tunnel lifetime.
                        // We could instead poke maybenot whenever we detect changes to it.
                        log::warn!("MTU detection is not supported with DAITA. Skipping");
                        return;
                    }

                    // TODO: With a custom VPN, pings reach the outer gateway directly (bypassing
                    // the inner custom VPN tunnel), so the detected MTU only accounts for
                    // the outer encapsulation. Inner-routed traffic needs an extra wireguard
                    // layer of headroom. This must be accounted for before `custom-vpn` is
                    // enabled on platforms that use MTU detection.

                    if let Err(e) = mtu_detection::automatic_mtu_correction(
                        gateway,
                        iface_name,
                        config.mtu,
                        #[cfg(windows)]
                        config.ipv6_gateway.is_some(),
                    )
                    .await
                    {
                        log::error!(
                            "{}",
                            e.display_chain_with_msg(
                                "Failed to automatically adjust MTU based on dropped packets"
                            )
                        );
                    };
                });
            }

            let lock = tunnel.lock().await;
            let borrowed_tun = lock.as_ref().expect("The tunnel was dropped unexpectedly");
            match connectivity_monitor
                .establish_connectivity(borrowed_tun.as_ref())
                .await
            {
                Ok(true) => Ok(()),
                Ok(false) => {
                    log::warn!("Timeout while checking tunnel connection");
                    Err(CloseMsg::PingErr)
                }
                Err(error) => {
                    log::error!(
                        "{}",
                        error.display_chain_with_msg("Failed to check tunnel connection")
                    );
                    Err(CloseMsg::PingErr)
                }
            }?;
            drop(lock);

            // Add any default route(s) that may exist.
            args.route_manager
                .add_routes(
                    Self::get_post_tunnel_routes(&metadata.interface, &config, userspace_wireguard)
                        .collect(),
                )
                .await
                .map_err(Error::SetupRoutingError)
                .map_err(CloseMsg::SetupError)?;

            event_hook
                .on_event(TunnelEvent::Up {
                    metadata,
                    selected_endpoint: selected_obfuscation.obfuscation_endpoint(),
                })
                .await;

            if let Err(error) = connectivity::Monitor::init(connectivity_monitor)
                .run(Arc::downgrade(&tunnel))
                .await
            {
                log::error!(
                    "{}",
                    error.display_chain_with_msg("Connectivity monitor failed")
                );
            }

            Err::<!, CloseMsg>(CloseMsg::PingErr)
        };

        let close_sender = close_obfs_sender.clone();
        let monitor_handle = tokio::spawn(async move {
            let Err(close_msg) = tunnel_fut.await;
            let _ = close_sender.send(close_msg);
        });

        tokio::spawn(Self::handle_commands(
            args.command_rx,
            monitor_handle,
            close_obfs_sender,
            #[cfg(feature = "custom-vpn")]
            Arc::downgrade(&monitor.tunnel),
        ));

        Ok(monitor)
    }

    /// Starts a WireGuard tunnel with the given config
    ///
    /// This differs from [`start`] on other platforms in multiple ways. Here is a list of some
    /// notable differences:
    /// - No routes are configured on android. Android applies the routes of a new tunnel interface
    ///   asynchronously, so they are waited for before the connectivity check.
    /// - The tunnel device is opened before ephemeral peers are negotiated, since it keeps traffic
    ///   from leaking while connecting.
    #[cfg(target_os = "android")]
    pub fn start(
        params: &TunnelParameters,
        args: TunnelArgs<'_>,
        _log_path: Option<&Path>,
    ) -> Result<WireguardMonitor> {
        // TODO: previously, we didn't account for userspace multihop on android.
        // but it seems correct to do so.
        let userspace_multihop = true;

        // Nothing reads from the tunnel device until GotaTun is started, so traffic is held back in
        // it until ephemeral peers have been negotiated.
        let _mock_tun = args
            .tun_provider
            .lock()
            .unwrap()
            .ensure_tun()
            .map_err(|e| Error::TunnelError(TunnelError::SetupTunnelDevice(e)))?;

        let (close_obfs_sender, close_obfs_listener) = sync_mpsc::channel();

        let bypass = obfuscation::create_socket_bypass(
            #[cfg(target_os = "linux")]
            &config,
            args.tun_provider.clone(),
        );

        let (cancel_token, cancel_receiver) = connectivity::CancelToken::new();
        let mut connectivity_monitor = connectivity::Check::new(
            params.connection.ipv4_gateway,
            args.retry_attempt,
            cancel_receiver.clone(),
        )
        .map_err(Error::ConnectivityMonitorError)?;

        args.runtime
            .block_on(args.route_manager.clear_route_cache())
            .map_err(|e| TunnelError::FatalStartWireguardError(Box::new(e)))?;

        let route_manager = args.route_manager.clone();
        let tun_provider = Arc::clone(&args.tun_provider);

        let tunnel = Arc::new(AsyncMutex::new(None));
        #[cfg(feature = "custom-vpn")]
        let tunnel_weak = Arc::downgrade(&tunnel);

        let mut event_hook = args.event_hook;
        let monitor = WireguardMonitor {
            runtime: args.runtime.clone(),
            tunnel: Arc::clone(&tunnel),
            event_hook: event_hook.clone(),
            close_msg_receiver: close_obfs_listener,
            pinger_stop_sender: cancel_token,
        };

        let params = params.clone();
        let tunnel_fut = async move {
            let route_mtu = get_route_mtu(&params, &args.route_manager).await;

            let IngressConnection {
                obfuscation,
                selected_obfuscation,
                negotiated_peers,
            } = tokio::time::timeout(
                INGRESS_CONNECT_TIMEOUT,
                connect_to_ingress(&params, args.retry_attempt, route_mtu, &bypass),
            )
            .await
            .unwrap_or_else(|_| {
                log::warn!(
                    "Failed to connect to the ingress relay within {INGRESS_CONNECT_TIMEOUT:?}"
                );
                Err(CloseMsg::EphemeralPeerNegotiationTimeout)
            })?;

            let tunnel_mtu =
                calculate_tunnel_mtu(route_mtu, &params, userspace_multihop, &obfuscation);
            let mut config = Config::from_parameters(&params, tunnel_mtu)
                .map_err(|e| CloseMsg::SetupError(Error::WireguardConfigError(e)))?;
            let mut daita = None;
            if let Some(negotiated_peers) = negotiated_peers {
                config = config.with_ephemeral_keys(
                    negotiated_peers.private_key,
                    negotiated_peers.ingress_psk,
                    negotiated_peers.exit_psk,
                );
                daita = negotiated_peers.daita;
            };

            // Nothing reads from the tunnel device until GotaTun is started.
            let tun = gotatun::open_tun(&config, Arc::clone(&tun_provider))
                .map_err(CloseMsg::SetupError)?;
            let is_new_tun = tun.is_new();

            let gotatun = gotatun::start_gotatun(
                tun,
                &config,
                daita.as_ref(),
                obfuscation,
                Arc::clone(&bypass),
            )
            .await
            .map_err(CloseMsg::SetupError)?;
            let iface_name = gotatun.get_interface_name();
            *tunnel.lock().await = Some(Box::new(gotatun) as TunnelType);

            // If we just created a new interface android will tell us that the
            // tunnel is up (interface), before the routes are in place.
            // This means that traffic sent (e.g. from the connectivity_monitor) may go outside
            // the tunnel if sent too quickly. Here we await the android system to report that
            // the routes are up before proceeding and sending any data to avoid this leak.
            // Negotiating ephemeral peers happens on a protected socket (inside a temporary
            // WireGuard tunnel, using an userspace network stack), and thus does not require
            // routes to be up. We do it like this to avoid reading from the tun device,
            // so user traffic is held back in it while we are still setting up the tunnel.
            // Usually this negotiating is done after the routes have been updated, but it is
            // important to keep this check if the routes are slow or if the user has
            // disabled all functionality that uses ephemeral peer.
            if is_new_tun {
                let expected_routes = tun_provider.lock().unwrap().real_routes();
                route_manager
                    .wait_for_routes(expected_routes)
                    .await
                    // On some phones (e.g. OnePlus 6T running Android 11) the android system will
                    // sometimes not report the new routes. Instead of throwing an error after
                    // timing out we will continue as we can assume that the routes are up even
                    // though the android system has not reported it.
                    .or_else(|error| match error {
                        talpid_routing::Error::PlatformError(
                            talpid_routing::RoutesTimedOutError,
                        ) => {
                            log::warn!("Timed out while waiting for routes: {:?}", error);
                            Ok(())
                        }
                        _ => Err(CloseMsg::SetupError(Error::TunnelError(
                            TunnelError::RecoverableStartWireguardError(Box::new(
                                Error::SetupRoutingError(error),
                            )),
                        ))),
                    })?;
            }

            {
                let lock = tunnel.lock().await;
                let borrowed_tun = lock.as_ref().expect("The tunnel was dropped unexpectedly");
                match connectivity_monitor
                    .establish_connectivity(borrowed_tun.as_ref())
                    .await
                {
                    Ok(true) => Ok(()),
                    Ok(false) => {
                        log::warn!("Timeout while checking tunnel connection");
                        Err(CloseMsg::PingErr)
                    }
                    Err(error) => {
                        log::error!(
                            "{}",
                            error.display_chain_with_msg("Failed to check tunnel connection")
                        );
                        Err(CloseMsg::PingErr)
                    }
                }?;
            }

            let metadata = tunnel_metadata(iface_name, &config);
            event_hook
                .on_event(TunnelEvent::Up {
                    metadata,
                    selected_endpoint: selected_obfuscation.obfuscation_endpoint(),
                })
                .await;

            if let Err(error) = connectivity::Monitor::init(connectivity_monitor)
                .run(Arc::downgrade(&tunnel))
                .await
            {
                log::error!(
                    "{}",
                    error.display_chain_with_msg("Connectivity monitor failed")
                );
            }

            Err::<!, CloseMsg>(CloseMsg::PingErr)
        };

        let close_sender = close_obfs_sender.clone();
        let monitor_handle = tokio::spawn(async move {
            let Err(close_msg) = tunnel_fut.await;
            let _ = close_sender.send(close_msg);
        });

        tokio::spawn(Self::handle_commands(
            args.command_rx,
            monitor_handle,
            close_obfs_sender,
            #[cfg(feature = "custom-vpn")]
            tunnel_weak,
        ));

        Ok(monitor)
    }

    async fn handle_commands(
        mut rx: UnboundedReceiver<TunnelMonitorCommand>,
        monitor_handle: JoinHandle<()>,
        close_obfs_sender: Sender<CloseMsg>,
        #[cfg(feature = "custom-vpn")] tunnel_weak: Weak<Mutex<Option<TunnelType>>>,
    ) {
        while let Ok(command) = rx.recv().await {
            match command {
                TunnelMonitorCommand::Close => {
                    monitor_handle.abort();
                    let _ = close_obfs_sender.send(CloseMsg::Stop);
                }
                #[cfg(feature = "custom-vpn")]
                TunnelMonitorCommand::CustomVpnStats(tx) => {
                    if let Some(stats) = custom_vpn_stats::get_stats(tunnel_weak.clone()).await {
                        let _ = tx.send(stats);
                    }
                }
            }
        }
    }

    /// Wait for the tunnel device to be configured, including its IP addresses, by
    /// [`wireguard_nt`].
    #[cfg(windows)]
    async fn wait_for_device_setup(
        mut setup_done_rx: mpsc::Receiver<std::result::Result<(), BoxedError>>,
    ) -> std::result::Result<(), CloseMsg> {
        use futures::StreamExt;

        setup_done_rx
            .next()
            .await
            .ok_or_else(|| {
                // Tunnel was shut down early
                CloseMsg::SetupError(Error::IpInterfacesError)
            })?
            .inspect_err(|error| {
                log::error!(
                    "{}",
                    error.display_chain_with_msg("Failed to configure tunnel interface")
                );
            })
            .map_err(|_| CloseMsg::SetupError(Error::IpInterfacesError))?;

        Ok(())
    }

    #[cfg(target_os = "windows")]
    #[expect(clippy::too_many_arguments)]
    fn open_tunnel(
        runtime: tokio::runtime::Handle,
        config: &Config,
        daita: Option<talpid_tunnel_config_client::DaitaSettings>,
        obfuscation: obfuscation::RunningObfuscation,
        resource_dir: &Path,
        tun_provider: Arc<std::sync::Mutex<tun_provider::TunProvider>>,
        bypass: Arc<dyn SocketBypass>,
        setup_done_tx: mpsc::Sender<std::result::Result<(), BoxedError>>,
        userspace_wireguard: bool,
        _log_path: Option<&Path>,
    ) -> Result<(TunnelType, TunnelMetadata)> {
        log::debug!("Tunnel MTU: {}", config.mtu);

        let tunnel = if userspace_wireguard {
            log::debug!("Using userspace WireGuard implementation");
            runtime
                .block_on(gotatun::open_gotatun_tunnel(
                    config,
                    daita.as_ref(),
                    obfuscation,
                    tun_provider,
                    bypass,
                ))
                .map(Box::new)?
        } else {
            log::debug!("Using kernel WireGuard implementation");
            // The wintun adapter is kept alive between connections, and it holds the very
            // addresses that this tunnel is about to configure. A wireguard-nt adapter releases
            // them when it is parked, so there is nothing to do in the other direction.
            tun_provider.lock().unwrap().release_addresses();

            wireguard_nt::WgNtTunnel::start_tunnel(config, _log_path, resource_dir, setup_done_tx)
                .map(|tun| Box::new(tun) as Box<dyn Tunnel + 'static>)
                .map_err(Error::TunnelError)?
        };
        let metadata = tunnel_metadata(tunnel.get_interface_name(), config);
        Ok((tunnel, metadata))
    }

    #[cfg(target_os = "macos")]
    #[expect(clippy::too_many_arguments)]
    fn open_tunnel(
        runtime: tokio::runtime::Handle,
        config: &Config,
        daita: Option<talpid_tunnel_config_client::DaitaSettings>,
        obfuscation: obfuscation::RunningObfuscation,
        tun_provider: Arc<std::sync::Mutex<tun_provider::TunProvider>>,
        bypass: Arc<dyn SocketBypass>,
        _userspace_wireguard: bool,
        _log_path: Option<&Path>,
    ) -> Result<(TunnelType, TunnelMetadata)> {
        log::debug!("Tunnel MTU: {}", config.mtu);
        log::debug!("Using userspace WireGuard implementation");
        let tunnel = runtime
            .block_on(gotatun::open_gotatun_tunnel(
                config,
                daita.as_ref(),
                obfuscation,
                tun_provider,
                bypass,
            ))
            .map(Box::new)?;
        let metadata = tunnel_metadata(tunnel.get_interface_name(), config);
        Ok((tunnel, metadata))
    }

    #[cfg(target_os = "linux")]
    #[expect(clippy::too_many_arguments)]
    fn open_tunnel(
        runtime: tokio::runtime::Handle,
        config: &Config,
        daita: Option<talpid_tunnel_config_client::DaitaSettings>,
        obfuscation: obfuscation::RunningObfuscation,
        tun_provider: Arc<std::sync::Mutex<tun_provider::TunProvider>>,
        bypass: Arc<dyn SocketBypass>,
        userspace_wireguard: bool,
        _log_path: Option<&Path>,
    ) -> Result<(TunnelType, TunnelMetadata)> {
        log::debug!("Tunnel MTU: {}", config.mtu);
        let gotatun = || {
            runtime.block_on(gotatun::open_gotatun_tunnel(
                config,
                daita.as_ref(),
                obfuscation,
                tun_provider,
                bypass,
            ))
        };
        let metadata = |tunnel: &TunnelType| tunnel_metadata(tunnel.get_interface_name(), config);
        let tunnel: TunnelType = match userspace_wireguard {
            // GotaTun is the WireGuard implementation.
            true => gotatun().map(Box::new)?,
            // Try to use kernel WireGuard via the Netlink API. Fall back on userspace
            // implementation.
            false => {
                log::debug!("Using kernel WireGuard implementation through netlink");
                match wireguard_kernel::NetlinkTunnel::new(runtime.clone(), config) {
                    Ok(tunnel) => Box::new(tunnel),
                    Err(err) => {
                        log::warn!(
                            "Failed to initialize kernel WireGuard tunnel, falling back to userspace WireGuard implementation:\n{}",
                            err.display_chain()
                        );
                        gotatun().map(Box::new)?
                    }
                }
            }
        };
        let mut metadata = metadata(&tunnel);
        match runtime.block_on(will_nm_manage_dns()).then(|| {
            runtime.block_on(nm_tunnel::NetworkManagerDevice::dns(
                config,
                "mullvad-dns".to_string(),
            ))
        }) {
            // NetworkManager should manage a device (where routes + DNS may be configured).
            Some(Ok(device)) => {
                metadata.dummy_dns = Some(device.interface_name().to_string());
                let tunnel = Box::new((device, tunnel));
                Ok((tunnel, metadata))
            }
            Some(Err(err)) => {
                log::warn!(
                    "{}",
                    err.display_chain_with_msg("Failed to start a tunnel with NetworkManager")
                );
                Ok((tunnel, metadata))
            }
            None => Ok((tunnel, metadata)),
        }
    }

    /// Blocks the current thread until tunnel disconnects
    pub fn wait(mut self) -> Result<()> {
        let wait_result = {
            let result = self.close_msg_receiver.recv();
            log::debug!("Tunnel was closed: {:#?}", result);
            match result {
                Ok(CloseMsg::EphemeralPeerNegotiationTimeout) | Ok(CloseMsg::PingErr) => {
                    Err(Error::TimeoutError)
                }
                Ok(CloseMsg::Stop) => Ok(()),
                Ok(CloseMsg::SetupError(error)) => Err(error),
                Err(_) => Ok(()),
            }
        };

        self.pinger_stop_sender.close();

        self.runtime.block_on(async {
            self.event_hook.on_event(TunnelEvent::Down).await;
            if let Some(tunnel) = self.tunnel.lock().await.as_ref() {
                log_daita_overhead(tunnel).await;
            };
        });

        self.stop_tunnel();

        wait_result
    }

    /// Tear down the tunnel.
    ///
    /// NOTE: will panic if called from within a tokio runtime.
    fn stop_tunnel(&mut self) {
        match self.tunnel.blocking_lock().take() {
            Some(tunnel) => {
                if let Err(e) = tunnel.stop() {
                    log::error!("{}", e.display_chain_with_msg("Failed to stop tunnel"));
                }
            }
            None => {
                log::debug!("Tunnel already stopped");
            }
        }
    }

    /// Returns the route to the peer endpoint (through the physical interface), if one is needed.
    #[cfg_attr(target_os = "linux", expect(unused_variables))]
    #[cfg(not(target_os = "android"))]
    fn get_endpoint_route(endpoint: IpAddr) -> Option<RequiredRoute> {
        cfg_select! {
            // No need due to policy based routing.
            target_os = "linux" => None,
            not(target_os = "linux") => Some(RequiredRoute::new(
                ipnetwork::IpNetwork::from(endpoint),
                talpid_routing::NetNode::DefaultNode,
            )),
        }
    }

    #[cfg_attr(not(target_os = "windows"), expect(unused_variables))]
    #[cfg(not(target_os = "android"))]
    fn get_tunnel_nodes(
        iface_name: &str,
        config: &Config,
    ) -> (talpid_routing::Node, talpid_routing::Node) {
        #[cfg(windows)]
        {
            let v4 = talpid_routing::Node::new(config.ipv4_gateway.into(), iface_name.to_string());
            let v6 = if let Some(ipv6_gateway) = config.ipv6_gateway.as_ref() {
                talpid_routing::Node::new((*ipv6_gateway).into(), iface_name.to_string())
            } else {
                talpid_routing::Node::device(iface_name.to_string())
            };
            (v4, v6)
        }

        #[cfg(not(windows))]
        {
            let node = talpid_routing::Node::device(iface_name.to_string());
            (node.clone(), node)
        }
    }

    /// Return routes for all allowed IPs, as well as the gateway, except 0.0.0.0/0.
    #[cfg(not(target_os = "android"))]
    fn get_pre_tunnel_routes<'a>(
        iface_name: &str,
        config: &'a Config,
        #[cfg_attr(
            not(any(target_os = "linux", target_os = "macos")),
            expect(unused_variables)
        )]
        userspace_wireguard: bool,
    ) -> impl Iterator<Item = RequiredRoute> + 'a {
        // e.g. utun4
        let gateway_node = talpid_routing::Node::device(iface_name.to_string());

        // e.g. route to 10.64.0.1 through utun4
        let gateway_routes = std::iter::once(RequiredRoute::new(
            ipnetwork::Ipv4Network::from(config.ipv4_gateway).into(),
            gateway_node.clone(),
        ))
        // same but ipv6
        .chain(config.ipv6_gateway.map(|gateway| {
            RequiredRoute::new(ipnetwork::Ipv6Network::from(gateway).into(), gateway_node)
        }));

        // e.g. utun4 and utun4
        let (node_v4, node_v6) = Self::get_tunnel_nodes(iface_name, config);

        #[cfg(any(target_os = "linux", target_os = "macos"))]
        let gateway_routes = gateway_routes.map(move |route| {
            Self::apply_route_mtu_for_multihop(route, config, userspace_wireguard)
        });

        gateway_routes.chain(
            config
                .get_tunnel_destinations()
                .filter(|allowed_ip| allowed_ip.prefix() != 0)
                .map(move |allowed_ip| {
                    if allowed_ip.is_ipv4() {
                        RequiredRoute::new(allowed_ip, node_v4.clone())
                    } else {
                        RequiredRoute::new(allowed_ip, node_v6.clone())
                    }
                }),
        )
    }

    /// Return any 0.0.0.0/0 routes specified by the allowed IPs.
    #[cfg(not(target_os = "android"))]
    fn get_post_tunnel_routes<'a>(
        iface_name: &str,
        config: &'a Config,
        #[cfg_attr(
            not(any(target_os = "linux", target_os = "macos")),
            expect(unused_variables)
        )]
        userspace_wireguard: bool,
    ) -> impl Iterator<Item = RequiredRoute> + 'a {
        let (node_v4, node_v6) = Self::get_tunnel_nodes(iface_name, config);
        let iter = config
            .get_tunnel_destinations()
            .filter(|allowed_ip| allowed_ip.prefix() == 0)
            .map(move |allowed_ip| {
                if allowed_ip.is_ipv4() {
                    RequiredRoute::new(allowed_ip, node_v4.clone())
                } else {
                    RequiredRoute::new(allowed_ip, node_v6.clone())
                }
            });
        #[cfg(not(any(target_os = "linux", target_os = "macos")))]
        return iter;

        #[cfg(target_os = "linux")]
        return iter
            .map(|route| route.use_main_table(false))
            .map(move |route| {
                Self::apply_route_mtu_for_multihop(route, config, userspace_wireguard)
            });

        #[cfg(target_os = "macos")]
        iter.map(move |route| {
            Self::apply_route_mtu_for_multihop(route, config, userspace_wireguard)
        })
    }

    #[cfg(any(target_os = "linux", target_os = "macos"))]
    fn apply_route_mtu_for_multihop(
        route: RequiredRoute,
        config: &Config,
        userspace_wireguard: bool,
    ) -> RequiredRoute {
        // TODO: surely this applies to all kinds of userspace multihop, not just gotatun?
        // For userspace multihop, per-route MTU is unnecessary. Packets are not sent back to
        // the tunnel interface, so we're not constrained by its MTU.
        let using_gotatun = userspace_wireguard;

        if !config.is_multihop() || using_gotatun {
            route
        } else {
            // FIXME: this presumably refers to the fact that wireguard can pad data packet
            //        payload lengths to a multiple of 16 bytes, but that number must not
            //        according to wg spec, exceed the MTU anyway, so why do we subtract 15 here?
            //
            // Set route MTU by subtracting the WireGuard overhead from the tunnel MTU. Plus
            // some margin to make room for padding bytes.
            const PADDING_BYTES_MARGIN: u16 = 15;
            let mtu = config.mtu - wireguard_overhead(route.prefix.ip()) - PADDING_BYTES_MARGIN;

            route.with_mtu(mtu)
        }
    }
}

// TODO: Should `TunnelMetadata` be constructed by each Tunnel implementation instead?
fn tunnel_metadata(interface_name: String, config: &Config) -> TunnelMetadata {
    TunnelMetadata {
        interface: interface_name,
        ips: config.tunnel.addresses.clone(),
        ipv4_gateway: config.ipv4_gateway,
        ipv6_gateway: config.ipv6_gateway,
        #[cfg(target_os = "linux")]
        dummy_dns: None,
    }
}

/// How the tunnel reaches the ingress relay, as established by [`connect_to_ingress`].
struct IngressConnection {
    /// The obfuscation to reach the ingress relay through, or None for a direct connection.
    obfuscation: obfuscation::RunningObfuscation,
    /// The endpoint that the multiplexer selected.
    selected_obfuscation: Transport,
    /// The ephemeral peers negotiated, if any.
    negotiated_peers: Option<talpid_tunnel_config_client::negotiation::NegotiatedPeers>,
}

/// Establish a way to reach the ingress relay, and then negotiate ephemeral peers through it.
///
/// Sequence:
/// 1. Multiplexer discovers a working transport through a WireGuard session with the ingress relay
///    (i.e. the first obfuscation method that manages to establish a WireGuard session/handshake).
///    The returned config uses only that transport.
/// 2. Ephemeral peers are negotiated with the same session. The returned config uses the ephemeral
///    keys (if the ephemeral peer exchange happens).
async fn connect_to_ingress(
    params: &TunnelParameters,
    retry_attempt: u32,
    route_mtu: u16, // Only used for QUIC?
    bypass: &Arc<dyn SocketBypass>,
) -> std::result::Result<IngressConnection, CloseMsg> {
    let negotiation_config = ephemeral::negotiation_config(params, retry_attempt)?;
    let settings = obfuscation::settings_from_config(
        params.connection.tunnel.private_key.public_key(),
        params.connection.peer.public_key.clone(),
        &params.obfuscation,
        route_mtu,
    );
    let negotiables = Negotiables {
        post_quantum: params.options.quantum_resistant,
        daita: params.options.daita,
    };

    let (mut obfuscation, selected_obfuscation, session) = match settings.transports() {
        // Plain WireGuard without obfuscation, don't invoke multiplexer
        [direct @ Transport::Direct(addr)] => {
            (RunningObfuscation::Plain(*addr), direct.clone(), None)
        }
        // A single obfuscation method, don't invoke multiplexer
        [obfuscated @ Transport::Obfuscated(settings)] => {
            let obfuscation = obfuscation::create_single(settings, Arc::clone(bypass))
                .await
                .map_err(CloseMsg::SetupError)?;
            (obfuscation, obfuscated.clone(), None)
        }
        // Multiplex over multiple transports. Note: is guaranteed to be two or more as transports is a `Vec1`
        transports => {
            let (selected_obf, session) = obfuscation::run_multiplexer(
                &negotiation_config,
                retry_attempt,
                transports.to_vec(),
                settings.client_public_key().clone(),
                bypass,
            )
            .await?;
            let obf_config = selected_obf.config.clone();
            let obfuscation = obfuscation::commit_to(selected_obf);
            (obfuscation, obf_config, Some(session))
        }
    };

    let negotiated_peers = if negotiables.should_negotiate() {
        let session = match session {
            Some(session) => session,
            // No obfuscation: Establish session to ingress relay.
            None => {
                ephemeral::open_ingress_session(&negotiation_config, obfuscation.clone(), bypass)
                    .await?
            }
        };
        let negotiated_peers = ephemeral::negotiate_ephemeral_peers(
            negotiables,
            &negotiation_config,
            retry_attempt,
            session,
            obfuscation.clone(),
            bypass,
        )
        .await?;
        obfuscation = obfuscation.with_client_public_key(negotiated_peers.private_key.public_key());

        Some(negotiated_peers)
    } else {
        if let Some(session) = session {
            session.stop().await;
        }
        None
    };

    Ok(IngressConnection {
        obfuscation,
        selected_obfuscation,
        negotiated_peers,
    })
}

async fn log_daita_overhead(tunnel: &TunnelType) {
    let Ok(tunnel_stats) = tunnel.get_tunnel_stats().await else {
        return;
    };

    // Convert bytes to MiB
    let bytes_to_mib = |bytes: u64| bytes / 1024 / 1024;

    if let Some(stats) = tunnel_stats.values().find(|stats| stats.daita.is_some()) {
        let daita = stats.daita.as_ref().unwrap();
        let total_out = bytes_to_mib(stats.tx_bytes);
        let total_in = bytes_to_mib(stats.rx_bytes);
        let padding_packet_out = bytes_to_mib(daita.tx_decoy_packet_bytes);
        let padding_packet_in = bytes_to_mib(daita.rx_decoy_packet_bytes);
        let constant_size_padding_out = bytes_to_mib(daita.tx_padding_bytes);
        let constant_size_padding_in = bytes_to_mib(daita.rx_padding_bytes);

        log::info!("DAITA overhead stats:
Outgoing: {total_out} MiB total, {padding_packet_out} MiB padding packets, {constant_size_padding_out} MiB constant size padding
Incoming: {total_in} MiB total, {padding_packet_in} MiB padding packets, {constant_size_padding_in} MiB constant size padding");
    }
}

#[derive(Debug)]
enum CloseMsg {
    Stop,
    EphemeralPeerNegotiationTimeout,
    PingErr,
    SetupError(Error),
}

#[async_trait::async_trait]
pub(crate) trait Tunnel: Send + Sync {
    fn get_interface_name(&self) -> String;
    fn stop(self: Box<Self>) -> std::result::Result<(), TunnelError>;
    async fn get_tunnel_stats(&self) -> std::result::Result<stats::StatsMap, TunnelError>;
    #[cfg(feature = "custom-vpn")]
    async fn get_custom_vpn_stats(&self) -> std::result::Result<stats::Stats, TunnelError> {
        Ok(stats::Stats::default())
    }
}

/// Errors to be returned from WireGuard implementations, namely implementers of the Tunnel trait
#[derive(thiserror::Error, Debug)]
pub enum TunnelError {
    /// A recoverable error occurred while starting the wireguard tunnel
    ///
    /// This is an error returned by the implementation that indicates that trying to establish the
    /// tunnel again should work normally. The error encountered is known to be sporadic.
    #[error("Recoverable error while starting wireguard tunnel")]
    RecoverableStartWireguardError(#[source] Box<dyn std::error::Error + Send>),

    /// An unrecoverable error occurred while starting the wireguard tunnel
    ///
    /// This is an error returned by the implementation that indicates that trying to establish the
    /// tunnel again will likely fail with the same error. An error was encountered during tunnel
    /// configuration which can't be dealt with gracefully.
    #[error("Failed to start wireguard tunnel")]
    FatalStartWireguardError(#[source] Box<dyn std::error::Error + Send + Sync>),

    /// Failed to tear down wireguard tunnel.
    #[error("Failed to tear down wireguard tunnel")]
    StopWireguardError(#[source] Box<dyn std::error::Error + Send>),

    /// Error whilst trying to parse the WireGuard config to read the stats
    #[error("Reading tunnel stats failed")]
    StatsError(#[source] BoxedError),

    /// Error whilst trying to retrieve config of a WireGuard tunnel
    #[error("Failed to get config of WireGuard tunnel")]
    GetConfigError,

    /// Failed to duplicate tunnel file descriptor for wireguard-go
    #[cfg(any(target_os = "linux", target_os = "macos", target_os = "android"))]
    #[error("Failed to duplicate tunnel file descriptor for wireguard-go")]
    FdDuplicationError(#[source] nix::Error),

    /// Failed to set up a tunnel device
    #[error("Failed to setup a tunnel device")]
    SetupTunnelDevice(#[source] tun_provider::Error),

    /// Failed to setup a tunnel device.
    #[cfg(windows)]
    #[error("Failed to config IP interfaces on tunnel device")]
    SetupIpInterfaces(#[source] io::Error),

    /// Failed to configure Wireguard sockets to bypass the tunnel.
    #[cfg(target_os = "android")]
    #[error("Failed to configure Wireguard sockets to bypass the tunnel")]
    BypassError(#[source] tun_provider::Error),

    /// Invalid tunnel interface name.
    #[error("Invalid tunnel interface name")]
    InterfaceNameError(#[source] std::ffi::NulError),

    /// Failed to convert adapter alias to UTF-8.
    #[cfg(target_os = "windows")]
    #[error("Failed to convert adapter alias")]
    InvalidAlias,

    /// Failure to set up logging
    #[cfg(windows)]
    #[error("Failed to set up logging")]
    LoggingError(#[source] logging::Error),

    /// Failed to start DAITA
    #[error("Failed to start DAITA")]
    StartDaita(#[source] Box<dyn std::error::Error + Send>),

    /// GotaTun device error
    #[error("GotaTun: {0:?}")]
    GotaTunDevice(::gotatun::device::Error),

    /// The custom VPN cannot be set up with the given configuration
    #[cfg(feature = "custom-vpn")]
    #[error("Invalid custom VPN configuration: {0}")]
    InvalidCustomVpnConfig(&'static str),

    /// NetworkManager error
    #[cfg(target_os = "linux")]
    #[error("NetworkManager: {0:?}")]
    NetworkManager(#[from] nm_tunnel::Error),
}

#[cfg(target_os = "linux")]
async fn will_nm_manage_dns() -> bool {
    use talpid_dbus::network_manager::NetworkManagerConnection;

    if talpid_dbus::systemd_resolved::SystemdResolved::new()
        .await
        .is_ok()
    {
        return false;
    }

    let Ok(nm) = NetworkManagerConnection::new().await else {
        return false;
    };
    nm.ensure_can_be_used_to_manage_dns().await.is_ok()
}

// Set the MTU to the lowest possible whilst still allowing for IPv6 to help with wireless
// carriers that do a lot of encapsulation.
const DEFAULT_MTU: u16 = if cfg!(target_os = "android") {
    1280
} else {
    1380
};

/// Get the link-MTU of the route to the (entry) peer.
#[cfg(any(target_os = "linux", target_os = "windows"))]
async fn get_route_mtu(
    params: &TunnelParameters,
    route_manager: &talpid_routing::RouteManagerHandle,
) -> u16 {
    // NOTE: The IP chosen here is not really important, it's only used to find the physical
    // interface that the route to the peer goes through. This interface should be the same for
    // every IP in the multiplexer, so the MTU should be appropriate for all of them.
    route_manager
        .get_mtu_for_route(params.connection.peer.endpoint.ip())
        .await
        .unwrap_or(DEFAULT_MTU)
}

/// Get MTU based on the physical interface route
#[cfg(any(target_os = "macos", target_os = "android"))]
#[expect(clippy::unused_async, unused_variables)]
async fn get_route_mtu(
    params: &TunnelParameters,
    route_manager: &talpid_routing::RouteManagerHandle,
) -> u16 {
    DEFAULT_MTU
}

/// Calculate what the MTU on the tunnel link should be.
fn calculate_tunnel_mtu(
    link_mtu_for_peer: u16,
    params: &TunnelParameters,
    userspace_multihop: bool,
    running_transport: &RunningObfuscation,
) -> u16 {
    if let Some(mtu) = params.options.mtu {
        return mtu;
    }

    let entry_overhead = running_transport.packet_overhead() + WIREGUARD_HEADER_SIZE;

    let mut overhead = entry_overhead;

    // only reduce tunnel_mtu for *userspace* multihop.
    // For kernel-multihop, traffic to the exit peer is routed back through the tunnel link,
    // so the MTU on that link must be larger to account for multihop overhead
    if userspace_multihop && let Some(exit_peer) = &params.connection.exit_peer {
        overhead += wireguard_overhead(exit_peer.endpoint.ip());
    }

    #[cfg(feature = "custom-vpn")]
    if let Some(custom) = &params.custom_vpn {
        overhead += custom
            .peers
            .iter()
            .map(|peer| wireguard_overhead(peer.endpoint.ip()))
            .max()
            .unwrap_or(0);
    }

    clamp_tunnel_mtu(params, link_mtu_for_peer.saturating_sub(overhead))
}

/// Clamp WireGuard tunnel MTU to reasonable values
fn clamp_tunnel_mtu(params: &TunnelParameters, mtu: u16) -> u16 {
    use talpid_tunnel::{MIN_IPV4_MTU, MIN_IPV6_MTU};

    let min_mtu = match params.generic_options.enable_ipv6 {
        false => MIN_IPV4_MTU,
        true => MIN_IPV6_MTU,
    };

    // Some users experience fragmentation issues even when we take the interface MTU and
    // subtract the header sizes. This is likely due to some program that they use which does
    // not change the interface MTU but adds its own header onto the outgoing packets. For this
    // reason we subtract some extra bytes from our MTU in order to give other programs some
    // safety margin.
    const MTU_SAFETY_MARGIN: u16 = 60;

    // The largest peer MTU that we allow
    // TODO: userspace multihop?
    let max_peer_mtu: u16 =
        1500 - MTU_SAFETY_MARGIN - wireguard_overhead(params.connection.peer.endpoint.ip()); // TODO: The IP family must be based on the selected transport.

    mtu.clamp(min_mtu, max_peer_mtu)
}

/// Calculates WireGuard per-packet overhead
const fn wireguard_overhead(ip_version: IpAddr) -> u16 {
    ip_udp_overhead(ip_version) + WIREGUARD_HEADER_SIZE
}
