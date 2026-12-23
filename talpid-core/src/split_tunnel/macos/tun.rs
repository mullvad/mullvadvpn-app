//! Decide whether packets routed to the VPN tunnel interface enter the VPN or use the default
//! interface. Physical ingress is admitted only for flows observed on excluded applications.
//! Flows are tracked after source NAT and matched before destination NAT.

use super::{
    bindings::{PTH_FLAG_DIR_OUT, pktap_header},
    bpf,
    default::DefaultInterface,
};
use futures::{Stream, StreamExt};
use libc::{AF_INET, AF_INET6};
use pcap::PacketCodec;
use pnet_packet::{
    MutablePacket, Packet,
    ethernet::{EtherTypes, MutableEthernetPacket},
    icmpv6::MutableIcmpv6Packet,
    ip::IpNextHeaderProtocols,
    ipv4::{Ipv4Flags, MutableIpv4Packet},
    ipv6::MutableIpv6Packet,
    tcp::MutableTcpPacket,
    udp::MutableUdpPacket,
};
use std::{
    ffi::c_uint,
    io::Write,
    net::{IpAddr, Ipv4Addr, Ipv6Addr},
    sync::{Arc, Mutex},
};
use talpid_netstack::connection_tracker::ConnectionTracker;
use talpid_tunnel::split_tunnel::{PacketRedirect, RedirectGuard};
use talpid_types::net::{ALLOWED_LAN_MULTICAST_NETS, ALLOWED_LAN_NETS};
use tokio::{io::AsyncReadExt, sync::broadcast};

const DEFAULT_BUFFER_SIZE: c_uint = 16 * 1024 * 1024;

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
    /// well as the function used to classify packets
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
            egress_completion.classify,
        );
        drop(self.redirect_guard);
        handle
    }
}

/// Handle all packets routed to the VPN tunnel interface using `classify`.
///
/// # Note
///
/// `classify` receives an Ethernet frame. The Ethernet header is not valid at this point, however.
/// Only the IP header and payload are.
pub fn create_split_tunnel(
    default_interface: DefaultInterface,
    vpn_interface: VpnInterface,
    classify: ClassifyFn,
) -> Result<SplitTunnelHandle, Error> {
    let pktap_stream = capture_outbound_packets(&vpn_interface.name)?;
    redirect_packets_for_pktap_stream(
        Box::pin(pktap_stream),
        default_interface,
        vpn_interface,
        classify,
    )
}

type PktapStream = std::pin::Pin<Box<dyn Stream<Item = Result<PktapPacket, Error>> + Send>>;
/// A function that is used to classify whether packets should be VPN-tunneled or excluded
type ClassifyFn = Box<dyn Fn(&PktapPacket) -> RoutingDecision + Send>;

/// Monitor outgoing traffic on the VPN tunnel interface using `pktap_stream`. A routing decision
/// is made for each packet using `classify`. Based on this, a packet is passed on to the VPN
/// tunnel, forced out on `default_interface`, or dropped.
///
/// # Note
///
/// `classify` receives an Ethernet frame. The Ethernet header is not valid at this point, however.
/// Only the IP header and payload are.
fn redirect_packets_for_pktap_stream(
    pktap_stream: PktapStream,
    default_interface: DefaultInterface,
    vpn_interface: VpnInterface,
    classify: ClassifyFn,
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
        classify,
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
    classify: ClassifyFn,
}

