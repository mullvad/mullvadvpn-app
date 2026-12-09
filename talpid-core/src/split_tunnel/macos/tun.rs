//! Decide whether packets routed to the VPN tunnel interface enter the VPN or use the default
//! interface. Physical ingress is admitted only for flows observed on excluded applications.
//! Flows are tracked after source NAT and matched before destination NAT.

use super::{
    bindings::{PTH_FLAG_DIR_OUT, pktap_header},
    bpf,
    default::DefaultInterface,
};
use futures::{Stream, StreamExt};
use gotatun::packet::{Ip, Packet};
use libc::{AF_INET, AF_INET6};
use pcap::PacketCodec;
use std::{
    collections::VecDeque,
    ffi::c_uint,
    io::Write,
    net::{IpAddr, Ipv4Addr, Ipv6Addr},
    sync::{Arc, Mutex},
    time::Duration,
};
use talpid_netstack::{
    connection_tracker::ConnectionTracker,
    packet::{Direction, rewrite_address},
};
use talpid_tunnel::split_tunnel::{PacketRedirect, RedirectGuard};
use talpid_types::net::{ALLOWED_LAN_MULTICAST_NETS, ALLOWED_LAN_NETS};
use tokio::{
    io::AsyncReadExt,
    sync::{broadcast, watch},
    time::Instant,
};
use zerocopy::IntoBytes;

const DEFAULT_BUFFER_SIZE: c_uint = 16 * 1024 * 1024;
/// Maximum time that a packet is held when its routing decision is [RoutingDecision::Defer].
/// The process monitor usually learns about a new process within a few hundred milliseconds.
const MAX_DEFER_DURATION: Duration = Duration::from_secs(2);
/// Maximum number of packets held at once when their routing decision is
/// [RoutingDecision::Defer]. Packets beyond this are dropped.
const MAX_DEFERRED_PACKETS: usize = 1024;
const ETHERNET_HEADER_LEN: usize = 14;
const ETHERTYPE_IPV4: u16 = 0x0800;
const ETHERTYPE_IPV6: u16 = 0x86dd;

/// Errors related to split tunneling.
#[derive(thiserror::Error, Debug)]
pub enum Error {
    /// Failed to begin capture on VPN tunnel interface
    #[error("Failed to begin capture on VPN tunnel interface")]
    CaptureTunnelDevice(#[source] pcap::Error),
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
    /// The decision cannot be made yet. Hold on to the packet and classify it again once
    /// [Classifier::updates] changes, for at most [MAX_DEFER_DURATION].
    Defer,
}

/// Decides what to do with each outbound packet
pub struct Classifier {
    /// Classify an outbound packet
    pub classify: ClassifyFn,
    /// Changed whenever a deferred decision may have become possible
    pub updates: watch::Receiver<()>,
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
    /// Passes packets to the VPN tunnel, in place of the tunnel interface
    pub packet_redirect: PacketRedirect,
}

pub struct SplitTunnelHandle {
    /// Name of the VPN tunnel interface that packets are captured on
    tun_name: String,
    /// A sender that gracefully stops the other tasks (`ingress_task`, and `egress_task`)
    abort_tx: broadcast::Sender<()>,
    /// Task that handles incoming packets
    ingress_task: tokio::task::JoinHandle<()>,
    /// Task that handles outgoing packets. On completion, it returns a handle for the pktap, as
    /// well as the classifier
    egress_task: tokio::task::JoinHandle<Result<EgressResult, Error>>,
    /// Keeps the VPN tunnel from sending packets that it reads from the tunnel interface
    redirect_guard: RedirectGuard,
    connection_tracker: Arc<Mutex<ConnectionTracker>>,
}

impl SplitTunnelHandle {
    pub async fn shutdown(self) -> Result<(), Error> {
        log::debug!("Shutting down split tunnel");
        let _ = self.abort_tx.send(());
        self.ingress_task.await.map_err(|_| Error::StopRedirect)?;
        let _ = self.egress_task.await.map_err(|_| Error::StopRedirect)??;
        drop(self.redirect_guard);
        Ok(())
    }

