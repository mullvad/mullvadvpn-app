//! This module implements a tunnel capable of redirecting traffic through one of two interfaces,
//! either the default interface or a VPN tunnel interface.

use super::{
    bindings::{PTH_FLAG_DIR_OUT, pktap_header},
    bpf,
    default::DefaultInterface,
    pending::Pending,
    process::{ExclusionStatus, ProcessStates},
};
use futures::{FutureExt, Stream, StreamExt};
use libc::{AF_INET, AF_INET6};
use nix::net::if_::if_nametoindex;
use pcap::PacketCodec;
use pnet_packet::{
    MutablePacket, Packet,
    ethernet::{EtherTypes, MutableEthernetPacket},
    ip::IpNextHeaderProtocols,
    ipv4::MutableIpv4Packet,
    ipv6::MutableIpv6Packet,
    tcp::MutableTcpPacket,
    udp::MutableUdpPacket,
};
use std::{
    ffi::c_uint,
    io::{self, Write},
    net::{IpAddr, Ipv4Addr, Ipv6Addr},
    time::{Duration, Instant},
};
use talpid_routing::RouteManagerHandle;
use talpid_types::net::{ALLOWED_LAN_MULTICAST_NETS, ALLOWED_LAN_NETS};
use tokio::{
    io::{AsyncReadExt, AsyncWriteExt},
    sync::broadcast,
};
use tun::AbstractDevice;

/// IP address used by the ST utun
const ST_IFACE_IPV4: Ipv4Addr = Ipv4Addr::new(10, 123, 123, 123);
const ST_IFACE_IPV6: Ipv6Addr = Ipv6Addr::new(0xfd, 0x12, 0x12, 0x12, 0xfe, 0xfe, 0xfe, 0xfe);

const DEFAULT_BUFFER_SIZE: c_uint = 16 * 1024 * 1024;
pub(super) const PENDING_TIMEOUT: Duration = Duration::from_millis(500);