/// Read outgoing packets and send them out on either the default interface or VPN interface,
/// based on the result of `classify`.
async fn run_egress_task(
    mut pktap_stream: PktapStream,
    classify: ClassifyFn,
    default_interface: DefaultInterface,
    mut default_write: bpf::WriteHalf,
    vpn_interface: VpnInterface,
    connection_tracker: Arc<Mutex<ConnectionTracker>>,
    mut abort_rx: broadcast::Receiver<()>,
) -> Result<EgressResult, Error> {
    loop {
        tokio::select! {
            biased; Ok(()) | Err(_) = abort_rx.recv() => {
                log::debug!("stopping packet processing");
                break Ok(EgressResult { pktap_stream, classify });
            }
            packet = pktap_stream.next() => {
                let mut packet = packet.ok_or_else(|| {
                    log::debug!("packet stream closed");
                    Error::PktapStreamStopped
                })??;

                classify_and_send(
                    &classify,
                    &mut packet,
                    &default_interface,
                    &mut default_write,
                    &vpn_interface,
                    connection_tracker.as_ref(),
                )
            }
        }
    }
}

fn classify_and_send(
    classify: &ClassifyFn,
    packet: &mut PktapPacket,
    default_interface: &DefaultInterface,
    default_write: &mut bpf::WriteHalf,
    vpn_interface: &VpnInterface,
    connection_tracker: &Mutex<ConnectionTracker>,
) {
    match classify(packet) {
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
                if let Some(vpn_v4) = vpn_interface.v4_address {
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
                connection_tracker
                    .lock()
                    .unwrap()
                    .track_outbound(ip.packet());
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
                if let Some(vpn_v6) = vpn_interface.v6_address {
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
                connection_tracker
                    .lock()
                    .unwrap()
                    .track_outbound(ip.packet());
                if let Err(error) = default_write.write(packet.frame.packet()) {
                    log::error!("Failed to forward to default device: {error}");
                }
            }
            other => log::error!("unknown ethertype: {other}"),
        },
        RoutingDecision::VpnTunnel => {
            match packet.frame.get_ethertype() {
                EtherTypes::Ipv4 => {
                    let Some(addr) = vpn_interface.v4_address else {
                        log::trace!("dropping IPv4 packet since there's no tun route");
                        return;
                    };
                    let Some(mut ip) = MutableIpv4Packet::new(packet.frame.payload_mut()) else {
                        log::error!("dropping invalid IPv4 packet");
                        return;
                    };
                    if ip.get_source() != addr {
                        // Drop packet from invalid source
                        return;
                    }
                    fix_ipv4_checksums(&mut ip, Some(addr), None);
                    send_to_tunnel(vpn_interface, packet.frame.payload());
                }
                EtherTypes::Ipv6 => {
                    let Some(addr) = vpn_interface.v6_address else {
                        log::trace!("dropping IPv6 packet since there's no tun route");
                        return;
                    };
                    let Some(mut ip) = MutableIpv6Packet::new(packet.frame.payload_mut()) else {
                        log::error!("dropping invalid IPv6 packet");
                        return;
                    };
                    if ip.get_source() != addr {
                        // Drop packet from invalid source
                        return;
                    }
                    fix_ipv6_checksums(&mut ip, Some(addr), None);
                    send_to_tunnel(vpn_interface, packet.frame.payload());
                }
                other => log::error!("unknown ethertype: {other}"),
            }
        }
        RoutingDecision::Drop => {
            log::trace!("Dropped packet from pid {}", packet.header.pth_pid);
        }
    }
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
    payload: &mut [u8],
    connection_tracker: &Mutex<ConnectionTracker>,
) {
    let Some(mut frame) = MutableEthernetPacket::new(payload) else {
        log::trace!("discarding non-Ethernet frame");
        return;
    };

    match frame.get_ethertype() {
        EtherTypes::Ipv4 => {
            let Some(vpn_addr) = vpn_interface.v4_address else {
                log::trace!("discarding incoming IPv4 packet: no tun V4 addr");
                return;
            };
            let Some(ip) = MutableIpv4Packet::new(frame.payload_mut()) else {
                log::trace!("discarding non-IPv4 packet");
                return;
            };
            handle_incoming_data_v4(
                &vpn_interface.packet_redirect,
                ip,
                vpn_addr,
                connection_tracker,
            );
        }
        EtherTypes::Ipv6 => {
            let Some(vpn_addr) = vpn_interface.v6_address else {
                log::trace!("discarding incoming IPv6 packet: no tun V6 addr");
                return;
            };
            let Some(ip) = MutableIpv6Packet::new(frame.payload_mut()) else {
                log::trace!("discarding non-IPv6 packet");
                return;
            };
            handle_incoming_data_v6(
                &vpn_interface.packet_redirect,
                ip,
                vpn_addr,
                connection_tracker,
            );
        }
        ethertype => {
            log::trace!("discarding non-IP frame: {ethertype}");
        }
    }
}