    pub async fn set_interfaces(
        self,
        default_interface: DefaultInterface,
        vpn_interface: VpnInterface,
    ) -> Result<Self, Error> {
        self.connection_tracker.lock().unwrap().clear();
        let _ = self.abort_tx.send(());

        self.ingress_task.await.map_err(|_| Error::StopRedirect)?;

        let egress_completion = self.egress_task.await.map_err(|_| Error::StopRedirect)??;

        // The pktap only captures packets on the tunnel interface that it was created for
        let pktap_stream = if vpn_interface.name == self.tun_name {
            egress_completion.pktap_stream
        } else {
            Box::pin(capture_outbound_packets(&vpn_interface.name)?)
        };

        // Keep the old redirect enabled until the new one is, in case they are the same
        let handle = redirect_packets_for_pktap_stream(
            pktap_stream,
            default_interface,
            vpn_interface,
            egress_completion.classifier,
        );
        drop(self.redirect_guard);
        handle
    }
}

/// Handle all packets routed to the VPN tunnel interface using `classifier`.
pub fn create_split_tunnel(
    default_interface: DefaultInterface,
    vpn_interface: VpnInterface,
    classifier: Classifier,
) -> Result<SplitTunnelHandle, Error> {
    let pktap_stream = capture_outbound_packets(&vpn_interface.name)?;
    redirect_packets_for_pktap_stream(
        Box::pin(pktap_stream),
        default_interface,
        vpn_interface,
        classifier,
    )
}

type PktapStream = std::pin::Pin<Box<dyn Stream<Item = Result<PktapPacket, Error>> + Send>>;
/// A function that is used to classify whether packets should be VPN-tunneled or excluded
///
/// # Note
///
/// The function receives an Ethernet frame. The Ethernet header is not valid at this point,
/// however. Only the IP header and payload are.
pub type ClassifyFn = Box<dyn Fn(&PktapPacket) -> RoutingDecision + Send>;

/// Monitor outgoing traffic on the VPN tunnel interface using `pktap_stream`. A routing decision
/// is made for each packet using `classifier`. Based on this, a packet is passed on to the VPN
/// tunnel, forced out on `default_interface`, or dropped.
fn redirect_packets_for_pktap_stream(
    pktap_stream: PktapStream,
    default_interface: DefaultInterface,
    vpn_interface: VpnInterface,
    classifier: Classifier,
) -> Result<SplitTunnelHandle, Error> {
    let (default_stream, default_write, read_buffer_size) = open_default_bpf(&default_interface)?;

    let tun_name = vpn_interface.name.clone();
    let redirect_guard = vpn_interface.packet_redirect.enable();
    let connection_tracker = Arc::new(Mutex::new(ConnectionTracker::default()));

    let (abort_tx, abort_rx) = broadcast::channel(1);

    let ingress_task = tokio::spawn(run_ingress_task(
        default_stream,
        read_buffer_size,
        vpn_interface.clone(),
        Arc::clone(&connection_tracker),
        abort_rx,
    ));

    let egress_abort_rx = abort_tx.subscribe();
    let egress_task = tokio::spawn(run_egress_task(
        pktap_stream,
        classifier,
        default_interface,
        default_write,
        vpn_interface,
        Arc::clone(&connection_tracker),
        egress_abort_rx,
    ));

    Ok(SplitTunnelHandle {
        tun_name,
        abort_tx,
        ingress_task,
        egress_task,
        redirect_guard,
        connection_tracker,
    })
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

/// Read incoming packets on the default interface and send them back to the VPN tunnel interface.
async fn run_ingress_task(
    mut default_read: bpf::BpfStream,
    read_buffer_size: usize,
    vpn_interface: VpnInterface,
    connection_tracker: Arc<Mutex<ConnectionTracker>>,
    mut abort_rx: broadcast::Receiver<()>,
) {
    let mut read_buffer = vec![0u8; read_buffer_size];
    log::trace!("Default BPF reader buffer size: {:?}", read_buffer.len());

    loop {
        tokio::select! {
            biased; Ok(()) | Err(_) = abort_rx.recv() => {
                break;
            }
            result = default_read.read(&mut read_buffer) => {
                let Ok(read_n) = result else {
                    break;
                };
                let read_data = &mut read_buffer[0..read_n];

                let mut iter = bpf::BpfIterMut::new(read_data);
                while let Some(payload) = iter.next() {
                    handle_incoming_data(&vpn_interface, payload, connection_tracker.as_ref());
                }
            }
        }
    }

    log::debug!("Stopping split tunnel ingress");
}

/// Arguments to `run_egress_task` that are returned when the function succeeds
struct EgressResult {
    pktap_stream: PktapStream,
    classifier: Classifier,
}

/// Read outgoing packets and send them out on either the default interface or VPN interface,
/// based on the result of `classifier`. Packets whose decision is deferred are held until it can
/// be made, without letting later packets that can be decided overtake them.
async fn run_egress_task(
    mut pktap_stream: PktapStream,
    mut classifier: Classifier,
    default_interface: DefaultInterface,
    mut default_write: bpf::WriteHalf,
    vpn_interface: VpnInterface,
    connection_tracker: Arc<Mutex<ConnectionTracker>>,
    mut abort_rx: broadcast::Receiver<()>,
) -> Result<EgressResult, Error> {
    let mut deferred = DeferredPackets::default();
    let mut send = |decision, mut packet: PktapPacket| {
        send_packet(
            decision,
            &mut packet,
            &default_interface,
            &mut default_write,
            &vpn_interface,
            connection_tracker.as_ref(),
        )
    };

    loop {
        let next_deadline = deferred.next_deadline();
        tokio::select! {
            biased; Ok(()) | Err(_) = abort_rx.recv() => {
                log::debug!("stopping packet processing");
                break Ok(EgressResult { pktap_stream, classifier });
            }
            Ok(()) = classifier.updates.changed(), if !deferred.is_empty() => {
                deferred.retry(Instant::now(), &classifier.classify, &mut send);
            }
            () = sleep_until_deadline(next_deadline), if next_deadline.is_some() => {
                deferred.retry(Instant::now(), &classifier.classify, &mut send);
            }
            packet = pktap_stream.next() => {
                let packet = packet.ok_or_else(|| {
                    log::debug!("packet stream closed");
                    Error::PktapStreamStopped
                })??;

                let now = Instant::now();
                let decision = (classifier.classify)(&packet);

                // If the new packet was classified using updated state, the deferred packets
                // could be decided too. They must go first, since they may belong to the same
                // flow. `updates` is guaranteed to have changed by now if the state did.
                if !deferred.is_empty() && classifier.updates.has_changed().unwrap_or(false) {
                    classifier.updates.mark_unchanged();
                    deferred.retry(now, &classifier.classify, &mut send);
                }

                match decision {
                    RoutingDecision::Defer => {
                        log::trace!("Deferring packet from pid {}", packet.header.pth_pid);
                        deferred.push(now, packet, &mut send);
                    }
                    decision => send(decision, packet),
                }
            }
        }
    }
}

fn send_packet(
    decision: RoutingDecision,
    packet: &mut PktapPacket,
    default_interface: &DefaultInterface,
    default_write: &mut bpf::WriteHalf,
    vpn_interface: &VpnInterface,
    connection_tracker: &Mutex<ConnectionTracker>,
) {
    match decision {
        RoutingDecision::DefaultInterface => match packet.ip.header.version() {
            4 => {
                let Some(ref addrs) = default_interface.v4_addrs else {
                    log::trace!("dropping IPv4 packet since there's no default route");
                    return;
                };
                let Some(source) = packet.ip.source() else {
                    log::error!("dropping invalid IPv4 packet");
                    return;
                };
                if !source_is_allowed(
                    source,
                    vpn_interface.v4_address.map(IpAddr::from),
                    addrs.source_ip.into(),
                ) {
                    return;
                }
                rewrite_and_forward_excluded(
                    packet,
                    ConnectionMetadata {
                        source,
                        gateway: addrs.gateway_address,
                    },
                    addrs.source_ip.into(),
                    default_write,
                    connection_tracker,
                );
            }
            6 => {
                let Some(ref addrs) = default_interface.v6_addrs else {
                    log::trace!("dropping IPv6 packet since there's no default route");
                    return;
                };
                let Some(source) = packet.ip.source() else {
                    log::error!("dropping invalid IPv6 packet");
                    return;
                };
                if !source_is_allowed(
                    source,
                    vpn_interface.v6_address.map(IpAddr::from),
                    addrs.source_ip.into(),
                ) {
                    return;
                }
                rewrite_and_forward_excluded(
                    packet,
                    ConnectionMetadata {
                        source,
                        gateway: addrs.gateway_address,
                    },
                    addrs.source_ip.into(),
                    default_write,
                    connection_tracker,
                );
            }
            other => log::error!("unknown IP version: {other}"),
        },
        RoutingDecision::VpnTunnel => {
            let tunnel_address = match packet.ip.header.version() {
                4 => vpn_interface.v4_address.map(IpAddr::from),
                6 => vpn_interface.v6_address.map(IpAddr::from),
                other => {
                    log::error!("unknown IP version: {other}");
                    return;
                }
            };
            let Some(tunnel_address) = tunnel_address else {
                log::trace!("dropping packet since there's no matching tun address");
                return;
            };
            if packet.ip.source() != Some(tunnel_address) {
                return;
            }
            if !rewrite_address(
                &mut packet.ip,
                Direction::Source,
                tunnel_address,
                tunnel_address,
            ) {
                log::trace!("Failed to prepare packet for VPN tunnel");
                return;
            }
            send_to_tunnel(vpn_interface, packet.ip.as_bytes());
        }
        RoutingDecision::Drop => {
            log::trace!("Dropped packet from pid {}", packet.header.pth_pid);
        }
        RoutingDecision::Defer => {
            log::error!(
                "Dropped packet from pid {}: decision was never made",
                packet.header.pth_pid
            );
        }
    }
}

async fn sleep_until_deadline(deadline: Option<Instant>) {
    match deadline {
        Some(deadline) => tokio::time::sleep_until(deadline).await,
        None => std::future::pending().await,
    }
}

/// Packets whose routing decision was [RoutingDecision::Defer], in the order they were sent
struct DeferredPackets<T> {
    /// Packets along with the time at which they are given up on
    packets: VecDeque<(Instant, T)>,
}

impl<T> Default for DeferredPackets<T> {
    fn default() -> Self {
        Self {
            packets: VecDeque::new(),
        }
    }
}

impl<T> DeferredPackets<T> {
    fn is_empty(&self) -> bool {
        self.packets.is_empty()
    }

    /// Return when the oldest packet should be given up on
    fn next_deadline(&self) -> Option<Instant> {
        self.packets.front().map(|(deadline, _)| *deadline)
    }

    /// Hold on to `packet` for at most [MAX_DEFER_DURATION]. If [MAX_DEFERRED_PACKETS] are
    /// already held, `packet` is passed to `send` with [RoutingDecision::Drop] instead.
    fn push(&mut self, now: Instant, packet: T, send: &mut impl FnMut(RoutingDecision, T)) {
        if self.packets.len() >= MAX_DEFERRED_PACKETS {
            send(RoutingDecision::Drop, packet);
            return;
        }
        self.packets.push_back((now + MAX_DEFER_DURATION, packet));
    }

    /// Classify all held packets again, in order. Pass those that can now be decided, and those
    /// held past their deadline, to `send`. The latter are dropped.
    fn retry(
        &mut self,
        now: Instant,
        classify: impl Fn(&T) -> RoutingDecision,
        send: &mut impl FnMut(RoutingDecision, T),
    ) {
        let mut still_deferred = VecDeque::new();
        for (deadline, packet) in self.packets.drain(..) {
            match classify(&packet) {
                RoutingDecision::Defer if now < deadline => {
                    still_deferred.push_back((deadline, packet))
                }
                RoutingDecision::Defer => send(RoutingDecision::Drop, packet),
                decision => send(decision, packet),
            }
        }
        self.packets = still_deferred;
    }
}

#[derive(Clone, Copy)]
struct ConnectionMetadata {
    source: IpAddr,
    gateway: talpid_routing::MacAddress,
}

fn source_is_allowed(source: IpAddr, vpn_address: Option<IpAddr>, physical: IpAddr) -> bool {
    source == physical || vpn_address == Some(source)
}

fn rewrite_and_forward_excluded(
    packet: &mut PktapPacket,
    metadata: ConnectionMetadata,
    physical_address: IpAddr,
    default_write: &mut bpf::WriteHalf,
    connection_tracker: &Mutex<ConnectionTracker>,
) {
    if !rewrite_address(
        &mut packet.ip,
        Direction::Source,
        metadata.source,
        physical_address,
    ) {
        log::trace!("Failed to prepare packet for default interface");
        return;
    }
    connection_tracker
        .lock()
        .unwrap()
        .track_outbound(packet.ip.as_bytes());
    if let Err(error) = write_ethernet_frame(default_write, metadata.gateway, &packet.ip) {
        log::error!("Failed to forward to default device: {error}");
    }
}

fn write_ethernet_frame(
    writer: &mut bpf::WriteHalf,
    gateway: talpid_routing::MacAddress,
    ip: &Packet<Ip>,
) -> std::io::Result<()> {
    let ethertype = match ip.header.version() {
        4 => ETHERTYPE_IPV4,
        6 => ETHERTYPE_IPV6,
        version => {
            return Err(std::io::Error::new(
                std::io::ErrorKind::InvalidData,
                format!("unknown IP version: {version}"),
            ));
        }
    };
    let mut header = [0u8; ETHERNET_HEADER_LEN];
    header[..6].copy_from_slice(&gateway.into_bytes());
    header[12..14].copy_from_slice(&ethertype.to_be_bytes());
    let frame_len = header.len() + ip.as_bytes().len();
    let written = writer.write_vectored(&[
        std::io::IoSlice::new(&header),
        std::io::IoSlice::new(ip.as_bytes()),
    ])?;
    if written != frame_len {
        return Err(std::io::Error::new(
            std::io::ErrorKind::WriteZero,
            format!("partial frame written: {written} of {frame_len} bytes"),
        ));
    }
    Ok(())
}

fn send_to_tunnel(vpn_interface: &VpnInterface, packet: &[u8]) {
    if let Err(error) = vpn_interface.packet_redirect.send_to_tunnel(packet) {
        log::trace!(
            "Failed to forward to VPN tunnel: {error}, size: {}",
            packet.len()
        );
    }
}

fn handle_incoming_data(
    vpn_interface: &VpnInterface,
    payload: &[u8],
    connection_tracker: &Mutex<ConnectionTracker>,
) {
    let Some(header) = payload.first_chunk::<ETHERNET_HEADER_LEN>() else {
        log::trace!("discarding incomplete Ethernet frame");
        return;
    };
    let ethertype = u16::from_be_bytes([header[12], header[13]]);
    let (version, vpn_addr) = match ethertype {
        ETHERTYPE_IPV4 => (4, vpn_interface.v4_address.map(IpAddr::from)),
        ETHERTYPE_IPV6 => (6, vpn_interface.v6_address.map(IpAddr::from)),
        other => {
            log::trace!("discarding non-IP frame: {other}");
            return;
        }
    };
    let Some(vpn_addr) = vpn_addr else {
        log::trace!("discarding incoming IP packet: no matching tun address");
        return;
    };
    let Ok(ip) = Packet::copy_from(&payload[ETHERNET_HEADER_LEN..]).try_into_ip() else {
        log::trace!("discarding malformed IP packet");
        return;
    };
    if ip.header.version() != version {
        log::trace!("discarding packet with mismatched EtherType");
        return;
    }
    handle_incoming_packet(
        &vpn_interface.packet_redirect,
        ip,
        vpn_addr,
        connection_tracker,
    );
}

fn handle_incoming_packet(
    packet_redirect: &PacketRedirect,
    mut ip: Packet<Ip>,
    vpn_addr: IpAddr,
    connection_tracker: &Mutex<ConnectionTracker>,
) {
    let Some(physical_address) = ip.destination() else {
        return;
    };
    if physical_address == vpn_addr {
        log::trace!("Dropping packet to VPN IP on default interface");
        return;
    }
    if ip.source().is_none_or(is_private_ip) {
        return;
    }
    if !connection_tracker
        .lock()
        .unwrap()
        .is_return_traffic(ip.as_bytes())
    {
        log::trace!("Dropping packet not associated with an excluded flow");
        return;
    }
    if !rewrite_address(&mut ip, Direction::Destination, physical_address, vpn_addr) {
        log::trace!("Failed to prepare return packet");
        return;
    }

    if let Err(error) = packet_redirect.send_to_tun(ip.as_bytes()) {
        log::trace!("Failed to redirect incoming packet: {error}");
    }
}

fn is_private_ip(ip: IpAddr) -> bool {
    ALLOWED_LAN_NETS
        .iter()
        .chain(ALLOWED_LAN_MULTICAST_NETS.iter())
        .any(|net| net.contains(ip))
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
        .map_err(Error::CaptureTunnelDevice)?;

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

pub struct PktapPacket {
    pub header: pktap_header,
    pub ip: Packet<Ip>,
}

impl std::fmt::Debug for PktapPacket {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("PktapPacket")
            .field("header", &self.header)
            .field("ip", &self.ip.as_bytes())
            .finish()
    }
}

impl PacketCodec for PktapCodec {
    type Item = Option<PktapPacket>;

    fn decode(&mut self, packet: pcap::Packet<'_>) -> Self::Item {
        if packet.data.len() < std::mem::size_of::<pktap_header>() {
            return None;
        }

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
        if header.pth_flags & PTH_FLAG_DIR_OUT == 0 {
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

        let (raw_family, payload) = data.split_first_chunk()?;
        let version = match i32::from_ne_bytes(*raw_family) {
            AF_INET => 4,
            AF_INET6 => 6,
            _ => return None,
        };
        let ip = Packet::copy_from(payload).try_into_ip().ok()?;
        if ip.header.version() != version {
            return None;
        }

        Some(PktapPacket {
            header: header.to_owned(),
            ip,
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::net::SocketAddr;
    use talpid_netstack::packet::test_utils::{checksums_are_valid, udp_packet};
    use talpid_tunnel::split_tunnel::packet_redirect;

    /// A deferred packet: the pid that sent it, and a sequence number
    type FakePacket = (i32, u32);

    /// Classify packets from pids in `known` as [RoutingDecision::VpnTunnel], and defer the rest
    fn classify_known(known: &[i32]) -> impl Fn(&FakePacket) -> RoutingDecision {
        move |(pid, _)| {
            if known.contains(pid) {
                RoutingDecision::VpnTunnel
            } else {
                RoutingDecision::Defer
            }
        }
    }

    /// Retry `deferred` and return the sequence numbers that were sent, and those that were
    /// dropped
    fn retry(
        deferred: &mut DeferredPackets<FakePacket>,
        now: Instant,
        known: &[i32],
    ) -> (Vec<u32>, Vec<u32>) {
        let (mut sent, mut dropped) = (vec![], vec![]);
        deferred.retry(now, classify_known(known), &mut |decision, (_, seq)| {
            match decision {
                RoutingDecision::Drop => dropped.push(seq),
                _ => sent.push(seq),
            }
        });
        (sent, dropped)
    }

    fn push(deferred: &mut DeferredPackets<FakePacket>, now: Instant, packet: FakePacket) {
        deferred.push(now, packet, &mut |_, _| panic!("unexpected drop"));
    }

    #[test]
    fn deferred_packets_are_sent_in_order_once_known() {
        let now = Instant::now();
        let mut deferred = DeferredPackets::default();
        push(&mut deferred, now, (1, 0));
        push(&mut deferred, now, (2, 1));
        push(&mut deferred, now, (1, 2));

        assert_eq!(retry(&mut deferred, now, &[]), (vec![], vec![]));
        assert_eq!(retry(&mut deferred, now, &[1]), (vec![0, 2], vec![]));
        assert_eq!(deferred.packets.len(), 1);
        assert_eq!(retry(&mut deferred, now, &[1, 2]), (vec![1], vec![]));
        assert!(deferred.is_empty());
    }

    #[test]
    fn deferred_packets_are_dropped_after_deadline() {
        let now = Instant::now();
        let mut deferred = DeferredPackets::default();
        push(&mut deferred, now, (1, 0));
        push(&mut deferred, now + MAX_DEFER_DURATION / 2, (1, 1));
        assert_eq!(deferred.next_deadline(), Some(now + MAX_DEFER_DURATION));

        assert_eq!(
            retry(&mut deferred, now + MAX_DEFER_DURATION, &[]),
            (vec![], vec![0])
        );
        assert_eq!(
            deferred.next_deadline(),
            Some(now + MAX_DEFER_DURATION / 2 + MAX_DEFER_DURATION)
        );
        // A packet that can be decided is sent even after its deadline
        assert_eq!(
            retry(&mut deferred, now + 2 * MAX_DEFER_DURATION, &[1]),
            (vec![1], vec![])
        );
    }

    #[test]
    fn deferred_packets_beyond_limit_are_dropped() {
        let now = Instant::now();
        let mut deferred = DeferredPackets::default();
        for seq in 0..MAX_DEFERRED_PACKETS {
            push(&mut deferred, now, (1, u32::try_from(seq).unwrap()));
        }
        let mut dropped = None;
        deferred.push(now, (1, u32::MAX), &mut |decision, packet| {
            dropped = Some((decision, packet))
        });
        assert!(matches!(dropped, Some((RoutingDecision::Drop, (1, u32::MAX)))));
        assert_eq!(deferred.packets.len(), MAX_DEFERRED_PACKETS);
    }

    #[test]
    fn return_traffic_is_redirected_to_vpn_address() {
        let cases: [(IpAddr, IpAddr, IpAddr); 2] = [
            (
                "10.64.0.2".parse().unwrap(),
                "192.168.1.2".parse().unwrap(),
                "1.1.1.1".parse().unwrap(),
            ),
            (
                "fd00::2".parse().unwrap(),
                "2001:db8:1::2".parse().unwrap(),
                "2606:4700:4700::1111".parse().unwrap(),
            ),
        ];

        for (vpn_addr, physical_addr, remote_addr) in cases {
            let (redirect, mut receiver) = packet_redirect();
            let tracker = Mutex::new(ConnectionTracker::default());
            let local = SocketAddr::new(physical_addr, 49152);
            let remote = SocketAddr::new(remote_addr, 53);

            let outbound = udp_packet(local, remote, b"request");
            tracker.lock().unwrap().track_outbound(outbound.as_bytes());
            let inbound = udp_packet(remote, local, b"response");

            handle_incoming_packet(&redirect, inbound, vpn_addr, &tracker);

            let redirected = receiver.tun_packets.try_recv().unwrap();
            let redirected = Packet::from_bytes(redirected).try_into_ip().unwrap();
            assert_eq!(redirected.destination(), Some(vpn_addr));
            assert_eq!(redirected.source(), Some(remote_addr));
            assert!(checksums_are_valid(&redirected));
        }
    }
}