/// Errors related to split tunneling.
#[derive(thiserror::Error, Debug)]
pub enum Error {
    /// Failed to create split tunnel utun
    #[error("Failed to create split tunnel interface")]
    CreateSplitTunnelInterface(#[source] tun::Error),
    /// Failed to get the name of the split tunnel utun
    #[error("Failed to get split tunnel interface name")]
    GetSplitTunnelInterfaceName(#[source] tun::Error),
    /// Failed to set IPv6 address on tunnel interface
    #[error("Failed to set IPv6 address on tunnel interface")]
    AddIpv6Address(#[source] io::Error),
    /// Failed to begin capture on split tunnel utun
    #[error("Failed to begin capture on split tunnel utun")]
    CaptureSplitTunnelDevice(#[source] pcap::Error),
    /// Failed to enable nonblocking I/O
    #[error("Failed to enable nonblocking I/O")]
    EnableNonblock(#[source] pcap::Error),
    /// pcap_create failed
    #[error("pcap_create failed: {}", _0)]
    CreatePcap(#[source] pcap::Error),
    /// Failed to create packet stream
    #[error("Failed to create packet stream")]
    CreateStream(#[source] pcap::Error),
    /// Failed to get next packet
    #[error("Failed to get next packet")]
    GetNextPacket(#[source] pcap::Error),
    /// Failed to create BPF device for default interface
    #[error("Failed to create BPF device for default interface")]
    CreateDefaultBpf(#[source] bpf::Error),
    /// Failed to configure BPF device for default interface
    #[error("Failed to configure BPF device for default interface")]
    ConfigDefaultBpf(#[source] bpf::Error),
    /// Failed to create BPF device for VPN tunnel
    #[error("Failed to create BPF device for VPN tunnel")]
    CreateVpnBpf(#[source] bpf::Error),
    /// Failed to configure BPF device for VPN
    #[error("Failed to configure BPF device for VPN tunnel")]
    ConfigVpnBpf(#[source] bpf::Error),
    /// Failed to stop tunnel redirection
    #[error("Failed to stop tunnel redirection")]
    StopRedirect,
    /// Failed to receive next pktap packet
    #[error("Failed to receive next pktap packet")]
    PktapStreamStopped,
}

/// Routing decision made for an outbound packet
#[derive(Debug, Clone, Copy)]
pub enum RoutingDecision {
    /// Send outgoing packets through the default interface
    DefaultInterface,
    /// Send outgoing packets through the VPN tunnel
    VpnTunnel,
    /// Drop the packet
    Drop,
}

/// VPN tunnel interface details
#[derive(Debug, Clone)]
pub struct VpnInterface {
    /// VPN tunnel interface name
    pub name: String,
    /// VPN tunnel IPv4 address
    pub v4_address: Option<Ipv4Addr>,
    /// VPN tunnel IPv6 address
    pub v6_address: Option<Ipv6Addr>,
}

pub struct SplitTunnelHandle {
    /// Name of the split tunneling utun interface (which receives traffic to redirect)
    tun_name: String,
    /// A sender that gracefully stops the other tasks (`ingress_task`, and `egress_task`)
    abort_tx: broadcast::Sender<()>,
    /// Task that handles incoming packets. On completion, it returns a handle for the ST utun
    ingress_task: tokio::task::JoinHandle<tun::AsyncDevice>,
    /// Task that handles outgoing packets. On completion, it returns a handle for the pktap, as
    /// well as the function used to classify packets
    egress_task: tokio::task::JoinHandle<Result<EgressResult, Error>>,
    /// Task that synchronizes the ST tunnel MTU with the VPN tunnel MTU
    mtu_listener: Option<tokio::task::JoinHandle<()>>,
    route_manager: RouteManagerHandle,
}

impl SplitTunnelHandle {
    pub async fn shutdown(mut self) -> Result<(), Error> {
        log::debug!("Shutting down split tunnel");
        self.abort_mtu_listener().await;
        let _ = self.abort_tx.send(());
        let _ = self.ingress_task.await.map_err(|_| Error::StopRedirect)?;
        let _ = self.egress_task.await.map_err(|_| Error::StopRedirect)??;
        Ok(())
    }

    /// Return split tunnel interface name
    pub fn name(&self) -> &str {
        &self.tun_name
    }

    pub async fn set_interfaces(
        mut self,
        default_interface: DefaultInterface,
        vpn_interface: Option<VpnInterface>,
    ) -> Result<Self, Error> {
        let _ = self.abort_tx.send(());

        self.abort_mtu_listener().await;

        let st_utun = self.ingress_task.await.map_err(|_| Error::StopRedirect)?;

        let egress_completion = self.egress_task.await.map_err(|_| Error::StopRedirect)??;

        redirect_packets_for_pktap_stream(
            st_utun,
            egress_completion.pktap_stream,
            default_interface,
            vpn_interface,
            self.route_manager,
            egress_completion.classify,
        )
    }

    async fn abort_mtu_listener(&mut self) {
        if let Some(mtu_listener) = self.mtu_listener.take() {
            mtu_listener.abort();
            let _ = mtu_listener.await;
        }
    }
}

/// Create split tunnel device and handle all packets using `classify`. Handle any changes to the
/// default interface or gateway.
///
/// # Note
///
/// `classify` receives an Ethernet frame. The Ethernet header is not valid at this point, however.
/// Only the IP header and payload are.
pub async fn create_split_tunnel(
    default_interface: DefaultInterface,
    vpn_interface: Option<VpnInterface>,
    route_manager: RouteManagerHandle,
    classify: ClassifyFn,
) -> Result<SplitTunnelHandle, Error> {
    let tun_device = create_utun().await?;
    redirect_packets(
        tun_device,
        default_interface,
        vpn_interface,
        route_manager,
        classify,
    )
}

/// Create a utun device for split tunneling, and configure its IP addresses.
async fn create_utun() -> Result<tun::AsyncDevice, Error> {
    let mut tun_config = tun::configure();
    tun_config.address(ST_IFACE_IPV4).up();
    let tun_device =
        tun::create_as_async(&tun_config).map_err(Error::CreateSplitTunnelInterface)?;
    let tun_name = utun_name(&tun_device)?;
    add_ipv6_address(&tun_name, ST_IFACE_IPV6).await?;
    Ok(tun_device)
}

fn utun_name(tun_device: &tun::AsyncDevice) -> Result<String, Error> {
    tun_device
        .tun_name()
        .map_err(Error::GetSplitTunnelInterfaceName)
}

/// Set the given IPv6 address `addr` as an IP address for the interface `iface`.
async fn add_ipv6_address(iface: &str, addr: Ipv6Addr) -> Result<(), Error> {
    let output = tokio::process::Command::new("ifconfig")
        .args([iface, "inet6", &addr.to_string(), "alias"])
        .output()
        .await
        .map_err(Error::AddIpv6Address)?;
    if !output.status.success() {
        return Err(Error::AddIpv6Address(io::Error::other("ifconfig failed")));
    }
    Ok(())
}

type PktapStream = std::pin::Pin<Box<dyn Stream<Item = Result<PktapPacket, Error>> + Send>>;
/// A function that is used to classify whether packets should be VPN-tunneled or excluded
pub(super) struct ClassifyFn {
    classify: Box<dyn Fn(&PktapPacket) -> RoutingDecision + Send>,
    states: ProcessStates,
}

impl ClassifyFn {
    pub(super) fn new(
        states: ProcessStates,
        classify: Box<dyn Fn(&PktapPacket) -> RoutingDecision + Send>,
    ) -> Self {
        Self { states, classify }
    }
}

/// Monitor outgoing traffic on `st_tun_device` using a pktap. A routing decision is
/// made for each packet using `classify`. Based on this, a packet is forced out on either
/// `default_interface` or `vpn_interface`, or dropped.
///
/// # Note
///
/// `classify` receives an Ethernet frame. The Ethernet header is not valid at this point, however.
/// Only the IP header and payload are.
fn redirect_packets(
    st_tun_device: tun::AsyncDevice,
    default_interface: DefaultInterface,
    vpn_interface: Option<VpnInterface>,
    route_manager: RouteManagerHandle,
    classify: ClassifyFn,
) -> Result<SplitTunnelHandle, Error> {
    let pktap_stream = capture_outbound_packets(&utun_name(&st_tun_device)?)?;
    redirect_packets_for_pktap_stream(
        st_tun_device,
        Box::pin(pktap_stream),
        default_interface,
        vpn_interface,
        route_manager,
        classify,
    )
}

/// Monitor outgoing traffic on `st_tun_device` using `pktap_stream`. A routing decision is made for
/// each packet using `classify`. Based on this, a packet is forced out on either
/// `default_interface` or `vpn_interface`, or dropped.
///
/// # Note
///
/// `classify` receives an Ethernet frame. The Ethernet header is not valid at this point, however.
/// Only the IP header and payload are.
fn redirect_packets_for_pktap_stream(
    st_tun_device: tun::AsyncDevice,
    pktap_stream: PktapStream,
    default_interface: DefaultInterface,
    vpn_interface: Option<VpnInterface>,
    route_manager: RouteManagerHandle,
    classify: ClassifyFn,
) -> Result<SplitTunnelHandle, Error> {
    let st_utun_name = utun_name(&st_tun_device)?;

    let mtu_listener = vpn_interface.as_ref().map(|vpn_interface| {
        tokio::spawn(mtu_updater(
            st_utun_name.clone(),
            vpn_interface.name.clone(),
            route_manager.clone(),
        ))
    });

    let (default_stream, default_write, read_buffer_size) = open_default_bpf(&default_interface)?;

    let (abort_tx, abort_rx) = broadcast::channel(1);
    let abort_read_rx = abort_tx.subscribe();

    let ingress_task: tokio::task::JoinHandle<tun::AsyncDevice> = tokio::spawn(run_ingress_task(
        st_tun_device,
        default_stream,
        read_buffer_size,
        vpn_interface.clone(),
        abort_rx,
        abort_read_rx,
    ));

    let egress_abort_rx = abort_tx.subscribe();
    let egress_task = tokio::spawn(run_egress_task(
        pktap_stream,
        classify,
        default_interface,
        default_write,
        vpn_interface,
        egress_abort_rx,
    ));

    Ok(SplitTunnelHandle {
        tun_name: st_utun_name,
        abort_tx,
        ingress_task,
        egress_task,
        mtu_listener,
        route_manager,
    })
}

/// Listen for changes to VPN interface MTU and apply them to the ST utun accordingly
async fn mtu_updater(
    st_interface_name: String,
    vpn_interface_name: String,
    route_manager: RouteManagerHandle,
) {
    let vpn_tun_index = match if_nametoindex(vpn_interface_name.as_str()) {
        Ok(index) => u16::try_from(index).unwrap(),
        Err(error) => {
            log::error!("Failed to obtain VPN utun index: {error}");
            return;
        }
    };
    let mut current_mtu = match talpid_net::unix::get_mtu(&vpn_interface_name) {
        Ok(mtu) => mtu,
        Err(error) => {
            log::error!("Failed to fetch current VPN tunnel MTU: {error}");
            return;
        }
    };

    try_update_mtu(&st_interface_name, current_mtu);

    let mut listener = match route_manager.interface_change_listener().await {
        Ok(listener) => listener,
        Err(error) => {
            log::warn!("Failed to start interface listener: {error}");
            return;
        }
    };
    while let Some(details) = listener.next().await {
        if details.interface_index != vpn_tun_index || details.mtu == current_mtu {
            continue;
        }
        current_mtu = details.mtu;
        try_update_mtu(&st_interface_name, current_mtu);
    }
}

/// Try to update the MTU of `st_iface_name`, and log if this fails
fn try_update_mtu(st_iface_name: &str, mtu: u16) {
    match talpid_net::unix::set_mtu(st_iface_name, mtu) {
        Ok(()) => {
            log::debug!("ST interface MTU: {mtu}");
        }
        Err(error) => {
            log::error!("Failed to set MTU of {st_iface_name} to {mtu}: {error}");
        }
    }
}

/// Open a BPF device for the specified default interface. Return a read and write half, and the
/// buffer size.
fn open_default_bpf(
    default_interface: &DefaultInterface,
) -> Result<(bpf::BpfStream, bpf::WriteHalf, usize), Error> {
    let default_dev = bpf::Bpf::open().map_err(Error::CreateDefaultBpf)?;
    let read_buffer_size = default_dev
        .set_buffer_size(DEFAULT_BUFFER_SIZE)
        .map_err(Error::ConfigDefaultBpf)?;
    default_dev
        .set_interface(&default_interface.name)
        .map_err(Error::ConfigDefaultBpf)?;
    default_dev
        .set_immediate(true)
        .map_err(Error::ConfigDefaultBpf)?;
    default_dev
        .set_see_sent(false)
        .map_err(Error::ConfigDefaultBpf)?;
    default_dev
        .set_nonblocking(true)
        .map_err(Error::ConfigDefaultBpf)?;

    // Split the default device BPF handle into a read and write half
    let (default_read, default_write) = default_dev.split().map_err(Error::ConfigDefaultBpf)?;
    let default_stream =
        bpf::BpfStream::from_read_half(default_read).map_err(Error::CreateDefaultBpf)?;

    Ok((default_stream, default_write, read_buffer_size))
}

/// Read incoming packets on the default interface and send them back to the ST utun.
async fn run_ingress_task(
    st_tun_device: tun::AsyncDevice,
    mut default_read: bpf::BpfStream,
    read_buffer_size: usize,
    vpn_interface: Option<VpnInterface>,
    mut abort_rx: broadcast::Receiver<()>,
    mut abort_read_rx: broadcast::Receiver<()>,
) -> tun::AsyncDevice {
    let mut read_buffer = vec![0u8; read_buffer_size];
    log::trace!("Default BPF reader buffer size: {:?}", read_buffer.len());

    let vpn_v4 = vpn_interface.as_ref().and_then(|iface| iface.v4_address);
    let vpn_v6 = vpn_interface.and_then(|iface| iface.v6_address);

    let (mut tun_reader, mut tun_writer) = tokio::io::split(st_tun_device);

    // Swallow all data written to the tun by reading from it
    // Do this to prevent the read buffer from filling up and preventing writes
    let mut garbage: Vec<u8> = vec![0u8; 8 * 1024 * 1024];
    let dummy_read = tokio::spawn(async move {
        loop {
            tokio::select! {
                biased; Ok(()) | Err(_) = abort_read_rx.recv() => {
                    break;
                }
                result = tun_reader.read(&mut garbage) => {
                    if result.is_err() {
                        break;
                    }
                }
            }
        }
        tun_reader
    });

    // Write data incoming on the default interface to the ST utun
    let tun_writer = loop {
        tokio::select! {
            biased; Ok(()) | Err(_) = abort_rx.recv() => {
                break tun_writer;
            }
            result = default_read.read(&mut read_buffer) => {
                let Ok(read_n) = result else {
                    break tun_writer;
                };
                let read_data = &mut read_buffer[0..read_n];

                let mut iter = bpf::BpfIterMut::new(read_data);
                while let Some(payload) = iter.next() {
                    handle_incoming_data(&mut tun_writer, payload, vpn_v4, vpn_v6).await;
                }
            }
        }
    };

    let tun_reader = dummy_read.await.unwrap();

    log::debug!("Stopping ST utun ingress");

    tun_reader.unsplit(tun_writer)
}

/// Arguments to `run_egress_task` that are returned when the function succeeds
struct EgressResult {
    pktap_stream: PktapStream,
    classify: ClassifyFn,
}

#[derive(Default)]
struct PendingStats {
    queued: u64,
    unknown_unqueued: u64,
    overflow_drops: u64,
    expired: u64,
    vpn_attempts: u64,
    discarded: u64,
    vpn_outcomes: [u64; 6],
    pending_on_stop: usize,
}

impl Drop for PendingStats {
    fn drop(&mut self) {
        log::debug!(
            "Split tunnel pending summary: queued={} unknown_unqueued={} overflow={} expired_scan={} vpn_attempts={} discarded_before_attempt={} written={} no_route={} source_rejected={} invalid={} expired_at_write={} write_failed={} pending_on_stop={}",
            self.queued,
            self.unknown_unqueued,
            self.overflow_drops,
            self.expired,
            self.vpn_attempts,
            self.discarded,
            self.vpn_outcomes[0],
            self.vpn_outcomes[1],
            self.vpn_outcomes[2],
            self.vpn_outcomes[3],
            self.vpn_outcomes[4],
            self.vpn_outcomes[5],
            self.pending_on_stop
        );
    }
}

impl PendingStats {
    fn add_outcomes(&mut self, values: [usize; 6]) {
        for (total, value) in self.vpn_outcomes.iter_mut().zip(values) {
            *total = total.saturating_add(value as u64);
        }
    }
}

/// Read outgoing packets and send them out on either the default interface or VPN interface,
/// based on the result of `classify`.
async fn run_egress_task(
    mut pktap_stream: PktapStream,
    classify: ClassifyFn,
    default_interface: DefaultInterface,
    mut default_write: bpf::WriteHalf,
    vpn_interface: Option<VpnInterface>,
    mut abort_rx: broadcast::Receiver<()>,
) -> Result<EgressResult, Error> {
    let mut vpn_dev = if let Some(ref vpn_interface) = vpn_interface {
        Some(open_vpn_bpf(vpn_interface)?)
    } else {
        None
    };

    let mut pending = Pending::new();
    let mut changes = classify.states.subscribe_changes();
    let _pending_owner = classify.states.pending_owner();
    let mut scan_remaining = 0usize;
    let mut prefer_scan = true;
    let mut stop_requested = false;
    let mut stats = PendingStats::default();

    loop {
        if stop_requested {
            stats.pending_on_stop = pending.packet_total();
            break Ok(EgressResult {
                pktap_stream,
                classify,
            });
        }
        let next_deadline = pending.next_deadline();
        match next_egress_event(
            &mut pktap_stream,
            &mut abort_rx,
            &mut changes,
            next_deadline,
            scan_remaining > 0,
            &mut prefer_scan,
        )
        .await
        {
            EgressEvent::Stop => {
                stats.pending_on_stop = pending.packet_total();
                log::debug!("stopping packet processing");
                break Ok(EgressResult {
                    pktap_stream,
                    classify,
                });
            }
            EgressEvent::Changed | EgressEvent::Expired => {
                scan_remaining = pending.bucket_count();
            }
            EgressEvent::Scan => {
                scan_remaining -= 1;
                if let Some(pid) = pending.next_pid() {
                    stats.expired = stats
                        .expired
                        .saturating_add(pending.expire_pid(pid, Instant::now()) as u64);
                    let vpn_device = match (vpn_interface.as_ref(), vpn_dev.as_mut()) {
                        (Some(interface), Some(device)) => Some((interface, device)),
                        _ => None,
                    };
                    let force = !pending.contains_pid(pid);
                    let (done, attempts, discarded, outcomes) = flush_pending(
                        &classify.states,
                        &mut pending,
                        pid,
                        force,
                        vpn_device,
                        &mut abort_rx,
                        &mut stop_requested,
                    );
                    stats.vpn_attempts = stats.vpn_attempts.saturating_add(attempts as u64);
                    stats.discarded = stats.discarded.saturating_add(discarded as u64);
                    stats.add_outcomes(outcomes);
                    if !done {
                        pending.rotate_pid(pid);
                    }
                }
            }
            EgressEvent::Capture(packet) => {
                let packet = match packet {
                    Some(Ok(packet)) => packet,
                    Some(Err(error)) => {
                        stats.pending_on_stop = pending.packet_total();
                        return Err(error);
                    }
                    None => {
                        stats.pending_on_stop = pending.packet_total();
                        log::debug!("packet stream closed");
                        return Err(Error::PktapStreamStopped);
                    }
                };
                let pid = packet.header.pth_pid;
                // Account for packet storage as well as a conservative allowance for
                // queue entries, buckets, and the pktap header. Count limits provide
                // an additional bound on container overhead.
                let size = packet
                    .frame
                    .packet()
                    .len()
                    .saturating_add(std::mem::size_of::<PktapPacket>())
                    .saturating_add(256);
                let mut packet = Some(packet);
                let can_queue = vpn_interface.is_some() && vpn_dev.is_some();
                let status = classify.states.classify_or_admit(pid, || {
                    if !can_queue {
                        return false;
                    }
                    let admitted = pending.push(
                        pid,
                        packet.take().unwrap(),
                        size,
                        Instant::now() + PENDING_TIMEOUT,
                    );
                    if !admitted {
                        stats.overflow_drops = stats.overflow_drops.saturating_add(1);
                    } else {
                        stats.queued = stats.queued.saturating_add(1);
                    }
                    admitted
                });
                if let Some(mut packet) = packet {
                    if !matches!(status, ExclusionStatus::Unknown) {
                        if pending.contains_pid(pid) {
                            let vpn_device = match (vpn_interface.as_ref(), vpn_dev.as_mut()) {
                                (Some(interface), Some(device)) => Some((interface, device)),
                                _ => None,
                            };
                            let (_, attempts, discarded, outcomes) = flush_pending(
                                &classify.states,
                                &mut pending,
                                pid,
                                true,
                                vpn_device,
                                &mut abort_rx,
                                &mut stop_requested,
                            );
                            stats.vpn_attempts = stats.vpn_attempts.saturating_add(attempts as u64);
                            stats.discarded = stats.discarded.saturating_add(discarded as u64);
                            stats.add_outcomes(outcomes);
                            if stop_requested {
                                continue;
                            }
                        }
                        let vpn_device = match (vpn_interface.as_ref(), vpn_dev.as_mut()) {
                            (Some(interface), Some(device)) => Some((interface, device)),
                            _ => None,
                        };
                        classify_and_send(
                            &classify,
                            &mut packet,
                            &default_interface,
                            &mut default_write,
                            vpn_device,
                        );
                    } else {
                        stats.unknown_unqueued = stats.unknown_unqueued.saturating_add(1);
                    }
                } else {
                    scan_remaining = pending.bucket_count();
                }
            }
        }
    }
}

pub(super) fn flush_pending_with<T>(
    states: &ProcessStates,
    pending: &mut Pending<T>,
    pid: i32,
    force: bool,
    mut send: impl FnMut(T, Instant),
) -> bool {
    let done = states.finish_pending(pid, force, || {
        for (packet, deadline) in pending.take_pid_with_deadlines(pid) {
            if Instant::now() < deadline {
                send(packet, deadline);
            }
        }
    });
    if done {
        drop(pending.take_pid_with_deadlines(pid));
    }
    done
}

fn flush_pending(
    states: &ProcessStates,
    pending: &mut Pending<PktapPacket>,
    pid: i32,
    force: bool,
    mut vpn: Option<(&VpnInterface, &mut bpf::Bpf)>,
    abort: &mut broadcast::Receiver<()>,
    stop: &mut bool,
) -> (bool, usize, usize, [usize; 6]) {
    let before = pending.packet_count(pid);
    let mut attempts = 0usize;
    let mut outcomes = [0usize; 6];
    let done = flush_pending_with(states, pending, pid, force, |mut packet, deadline| {
        send_if_running(abort, stop, || {
            attempts += 1;
            let device = vpn.as_mut().map(|(iface, device)| (*iface, &mut **device));
            let outcome = send_vpn(&mut packet, device, Some(deadline));
            let index = match outcome {
                VpnOutcome::Written => 0,
                VpnOutcome::NoRoute => 1,
                VpnOutcome::SourceRejected => 2,
                VpnOutcome::InvalidPacket => 3,
                VpnOutcome::Expired => 4,
                VpnOutcome::WriteFailed => 5,
            };
            outcomes[index] += 1;
        });
    });
    let removed = before - pending.packet_count(pid);
    (done, attempts, removed.saturating_sub(attempts), outcomes)
}

/// Open a BPF device for the specified VPN interface
fn open_vpn_bpf(vpn_interface: &VpnInterface) -> Result<bpf::Bpf, Error> {
    let vpn_dev = bpf::Bpf::open().map_err(Error::CreateVpnBpf)?;
    vpn_dev
        .set_interface(&vpn_interface.name)
        .map_err(Error::ConfigVpnBpf)?;
    vpn_dev.set_immediate(true).map_err(Error::ConfigVpnBpf)?;
    vpn_dev.set_see_sent(false).map_err(Error::ConfigVpnBpf)?;
    vpn_dev.set_nonblocking(true).map_err(Error::ConfigVpnBpf)?;
    Ok(vpn_dev)
}

fn classify_and_send(
    classify: &ClassifyFn,
    packet: &mut PktapPacket,
    default_interface: &DefaultInterface,
    default_write: &mut bpf::WriteHalf,
    vpn_interface: Option<(&VpnInterface, &mut bpf::Bpf)>,
) {
    match (classify.classify)(packet) {
        RoutingDecision::DefaultInterface => match packet.frame.get_ethertype() {
            EtherTypes::Ipv4 => {
                let Some(ref addrs) = default_interface.v4_addrs else {
                    log::trace!("dropping IPv4 packet since there's no default route");
                    return;
                };
                packet
                    .frame
                    .set_destination(addrs.gateway_address.into_bytes().into());
                let Some(mut ip) = MutableIpv4Packet::new(packet.frame.payload_mut()) else {
                    log::error!("dropping invalid IPv4 packet");
                    return;
                };
                if let Some(vpn_v4) = vpn_interface.and_then(|iface| iface.0.v4_address) {
                    let src_ip = ip.get_source();
                    if src_ip != vpn_v4 && src_ip != addrs.source_ip {
                        // Drop packet from invalid source
                        return;
                    }
                } else if ip.get_source() != addrs.source_ip {
                    // Drop packet from invalid source
                    return;
                }
                fix_ipv4_checksums(&mut ip, Some(addrs.source_ip), None);
                if let Err(error) = default_write.write(packet.frame.packet()) {
                    log::error!("Failed to forward to default device: {error}");
                }
            }
            EtherTypes::Ipv6 => {
                let Some(ref addrs) = default_interface.v6_addrs else {
                    log::trace!("dropping IPv6 packet since there's no default route");
                    return;
                };
                packet
                    .frame
                    .set_destination(addrs.gateway_address.into_bytes().into());
                let Some(mut ip) = MutableIpv6Packet::new(packet.frame.payload_mut()) else {
                    log::error!("dropping invalid IPv6 packet");
                    return;
                };
                if let Some(vpn_v6) = vpn_interface.and_then(|iface| iface.0.v6_address) {
                    let src_ip = ip.get_source();
                    if src_ip != vpn_v6 && src_ip != addrs.source_ip {
                        // Drop packet from invalid source
                        return;
                    }
                } else if ip.get_source() != addrs.source_ip {
                    // Drop packet from invalid source
                    return;
                }
                fix_ipv6_checksums(&mut ip, Some(addrs.source_ip), None);
                if let Err(error) = default_write.write(packet.frame.packet()) {
                    log::error!("Failed to forward to default device: {error}");
                }
            }
            other => log::error!("unknown ethertype: {other}"),
        },
        RoutingDecision::VpnTunnel => {
            let _ = send_vpn(packet, vpn_interface, None);
        }
        RoutingDecision::Drop => {
            log::trace!("Dropped packet from pid {}", packet.header.pth_pid);
        }
    }
}

#[derive(Debug)]
enum VpnWriteError {
    Expired,
    Io(io::Error),
}

fn write_vpn_packet(
    writer: &mut impl Write,
    payload: &[u8],
    deadline: Option<Instant>,
) -> Result<(), VpnWriteError> {
    if deadline.is_some_and(|deadline| Instant::now() >= deadline) {
        return Err(VpnWriteError::Expired);
    }
    if writer.write(payload).map_err(VpnWriteError::Io)? != payload.len() {
        return Err(VpnWriteError::Io(io::Error::new(
            io::ErrorKind::WriteZero,
            "short VPN packet write",
        )));
    }
    Ok(())
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum VpnOutcome {
    Written,
    NoRoute,
    SourceRejected,
    InvalidPacket,
    Expired,
    WriteFailed,
}

fn send_vpn(
    packet: &mut PktapPacket,
    vpn_interface: Option<(&VpnInterface, &mut bpf::Bpf)>,
    deadline: Option<Instant>,
) -> VpnOutcome {
    send_vpn_with(packet, vpn_interface, deadline)
}

fn send_vpn_with<W: Write>(
    packet: &mut PktapPacket,
    vpn_interface: Option<(&VpnInterface, &mut W)>,
    deadline: Option<Instant>,
) -> VpnOutcome {
    let Some((vpn_interface, vpn_write)) = vpn_interface else {
        log::trace!("dropping IP packet since there's no tun route");
        return VpnOutcome::NoRoute;
    };

    match packet.frame.get_ethertype() {
        EtherTypes::Ipv4 => {
            let Some(addr) = vpn_interface.v4_address else {
                log::trace!("dropping IPv4 packet since there's no tun route");
                return VpnOutcome::NoRoute;
            };
            let Some(mut ip) = MutableIpv4Packet::new(packet.frame.payload_mut()) else {
                log::error!("dropping invalid IPv4 packet");
                return VpnOutcome::InvalidPacket;
            };
            if ip.get_source() != addr {
                // Drop packet from invalid source
                return VpnOutcome::SourceRejected;
            }
            fix_ipv4_checksums(&mut ip, Some(addr), None);
            if let Err(error) = write_vpn_packet(vpn_write, packet.frame.payload(), deadline) {
                log::trace!(
                    "Failed to forward to VPN tunnel: {error:?}, size: {}",
                    packet.frame.payload().len()
                );
                return match error {
                    VpnWriteError::Expired => VpnOutcome::Expired,
                    VpnWriteError::Io(error) => {
                        log::trace!("VPN packet write error: {error}");
                        VpnOutcome::WriteFailed
                    }
                };
            }
            VpnOutcome::Written
        }
        EtherTypes::Ipv6 => {
            let Some(addr) = vpn_interface.v6_address else {
                log::trace!("dropping IPv6 packet since there's no tun route");
                return VpnOutcome::NoRoute;
            };
            let Some(mut ip) = MutableIpv6Packet::new(packet.frame.payload_mut()) else {
                log::error!("dropping invalid IPv6 packet");
                return VpnOutcome::InvalidPacket;
            };
            if ip.get_source() != addr {
                // Drop packet from invalid source
                return VpnOutcome::SourceRejected;
            }
            fix_ipv6_checksums(&mut ip, Some(addr), None);
            if let Err(error) = write_vpn_packet(vpn_write, packet.frame.payload(), deadline) {
                log::trace!(
                    "Failed to forward to VPN tunnel: {error:?}, size: {}",
                    packet.frame.payload().len()
                );
                return match error {
                    VpnWriteError::Expired => VpnOutcome::Expired,
                    VpnWriteError::Io(error) => {
                        log::trace!("VPN packet write error: {error}");
                        VpnOutcome::WriteFailed
                    }
                };
            }
            VpnOutcome::Written
        }
        other => {
            log::error!("unknown ethertype: {other}");
            VpnOutcome::InvalidPacket
        }
    }
}

#[cfg(test)]
mod pending_write_tests {
    use super::*;

    #[test]
    fn expired_packet_is_not_written() {
        let mut output = Vec::new();
        assert!(
            write_vpn_packet(
                &mut output,
                b"packet",
                Some(Instant::now() - Duration::from_millis(1))
            )
            .is_err()
        );
        assert!(output.is_empty());
    }

    #[test]
    fn short_write_is_reported_as_failure() {
        struct Short;
        impl Write for Short {
            fn write(&mut self, data: &[u8]) -> io::Result<usize> {
                Ok(data.len() - 1)
            }
            fn flush(&mut self) -> io::Result<()> {
                Ok(())
            }
        }
        assert!(write_vpn_packet(&mut Short, b"packet", None).is_err());
    }

    #[test]
    fn writer_timeout_is_not_reported_as_queue_expiry() {
        struct TimedOutWriter;
        impl Write for TimedOutWriter {
            fn write(&mut self, _data: &[u8]) -> io::Result<usize> {
                Err(io::Error::from(io::ErrorKind::TimedOut))
            }
            fn flush(&mut self) -> io::Result<()> {
                Ok(())
            }
        }
        let vpn = VpnInterface {
            name: "utun-test".into(),
            v4_address: Some(Ipv4Addr::new(10, 0, 0, 2)),
            v6_address: None,
        };
        let mut frame = MutableEthernetPacket::owned(vec![0; 14 + 20]).unwrap();
        frame.set_ethertype(EtherTypes::Ipv4);
        MutableIpv4Packet::new(frame.payload_mut())
            .unwrap()
            .set_source(Ipv4Addr::new(10, 0, 0, 2));
        let mut packet = PktapPacket {
            // SAFETY: pktap_header contains only integer and fixed-array fields.
            header: unsafe { std::mem::zeroed() },
            frame,
        };
        assert_eq!(
            send_vpn_with(&mut packet, Some((&vpn, &mut TimedOutWriter)), None),
            VpnOutcome::WriteFailed
        );
    }

    #[test]
    fn queued_writer_reports_no_route_as_prewrite_drop() {
        let frame = MutableEthernetPacket::owned(vec![0; 14]).unwrap();
        let mut packet = PktapPacket {
            // SAFETY: pktap_header contains only integer and fixed-array fields.
            header: unsafe { std::mem::zeroed() },
            frame,
        };
        assert_eq!(
            send_vpn_with::<Vec<u8>>(&mut packet, None, None),
            VpnOutcome::NoRoute
        );
    }

    #[test]
    fn queued_ipv4_packets_require_vpn_source_and_support_tcp_udp_icmp() {
        let vpn = VpnInterface {
            name: "utun-test".into(),
            v4_address: Some(Ipv4Addr::new(10, 0, 0, 2)),
            v6_address: None,
        };
        for protocol in [
            IpNextHeaderProtocols::Tcp,
            IpNextHeaderProtocols::Udp,
            IpNextHeaderProtocols::Icmp,
        ] {
            let mut frame = MutableEthernetPacket::owned(vec![0; 14 + 20 + 20]).unwrap();
            frame.set_ethertype(EtherTypes::Ipv4);
            let mut ip = MutableIpv4Packet::new(frame.payload_mut()).unwrap();
            ip.set_version(4);
            ip.set_header_length(5);
            ip.set_total_length(40);
            ip.set_source(Ipv4Addr::new(10, 0, 0, 2));
            ip.set_destination(Ipv4Addr::new(1, 1, 1, 1));
            ip.set_next_level_protocol(protocol);
            let mut packet = PktapPacket {
                // SAFETY: pktap_header contains only integer and fixed-array fields.
                header: unsafe { std::mem::zeroed() },
                frame,
            };
            let mut output = Vec::new();
            assert_eq!(
                send_vpn_with(&mut packet, Some((&vpn, &mut output)), None),
                VpnOutcome::Written
            );
            assert_eq!(output.len(), 40);
            assert_eq!(
                send_vpn_with(
                    &mut packet,
                    Some((&vpn, &mut output)),
                    Some(Instant::now() - Duration::from_millis(1))
                ),
                VpnOutcome::Expired
            );
            struct Short;
            impl Write for Short {
                fn write(&mut self, data: &[u8]) -> io::Result<usize> {
                    Ok(data.len() - 1)
                }
                fn flush(&mut self) -> io::Result<()> {
                    Ok(())
                }
            }
            assert_eq!(
                send_vpn_with(&mut packet, Some((&vpn, &mut Short)), None),
                VpnOutcome::WriteFailed
            );
            let mut ip = MutableIpv4Packet::new(packet.frame.payload_mut()).unwrap();
            ip.set_source(Ipv4Addr::new(192, 0, 2, 1));
            output.clear();
            assert_eq!(
                send_vpn_with(&mut packet, Some((&vpn, &mut output)), None),
                VpnOutcome::SourceRejected
            );
            assert!(output.is_empty());
            send_vpn_with::<Vec<u8>>(&mut packet, None, None);
        }
    }

    #[test]
    fn queued_ipv6_requires_matching_source_and_rejects_malformed_frames() {
        let address: Ipv6Addr = "fd00::2".parse().unwrap();
        let vpn = VpnInterface {
            name: "utun-test".into(),
            v4_address: None,
            v6_address: Some(address),
        };
        let mut frame = MutableEthernetPacket::owned(vec![0; 14 + 40 + 20]).unwrap();
        frame.set_ethertype(EtherTypes::Ipv6);
        let mut ip = MutableIpv6Packet::new(frame.payload_mut()).unwrap();
        ip.set_version(6);
        ip.set_payload_length(20);
        ip.set_source(address);
        ip.set_destination("2001:db8::1".parse().unwrap());
        ip.set_next_header(IpNextHeaderProtocols::Tcp);
        let mut packet = PktapPacket {
            // SAFETY: pktap_header contains only integer and fixed-array fields.
            header: unsafe { std::mem::zeroed() },
            frame,
        };
        let mut output = Vec::new();
        assert_eq!(
            send_vpn_with(&mut packet, Some((&vpn, &mut output)), None),
            VpnOutcome::Written
        );
        assert_eq!(output.len(), 60);
        MutableIpv6Packet::new(packet.frame.payload_mut())
            .unwrap()
            .set_source("fd00::3".parse().unwrap());
        output.clear();
        assert_eq!(
            send_vpn_with(&mut packet, Some((&vpn, &mut output)), None),
            VpnOutcome::SourceRejected
        );
        assert!(output.is_empty());
        let mut frame = MutableEthernetPacket::owned(vec![0; 14]).unwrap();
        frame.set_ethertype(EtherTypes::Ipv6);
        packet.frame = frame;
        assert_eq!(
            send_vpn_with(&mut packet, Some((&vpn, &mut output)), None),
            VpnOutcome::InvalidPacket
        );
        assert!(output.is_empty());
    }

    #[tokio::test]
    async fn scheduling_drains_ready_work_and_prioritizes_stop_with_busy_capture() {
        let mut capture = futures::stream::repeat(());
        let (abort_tx, mut abort) = broadcast::channel(1);
        let (_changes_tx, mut changes) = tokio::sync::watch::channel(());
        let mut prefer_scan = true;
        let first = next_egress_event(
            &mut capture,
            &mut abort,
            &mut changes,
            Some(Instant::now()),
            true,
            &mut prefer_scan,
        )
        .await;
        assert!(matches!(first, EgressEvent::Scan));
        abort_tx.send(()).unwrap();
        let stopped = next_egress_event(
            &mut capture,
            &mut abort,
            &mut changes,
            Some(Instant::now()),
            true,
            &mut prefer_scan,
        )
        .await;
        assert!(matches!(stopped, EgressEvent::Stop));
    }

    #[tokio::test]
    async fn scheduling_expired_timer_is_not_starved_by_busy_capture() {
        let mut capture = futures::stream::repeat(());
        let (_abort_tx, mut abort) = broadcast::channel(1);
        let (_changes_tx, mut changes) = tokio::sync::watch::channel(());
        let mut prefer_scan = true;
        let event = next_egress_event(
            &mut capture,
            &mut abort,
            &mut changes,
            Some(Instant::now() - Duration::from_secs(1)),
            false,
            &mut prefer_scan,
        )
        .await;
        assert!(matches!(event, EgressEvent::Expired));
    }

    #[tokio::test]
    async fn repeated_notifications_cannot_starve_ready_capture() {
        let mut capture = futures::stream::repeat(());
        let (_abort_tx, mut abort) = broadcast::channel(1);
        let (changes_tx, mut changes) = tokio::sync::watch::channel(());
        let mut prefer_scan = true;
        changes_tx.send_replace(());
        assert!(matches!(
            next_egress_event(
                &mut capture,
                &mut abort,
                &mut changes,
                None,
                false,
                &mut prefer_scan
            )
            .await,
            EgressEvent::Changed
        ));
        changes_tx.send_replace(());
        assert!(matches!(
            next_egress_event(
                &mut capture,
                &mut abort,
                &mut changes,
                None,
                false,
                &mut prefer_scan
            )
            .await,
            EgressEvent::Capture(Some(()))
        ));
    }

    #[tokio::test]
    async fn repeated_notifications_cannot_starve_scan_when_capture_idle() {
        let mut capture = futures::stream::pending::<()>();
        let (_abort_tx, mut abort) = broadcast::channel(1);
        let (changes_tx, mut changes) = tokio::sync::watch::channel(());
        let mut prefer_scan = true;
        changes_tx.send_replace(());
        assert!(matches!(
            next_egress_event(
                &mut capture,
                &mut abort,
                &mut changes,
                None,
                false,
                &mut prefer_scan
            )
            .await,
            EgressEvent::Changed
        ));
        changes_tx.send_replace(());
        assert!(matches!(
            next_egress_event(
                &mut capture,
                &mut abort,
                &mut changes,
                None,
                true,
                &mut prefer_scan
            )
            .await,
            EgressEvent::Scan
        ));
    }

    #[test]
    fn shutdown_between_queued_writes_prevents_remaining_writes() {
        let (abort_tx, mut abort) = broadcast::channel(1);
        let mut stop = false;
        let mut sent = Vec::new();
        send_if_running(&mut abort, &mut stop, || sent.push(1));
        abort_tx.send(()).unwrap();
        send_if_running(&mut abort, &mut stop, || sent.push(2));
        assert_eq!(sent, vec![1]);
        assert!(stop);
    }
}

fn send_if_running(abort: &mut broadcast::Receiver<()>, stop: &mut bool, send: impl FnOnce()) {
    if *stop {
        return;
    }
    match abort.try_recv() {
        Ok(())
        | Err(broadcast::error::TryRecvError::Closed | broadcast::error::TryRecvError::Lagged(_)) => {
            *stop = true
        }
        Err(broadcast::error::TryRecvError::Empty) => send(),
    }
}

enum EgressEvent<T> {
    Stop,
    Scan,
    Changed,
    Expired,
    Capture(Option<T>),
}

async fn next_egress_event<S: Stream + Unpin>(
    capture: &mut S,
    abort: &mut broadcast::Receiver<()>,
    changes: &mut tokio::sync::watch::Receiver<()>,
    deadline: Option<Instant>,
    scan: bool,
    prefer_scan: &mut bool,
) -> EgressEvent<S::Item> {
    match abort.try_recv() {
        Ok(())
        | Err(broadcast::error::TryRecvError::Closed | broadcast::error::TryRecvError::Lagged(_)) =>
        {
            return EgressEvent::Stop;
        }
        Err(broadcast::error::TryRecvError::Empty) => (),
    }
    if scan && *prefer_scan {
        *prefer_scan = false;
        return EgressEvent::Scan;
    }
    if !scan && deadline.is_some_and(|deadline| Instant::now() >= deadline) {
        return EgressEvent::Expired;
    }
    if !*prefer_scan && let Some(item) = capture.next().now_or_never() {
        *prefer_scan = true;
        return EgressEvent::Capture(item);
    }
    if scan {
        return EgressEvent::Scan;
    }
    tokio::select! {
        biased;
        _ = abort.recv() => EgressEvent::Stop,
        _ = changes.changed() => { *prefer_scan = false; EgressEvent::Changed },
        _ = async {
            match deadline {
                Some(deadline) => tokio::time::sleep_until(deadline.into()).await,
                None => std::future::pending::<()>().await,
            }
        }, if !scan => EgressEvent::Expired,
        item = capture.next() => { *prefer_scan = true; EgressEvent::Capture(item) },
        _ = std::future::ready(()), if scan => { *prefer_scan = false; EgressEvent::Scan },
    }
}

async fn handle_incoming_data(
    tun_writer: &mut tokio::io::WriteHalf<tun::AsyncDevice>,
    payload: &mut [u8],
    vpn_v4: Option<Ipv4Addr>,
    vpn_v6: Option<Ipv6Addr>,
) {
    let Some(mut frame) = MutableEthernetPacket::new(payload) else {
        log::trace!("discarding non-Ethernet frame");
        return;
    };

    match frame.get_ethertype() {
        EtherTypes::Ipv4 => {
            let Some(vpn_addr) = vpn_v4 else {
                log::trace!("discarding incoming IPv4 packet: no tun V4 addr");
                return;
            };
            let Some(ip) = MutableIpv4Packet::new(frame.payload_mut()) else {
                log::trace!("discarding non-IPv4 packet");
                return;
            };
            handle_incoming_data_v4(tun_writer, ip, vpn_addr).await;
        }
        EtherTypes::Ipv6 => {
            let Some(vpn_addr) = vpn_v6 else {
                log::trace!("discarding incoming IPv6 packet: no tun V6 addr");
                return;
            };
            let Some(ip) = MutableIpv6Packet::new(frame.payload_mut()) else {
                log::trace!("discarding non-IPv6 packet");
                return;
            };
            handle_incoming_data_v6(tun_writer, ip, vpn_addr).await;
        }
        ethertype => {
            log::trace!("discarding non-IP frame: {ethertype}");
        }
    }
}

async fn handle_incoming_data_v4(
    tun_writer: &mut tokio::io::WriteHalf<tun::AsyncDevice>,
    mut ip: MutableIpv4Packet<'_>,
    vpn_addr: Ipv4Addr,
) {
    if ip.get_destination() == vpn_addr {
        // Drop attempt to send packets to tun IP on the real interface
        log::trace!("Dropping packet to VPN IP on default interface");
        return;
    }
    if is_private_ip(IpAddr::from(ip.get_source())) {
        // Drop packets from private IPs
        return;
    }

    fix_ipv4_checksums(&mut ip, None, Some(vpn_addr));

    if let Err(error) = tun_writer.write(ip.packet()).await {
        log::error!("Failed to redirect incoming IPv4 packet: {error}");
    }
}

async fn handle_incoming_data_v6(
    tun_writer: &mut tokio::io::WriteHalf<tun::AsyncDevice>,
    mut ip: MutableIpv6Packet<'_>,
    vpn_addr: Ipv6Addr,
) {
    if ip.get_destination() == vpn_addr {
        // Drop attempt to send packets to tun IP on the real interface
        log::trace!("Dropping packet to VPN IP on default interface");
        return;
    }
    if is_private_ip(IpAddr::from(ip.get_source())) {
        // Drop packets from private IPs
        return;
    }

    fix_ipv6_checksums(&mut ip, None, Some(vpn_addr));

    if let Err(error) = tun_writer.write(ip.packet()).await {
        log::error!("Failed to redirect incoming IPv6 packet: {error}");
    }
}

fn is_private_ip(ip: IpAddr) -> bool {
    ALLOWED_LAN_NETS
        .iter()
        .chain(ALLOWED_LAN_MULTICAST_NETS.iter())
        .any(|net| net.contains(ip))
}

// Recalculate L3 and L4 checksums. Silently fail on error
fn fix_ipv4_checksums(
    ip: &mut MutableIpv4Packet<'_>,
    new_source: Option<Ipv4Addr>,
    new_destination: Option<Ipv4Addr>,
) {
    // Update source and update checksums
    if let Some(source_ip) = new_source {
        ip.set_source(source_ip);
    }
    if let Some(dest_ip) = new_destination {
        ip.set_destination(dest_ip);
    }

    let source_ip = ip.get_source();
    let destination_ip = ip.get_destination();

    match ip.get_next_level_protocol() {
        IpNextHeaderProtocols::Tcp
            if let Some(mut tcp) = MutableTcpPacket::new(ip.payload_mut()) =>
        {
            use pnet_packet::tcp::ipv4_checksum;
            tcp.set_checksum(ipv4_checksum(
                &tcp.to_immutable(),
                &source_ip,
                &destination_ip,
            ));
        }
        IpNextHeaderProtocols::Udp
            if let Some(mut udp) = MutableUdpPacket::new(ip.payload_mut()) =>
        {
            use pnet_packet::udp::ipv4_checksum;
            udp.set_checksum(ipv4_checksum(
                &udp.to_immutable(),
                &source_ip,
                &destination_ip,
            ));
        }
        _ => (),
    }

    ip.set_checksum(pnet_packet::ipv4::checksum(&ip.to_immutable()));
}

// Recalculate L3 and L4 checksums. Silently fail on error
fn fix_ipv6_checksums(
    ip: &mut MutableIpv6Packet<'_>,
    new_source: Option<Ipv6Addr>,
    new_destination: Option<Ipv6Addr>,
) {
    // Update source and update checksums
    if let Some(source_ip) = new_source {
        ip.set_source(source_ip);
    }
    if let Some(dest_ip) = new_destination {
        ip.set_destination(dest_ip);
    }

    let source_ip = ip.get_source();
    let destination_ip = ip.get_destination();

    match ip.get_next_header() {
        IpNextHeaderProtocols::Tcp
            if let Some(mut tcp) = MutableTcpPacket::new(ip.payload_mut()) =>
        {
            use pnet_packet::tcp::ipv6_checksum;
            tcp.set_checksum(ipv6_checksum(
                &tcp.to_immutable(),
                &source_ip,
                &destination_ip,
            ));
        }
        IpNextHeaderProtocols::Udp
            if let Some(mut udp) = MutableUdpPacket::new(ip.payload_mut()) =>
        {
            use pnet_packet::udp::ipv6_checksum;
            udp.set_checksum(ipv6_checksum(
                &udp.to_immutable(),
                &source_ip,
                &destination_ip,
            ));
        }
        _ => (),
    }
}

/// This returns a stream of outbound packets on a utun tunnel.
///
/// * `utun_iface`- name of a utun interface to capture packets on. Note that if this does not
///   exist, the function will not fail, but the stream will never return anything.
fn capture_outbound_packets(
    utun_iface: &str,
) -> Result<impl Stream<Item = Result<PktapPacket, Error>> + Send + use<>, Error> {
    // We want to create a pktap "pseudo-device" and capture data on it using a bpf device.
    // This provides packet data plus a pktap header including process information.
    // libpcap will do the heavy lifting for us if we simply request a "pktap" device.
    let cap = pcap::Capture::from_device("pktap")
        .map_err(Error::CreatePcap)?
        .immediate_mode(true)
        .want_pktap(true)
        .open()
        .map_err(Error::CaptureSplitTunnelDevice)?;

    // TODO: `Capture::direction` is unsupported on macOS 13 and lower, so we determine the
    //       direction using the pktap header as well. Once macOS 13 is no longer supported,
    //       this can be assumed to work. Filtering here appears to be a lot faster.
    if let Err(error) = cap.direction(pcap::Direction::Out) {
        log::debug!("Failed to set capture direction. Might be on macOS 13: {error}");
    }

    let cap = cap.setnonblock().map_err(Error::EnableNonblock)?;
    let stream = cap
        .stream(PktapCodec::new(utun_iface.to_owned()))
        .map_err(Error::CreateStream)?
        .filter_map(|pkt| async { pkt.map_err(Error::GetNextPacket).transpose() });

    Ok(stream)
}

struct PktapCodec {
    interface: String,
}

impl PktapCodec {
    fn new(interface: String) -> PktapCodec {
        Self { interface }
    }
}

#[derive(Debug)]
pub struct PktapPacket {
    pub header: pktap_header,
    pub frame: MutableEthernetPacket<'static>,
}

impl PacketCodec for PktapCodec {
    type Item = Option<PktapPacket>;

    fn decode(&mut self, packet: pcap::Packet<'_>) -> Self::Item {
        assert!(packet.data.len() >= std::mem::size_of::<pktap_header>());

        // SAFETY: packet is large enough to contain the header
        let header: &pktap_header = unsafe { &*(packet.data.as_ptr() as *const pktap_header) };

        let data = match usize::try_from(header.pth_length).unwrap() {
            // Non-empty payload
            len if len < packet.data.len() => &packet.data[len..],
            // Empty payload
            len if len == packet.data.len() => &[],
            // Malformed header/payload
            _ => return None,
        };

        // TODO: `Capture::direction` is unsupported on macOS 13 and lower, so we determine the
        //       direction using the pktap header. Once macOS 13 is no longer supported, this can
        //       be removed.
        if header.pth_flags ^ PTH_FLAG_DIR_OUT == 0 {
            // Ignore incoming packets
            return None;
        }

        // cast the array from [i8] to [u8] to enable comparison with String::as_bytes
        let iface = header.pth_ifname.map(|b| b as u8);
        // get the interface name by splitting on the first null byte (if any)
        let iface = iface
            .split(|&b| b == 0)
            .next()
            .expect("split will yield at least one element");
        if iface != self.interface.as_bytes() {
            return None;
        }

        // TODO: Wasteful. Could share single buffer if handling one frame at a time (assuming no
        // concurrency is needed). Allocating the frame here is purely done for efficiency reasons.
        let mut frame = MutableEthernetPacket::owned(vec![0u8; 14 + data.len() - 4]).unwrap();

        let (raw_family, payload) = data.split_first_chunk()?;
        let ethertype = match i32::from_ne_bytes(*raw_family) {
            AF_INET => EtherTypes::Ipv4,
            AF_INET6 => EtherTypes::Ipv6,
            _ => return None,
        };

        frame.set_ethertype(ethertype);
        frame.set_payload(payload);

        Some(PktapPacket {
            header: header.to_owned(),
            frame,
        })
    }
}