fn handle_incoming_data_v4(
    packet_redirect: &PacketRedirect,
    mut ip: MutableIpv4Packet<'_>,
    vpn_addr: Ipv4Addr,
    connection_tracker: &Mutex<ConnectionTracker>,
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
    if !connection_tracker
        .lock()
        .unwrap()
        .is_return_traffic(ip.packet())
    {
        log::trace!("Dropping packet not associated with an excluded flow");
        return;
    }

    fix_ipv4_checksums(&mut ip, None, Some(vpn_addr));

    if let Err(error) = packet_redirect.send_to_tun(ip.packet()) {
        log::trace!("Failed to redirect incoming IPv4 packet: {error}");
    }
}

fn handle_incoming_data_v6(
    packet_redirect: &PacketRedirect,
    mut ip: MutableIpv6Packet<'_>,
    vpn_addr: Ipv6Addr,
    connection_tracker: &Mutex<ConnectionTracker>,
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
    if !connection_tracker
        .lock()
        .unwrap()
        .is_return_traffic(ip.packet())
    {
        log::trace!("Dropping packet not associated with an excluded flow");
        return;
    }

    fix_ipv6_checksums(&mut ip, None, Some(vpn_addr));

    if let Err(error) = packet_redirect.send_to_tun(ip.packet()) {
        log::trace!("Failed to redirect incoming IPv6 packet: {error}");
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
    let old_source = ip.get_source();
    let old_destination = ip.get_destination();

    // Update source and update checksums
    if let Some(source_ip) = new_source {
        ip.set_source(source_ip);
    }
    if let Some(dest_ip) = new_destination {
        ip.set_destination(dest_ip);
    }

    let source_ip = ip.get_source();
    let destination_ip = ip.get_destination();
    let more_fragments = ip.get_flags() & Ipv4Flags::MoreFragments != 0;

    if ip.get_fragment_offset() == 0 {
        match ip.get_next_level_protocol() {
            IpNextHeaderProtocols::Tcp
                if let Some(mut tcp) = MutableTcpPacket::new(ip.payload_mut()) =>
            {
                if more_fragments {
                    let checksum = update_ipv4_checksum_for_addresses(
                        tcp.get_checksum(),
                        [old_source, old_destination],
                        [source_ip, destination_ip],
                    );
                    tcp.set_checksum(checksum);
                } else {
                    tcp.set_checksum(pnet_packet::tcp::ipv4_checksum(
                        &tcp.to_immutable(),
                        &source_ip,
                        &destination_ip,
                    ));
                }
            }
            IpNextHeaderProtocols::Udp
                if let Some(mut udp) = MutableUdpPacket::new(ip.payload_mut()) =>
            {
                if more_fragments {
                    update_ipv4_udp_fragment_checksum(
                        &mut udp,
                        [old_source, old_destination],
                        [source_ip, destination_ip],
                    );
                } else if udp.get_checksum() != 0 {
                    let checksum = pnet_packet::udp::ipv4_checksum(
                        &udp.to_immutable(),
                        &source_ip,
                        &destination_ip,
                    );
                    // A computed zero checksum is transmitted as all ones.
                    udp.set_checksum(if checksum == 0 { u16::MAX } else { checksum });
                }
            }
            _ => (),
        }
    }

    ip.set_checksum(pnet_packet::ipv4::checksum(&ip.to_immutable()));
}

/// Incrementally update an IPv4 transport checksum for an address change.
fn update_ipv4_checksum_for_addresses(
    checksum: u16,
    old_addresses: [Ipv4Addr; 2],
    new_addresses: [Ipv4Addr; 2],
) -> u16 {
    if old_addresses == new_addresses {
        return checksum;
    }

    let old_addresses = old_addresses.map(|addr| addr.octets());
    let new_addresses = new_addresses.map(|addr| addr.octets());
    let checksum = internet_checksum::update(
        checksum.to_be_bytes(),
        old_addresses.as_flattened(),
        new_addresses.as_flattened(),
    );
    u16::from_be_bytes(checksum)
}

/// Update the UDP checksum for the address change, since the first fragment does
/// not contain the whole datagram.
fn update_ipv4_udp_fragment_checksum(
    udp: &mut MutableUdpPacket<'_>,
    old_addresses: [Ipv4Addr; 2],
    new_addresses: [Ipv4Addr; 2],
) {
    let checksum = udp.get_checksum();
    // IPv4 UDP uses a zero checksum to indicate that no checksum was sent.
    if checksum == 0 {
        return;
    }

    let checksum = update_ipv4_checksum_for_addresses(checksum, old_addresses, new_addresses);
    // A computed zero checksum is transmitted as all ones.
    udp.set_checksum(if checksum == 0 { u16::MAX } else { checksum });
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
        IpNextHeaderProtocols::Icmpv6
            if let Some(mut icmp) = MutableIcmpv6Packet::new(ip.payload_mut()) =>
        {
            icmp.set_checksum(pnet_packet::icmpv6::checksum(
                &icmp.to_immutable(),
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

#[cfg(test)]
mod tests {
    use super::*;
    use pnet_packet::{
        ip::IpNextHeaderProtocol,
        tcp::{TcpPacket, ipv4_checksum as tcp_ipv4_checksum},
        udp::{UdpPacket, ipv4_checksum as udp_ipv4_checksum},
    };

    const SOURCE: Ipv4Addr = Ipv4Addr::new(192, 0, 2, 1);
    const DESTINATION: Ipv4Addr = Ipv4Addr::new(198, 51, 100, 2);
    const REWRITTEN_ADDRESS: Ipv4Addr = Ipv4Addr::new(203, 0, 113, 3);
    const UDP_FIRST_FRAGMENT_LEN: usize = 16;
    const TCP_FIRST_FRAGMENT_LEN: usize = 24;

    fn udp_datagram() -> [u8; 32] {
        let mut datagram = [0; 32];
        let len = datagram.len() as u16;
        let mut udp = MutableUdpPacket::new(&mut datagram).unwrap();
        udp.set_source(12345);
        udp.set_destination(23456);
        udp.set_length(len);
        udp.set_payload(&[0x5a; 24]);
        let checksum = udp_ipv4_checksum(&udp.to_immutable(), &SOURCE, &DESTINATION);
        assert_ne!(checksum, 0);
        udp.set_checksum(checksum);
        datagram
    }

    fn tcp_segment() -> [u8; 48] {
        let mut segment = [0; 48];
        let mut tcp = MutableTcpPacket::new(&mut segment).unwrap();
        tcp.set_source(12345);
        tcp.set_destination(443);
        tcp.set_sequence(0x0102_0304);
        tcp.set_acknowledgement(0x0506_0708);
        tcp.set_data_offset(5);
        tcp.set_window(65535);
        tcp.set_payload(&[0x5a; 28]);
        let checksum = tcp_ipv4_checksum(&tcp.to_immutable(), &SOURCE, &DESTINATION);
        assert_ne!(checksum, 0);
        tcp.set_checksum(checksum);
        segment
    }

    fn ipv4_fragment(
        protocol: IpNextHeaderProtocol,
        payload: &[u8],
        offset: u16,
        more_fragments: bool,
    ) -> MutableIpv4Packet<'static> {
        let len = MutableIpv4Packet::minimum_packet_size() + payload.len();
        let mut ip = MutableIpv4Packet::owned(vec![0; len]).unwrap();
        ip.set_version(4);
        ip.set_header_length(5);
        ip.set_total_length(len as u16);
        ip.set_identification(42);
        ip.set_fragment_offset(offset);
        if more_fragments {
            ip.set_flags(Ipv4Flags::MoreFragments);
        }
        ip.set_ttl(64);
        ip.set_next_level_protocol(protocol);
        ip.set_source(SOURCE);
        ip.set_destination(DESTINATION);
        ip.set_payload(payload);
        ip
    }

    fn udp_datagram_with_zero_checksum_for(source: Ipv4Addr, destination: Ipv4Addr) -> [u8; 32] {
        let mut datagram = udp_datagram();
        // Choose a payload word that makes the RFC 1071 checksum zero for `(source, destination)`.
        datagram[30..].fill(0);
        let word = udp_ipv4_checksum(&UdpPacket::new(&datagram).unwrap(), &source, &destination);
        datagram[30..].copy_from_slice(&word.to_be_bytes());
        assert_eq!(
            udp_ipv4_checksum(&UdpPacket::new(&datagram).unwrap(), &source, &destination),
            0
        );
        datagram
    }

    fn tcp_segment_with_zero_checksum_for(source: Ipv4Addr, destination: Ipv4Addr) -> [u8; 48] {
        let mut segment = tcp_segment();
        // Choose a payload word that makes the RFC 1071 checksum zero for `(source, destination)`.
        segment[46..].fill(0);
        let word = tcp_ipv4_checksum(&TcpPacket::new(&segment).unwrap(), &source, &destination);
        segment[46..].copy_from_slice(&word.to_be_bytes());
        assert_eq!(
            tcp_ipv4_checksum(&TcpPacket::new(&segment).unwrap(), &source, &destination),
            0
        );
        segment
    }

    #[test]
    fn rewrites_first_udp_fragment_checksum() {
        let datagram = udp_datagram();
        for (new_source, new_destination) in [
            (Some(REWRITTEN_ADDRESS), None),
            (None, Some(REWRITTEN_ADDRESS)),
            (None, None),
        ] {
            let mut first = ipv4_fragment(
                IpNextHeaderProtocols::Udp,
                &datagram[..UDP_FIRST_FRAGMENT_LEN],
                0,
                true,
            );
            fix_ipv4_checksums(&mut first, new_source, new_destination);

            let source = new_source.unwrap_or(SOURCE);
            let destination = new_destination.unwrap_or(DESTINATION);
            assert_eq!(first.get_source(), source);
            assert_eq!(first.get_destination(), destination);
            assert_eq!(
                first.get_checksum(),
                pnet_packet::ipv4::checksum(&first.to_immutable())
            );
            let expected =
                udp_ipv4_checksum(&UdpPacket::new(&datagram).unwrap(), &source, &destination);
            assert_eq!(
                UdpPacket::new(first.payload()).unwrap().get_checksum(),
                expected
            );
            assert_eq!(&first.payload()[..6], &datagram[..6]);
            assert_eq!(&first.payload()[8..], &datagram[8..UDP_FIRST_FRAGMENT_LEN]);
        }
    }

    #[test]
    fn preserves_non_initial_udp_fragment_payload() {
        let datagram = udp_datagram();
        let payload = &datagram[UDP_FIRST_FRAGMENT_LEN..];
        for (more_fragments, new_source, new_destination) in [
            (true, Some(REWRITTEN_ADDRESS), None),
            (false, Some(REWRITTEN_ADDRESS), None),
            (false, None, Some(REWRITTEN_ADDRESS)),
        ] {
            let mut fragment = ipv4_fragment(
                IpNextHeaderProtocols::Udp,
                payload,
                (UDP_FIRST_FRAGMENT_LEN / 8) as u16,
                more_fragments,
            );
            fix_ipv4_checksums(&mut fragment, new_source, new_destination);

            assert_eq!(fragment.get_source(), new_source.unwrap_or(SOURCE));
            assert_eq!(
                fragment.get_destination(),
                new_destination.unwrap_or(DESTINATION)
            );
            assert_eq!(
                fragment.get_checksum(),
                pnet_packet::ipv4::checksum(&fragment.to_immutable())
            );
            assert_eq!(fragment.payload(), payload);
        }
    }

    #[test]
    fn preserves_absent_udp_checksum() {
        let mut datagram = udp_datagram();
        MutableUdpPacket::new(&mut datagram)
            .unwrap()
            .set_checksum(0);

        for (payload, more_fragments) in [
            (&datagram[..UDP_FIRST_FRAGMENT_LEN], true),
            (&datagram[..], false),
        ] {
            let mut packet = ipv4_fragment(IpNextHeaderProtocols::Udp, payload, 0, more_fragments);
            fix_ipv4_checksums(&mut packet, Some(REWRITTEN_ADDRESS), None);

            assert_eq!(UdpPacket::new(packet.payload()).unwrap().get_checksum(), 0);
        }
    }

    #[test]
    fn encodes_a_computed_zero_udp_checksum_as_all_ones() {
        let mut datagram = udp_datagram_with_zero_checksum_for(REWRITTEN_ADDRESS, DESTINATION);
        let mut udp = MutableUdpPacket::new(&mut datagram).unwrap();
        let checksum = udp_ipv4_checksum(&udp.to_immutable(), &SOURCE, &DESTINATION);
        assert_ne!(checksum, 0);
        udp.set_checksum(checksum);

        for (payload, more_fragments) in [
            (&datagram[..UDP_FIRST_FRAGMENT_LEN], true),
            (&datagram[..], false),
        ] {
            let mut packet = ipv4_fragment(IpNextHeaderProtocols::Udp, payload, 0, more_fragments);
            fix_ipv4_checksums(&mut packet, Some(REWRITTEN_ADDRESS), None);
            assert_eq!(
                UdpPacket::new(packet.payload()).unwrap().get_checksum(),
                u16::MAX
            );
        }
    }

    #[test]
    fn rewrites_first_udp_fragment_starting_from_all_ones_checksum() {
        let mut datagram = udp_datagram_with_zero_checksum_for(SOURCE, DESTINATION);
        MutableUdpPacket::new(&mut datagram)
            .unwrap()
            .set_checksum(u16::MAX);

        let mut unchanged = ipv4_fragment(
            IpNextHeaderProtocols::Udp,
            &datagram[..UDP_FIRST_FRAGMENT_LEN],
            0,
            true,
        );
        fix_ipv4_checksums(&mut unchanged, None, None);
        assert_eq!(
            UdpPacket::new(unchanged.payload()).unwrap().get_checksum(),
            u16::MAX
        );

        let mut rewritten = ipv4_fragment(
            IpNextHeaderProtocols::Udp,
            &datagram[..UDP_FIRST_FRAGMENT_LEN],
            0,
            true,
        );
        fix_ipv4_checksums(&mut rewritten, Some(REWRITTEN_ADDRESS), None);
        let expected = udp_ipv4_checksum(
            &UdpPacket::new(&datagram).unwrap(),
            &REWRITTEN_ADDRESS,
            &DESTINATION,
        );
        assert_ne!(expected, 0);
        assert_eq!(
            UdpPacket::new(rewritten.payload()).unwrap().get_checksum(),
            expected
        );
    }

    #[test]
    fn rewrites_first_tcp_fragment_and_unfragmented_checksum() {
        let segment = tcp_segment();
        for (payload, more_fragments) in [
            (&segment[..TCP_FIRST_FRAGMENT_LEN], true),
            (&segment[..], false),
        ] {
            for (new_source, new_destination) in [
                (Some(REWRITTEN_ADDRESS), None),
                (None, Some(REWRITTEN_ADDRESS)),
                (None, None),
            ] {
                let mut packet =
                    ipv4_fragment(IpNextHeaderProtocols::Tcp, payload, 0, more_fragments);
                fix_ipv4_checksums(&mut packet, new_source, new_destination);

                let source = new_source.unwrap_or(SOURCE);
                let destination = new_destination.unwrap_or(DESTINATION);
                assert_eq!(packet.get_source(), source);
                assert_eq!(packet.get_destination(), destination);
                assert_eq!(
                    packet.get_checksum(),
                    pnet_packet::ipv4::checksum(&packet.to_immutable())
                );
                let expected =
                    tcp_ipv4_checksum(&TcpPacket::new(&segment).unwrap(), &source, &destination);
                assert_eq!(
                    TcpPacket::new(packet.payload()).unwrap().get_checksum(),
                    expected
                );
                assert_eq!(&packet.payload()[..16], &payload[..16]);
                assert_eq!(&packet.payload()[18..], &payload[18..]);
            }
        }
    }

    #[test]
    fn preserves_non_initial_tcp_fragment_payload() {
        let segment = tcp_segment();
        let payload = &segment[TCP_FIRST_FRAGMENT_LEN..];
        assert!(payload.len() >= MutableTcpPacket::minimum_packet_size());

        for (more_fragments, new_source, new_destination) in [
            (true, Some(REWRITTEN_ADDRESS), None),
            (false, Some(REWRITTEN_ADDRESS), None),
            (false, None, Some(REWRITTEN_ADDRESS)),
        ] {
            let mut fragment = ipv4_fragment(
                IpNextHeaderProtocols::Tcp,
                payload,
                (TCP_FIRST_FRAGMENT_LEN / 8) as u16,
                more_fragments,
            );
            fix_ipv4_checksums(&mut fragment, new_source, new_destination);

            assert_eq!(fragment.get_source(), new_source.unwrap_or(SOURCE));
            assert_eq!(
                fragment.get_destination(),
                new_destination.unwrap_or(DESTINATION)
            );
            assert_eq!(
                fragment.get_checksum(),
                pnet_packet::ipv4::checksum(&fragment.to_immutable())
            );
            assert_eq!(fragment.payload(), payload);
        }
    }

    #[test]
    fn preserves_zero_tcp_checksum_in_first_fragment() {
        let mut to_zero = tcp_segment_with_zero_checksum_for(REWRITTEN_ADDRESS, DESTINATION);
        let initial = tcp_ipv4_checksum(&TcpPacket::new(&to_zero).unwrap(), &SOURCE, &DESTINATION);
        assert_ne!(initial, 0);
        MutableTcpPacket::new(&mut to_zero)
            .unwrap()
            .set_checksum(initial);

        let mut first = ipv4_fragment(
            IpNextHeaderProtocols::Tcp,
            &to_zero[..TCP_FIRST_FRAGMENT_LEN],
            0,
            true,
        );
        fix_ipv4_checksums(&mut first, Some(REWRITTEN_ADDRESS), None);
        assert_eq!(TcpPacket::new(first.payload()).unwrap().get_checksum(), 0);

        let mut from_zero = tcp_segment_with_zero_checksum_for(SOURCE, DESTINATION);
        MutableTcpPacket::new(&mut from_zero)
            .unwrap()
            .set_checksum(0);

        let mut first = ipv4_fragment(
            IpNextHeaderProtocols::Tcp,
            &from_zero[..TCP_FIRST_FRAGMENT_LEN],
            0,
            true,
        );
        fix_ipv4_checksums(&mut first, Some(REWRITTEN_ADDRESS), None);
        let expected = tcp_ipv4_checksum(
            &TcpPacket::new(&from_zero).unwrap(),
            &REWRITTEN_ADDRESS,
            &DESTINATION,
        );
        assert_ne!(expected, 0);
        assert_eq!(
            TcpPacket::new(first.payload()).unwrap().get_checksum(),
            expected
        );
    }
}
