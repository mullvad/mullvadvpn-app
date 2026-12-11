//! Tracks connections originating from the secondary (smoltcp) interface so
//! that the [`IpMuxRecv`](super::ip_mux::IpMuxRecv) can route matching return traffic
//! back to it.

use gotatun::packet::{Ip, IpNextProtocol, Ipv4, Ipv4Header, Ipv6, Tcp, Udp};
use std::{
    collections::{HashMap, HashSet},
    hash::Hash,
    net::IpAddr,
    time::{Duration, Instant},
};
use zerocopy::{FromBytes, IntoBytes};

/// How long before an idle established TCP connection stops being tracked.
///
/// `nf_conntrack_tcp_timeout_established` defaults to 5 days:
/// <https://docs.kernel.org/networking/nf_conntrack-sysctl.html>
const TCP_ESTABLISHED_IDLE_TIMEOUT: Duration = Duration::from_hours(2 * 24);
/// How long before an idle unestablished TCP connection stops being tracked.
///
/// `nf_conntrack_tcp_timeout_syn_sent` defaults to 2 mins:
/// <https://docs.kernel.org/networking/nf_conntrack-sysctl.html>
const TCP_OPENING_IDLE_TIMEOUT: Duration = Duration::from_mins(2);
/// How long before an idle UDP flow stops being tracked.
///
/// On Linux, the default is 30 s before any reply, and 2 mins after:
/// <https://docs.kernel.org/networking/nf_conntrack-sysctl.html>
const UDP_IDLE_TIMEOUT: Duration = Duration::from_mins(2);
/// How long before an idle ICMP flow stops being tracked.
///
/// On Linux, the default is 30 s:
/// <https://docs.kernel.org/networking/nf_conntrack-sysctl.html>
const ICMP_IDLE_TIMEOUT: Duration = Duration::from_mins(1);
const EXPIRATION_SWEEP_INTERVAL: Duration = Duration::from_mins(1);
/// Maximum number of flows tracked for each protocol. Tracking a new flow beyond this forgets the
/// least recently active one.
// HashMap uses hashbrown under the hood. It appears to grow the capacity to the next power of two
// when less than 1/8 capacity is left. Cap the number of connections at 7/8 * 16K instead of 16K
// to avoid wasting ~16K slots near the limit.
const MAX_FLOWS_PER_PROTOCOL: usize = 14336;

/// ICMPv4 echo request `type`.
const ICMPV4_ECHO_REQUEST: u8 = 8;
/// ICMPv4 echo reply `type`.
const ICMPV4_ECHO_REPLY: u8 = 0;
/// ICMPv6 echo request `type`.
const ICMPV6_ECHO_REQUEST: u8 = 128;
/// ICMPv6 echo reply `type`.
const ICMPV6_ECHO_REPLY: u8 = 129;

/// An opaque connection-tracking event produced from a secondary *outbound*
/// packet by [`outbound_conntrack_event`] and applied to the reader-owned
/// [`ConnectionTracker`] via [`ConnectionTracker::apply`].
pub(crate) struct ConnectionTrackerEvent(ConnectionUpdate);

enum ConnectionUpdate {
    TrackTcp(SockAddrPair),
    /// Outbound FIN: our half of the close. The entry is kept until the peer's
    /// half has been seen too, so the closing handshake still reaches smoltcp.
    LocalFin(SockAddrPair),
    /// Outbound RST: the connection is dead immediately.
    UntrackTcp(SockAddrPair),
    TrackUdp(SockAddrPair),
    TrackIcmp(IcmpFlow),
}

/// Inspects a secondary *outbound* packet and produces a corresponding tracking event, if
/// applicable.
pub(crate) fn outbound_conntrack_event(ip: &Ip) -> Option<ConnectionTrackerEvent> {
    outbound_update(ip).map(ConnectionTrackerEvent)
}

/// Return how an *outbound* packet changes the tracked flows, if it does.
fn outbound_update(ip: &Ip) -> Option<ConnectionUpdate> {
    let ip = ParsedIp::parse(ip)?;

    match ip.proto {
        IpNextProtocol::Tcp => tcp_tracking_event(ip.payload, ip.src, ip.dst),
        IpNextProtocol::Udp => {
            udp_socket_pair(ip.payload, ip.src, ip.dst).map(ConnectionUpdate::TrackUdp)
        }
        IpNextProtocol::Icmp => {
            icmp_tracking_event(ip.payload, ICMPV4_ECHO_REQUEST, ip.src, ip.dst)
        }
        IpNextProtocol::Icmpv6 => {
            icmp_tracking_event(ip.payload, ICMPV6_ECHO_REQUEST, ip.src, ip.dst)
        }
        _ => None,
    }
}

/// The identifier of an ICMP echo packet of the given `type`, or `None` if the
/// payload isn't an echo of that type.
///
/// The ICMP echo header is `type(1) code(1) checksum(2) identifier(2) seq(2)`.
fn icmp_echo_ident(payload: &[u8], echo_type: u8) -> Option<u16> {
    let header: &[u8; 8] = payload.first_chunk()?;
    (header[0] == echo_type).then(|| u16::from_be_bytes([header[4], header[5]]))
}

fn icmp_tracking_event(
    payload: &[u8],
    echo_type: u8,
    local: IpAddr,
    remote: IpAddr,
) -> Option<ConnectionUpdate> {
    let ident = icmp_echo_ident(payload, echo_type)?;
    Some(ConnectionUpdate::TrackIcmp(IcmpFlow {
        local,
        remote,
        ident,
    }))
}

/// The header fields shared by v4/v6 packets, extracted once so the
/// protocol-level matching below is written a single time.
struct ParsedIp<'a> {
    src: IpAddr,
    dst: IpAddr,
    proto: IpNextProtocol,
    /// The transport-layer payload (after any IPv4 options).
    payload: &'a [u8],
}

impl<'a> ParsedIp<'a> {
    fn parse(ip: &'a Ip) -> Option<Self> {
        match ip.header.version() {
            4 => {
                let ipv4 = Ipv4::<[u8]>::ref_from_bytes(ip.as_bytes()).ok()?;
                let flags = ipv4.header.flags_and_fragment_offset;
                // NOTE: Fragments aren't handled because transport headers are only present in
                // the first one.
                if flags.more_fragments() || flags.fragment_offset() != 0 {
                    return None;
                }
                // `Ipv4::payload` starts after the fixed 20-byte header, so any
                // IPv4 options must be skipped to reach the transport payload.
                let options_len = usize::from(ipv4.header.ihl())
                    .checked_mul(4)?
                    .checked_sub(Ipv4Header::LEN)?;
                Some(ParsedIp {
                    src: IpAddr::from(ipv4.header.source()),
                    dst: IpAddr::from(ipv4.header.destination()),
                    proto: ipv4.header.next_protocol(),
                    payload: ipv4.payload.get(options_len..)?,
                })
            }
            6 => {
                let ipv6 = Ipv6::<[u8]>::ref_from_bytes(ip.as_bytes()).ok()?;
                Some(ParsedIp {
                    src: IpAddr::from(ipv6.header.source()),
                    dst: IpAddr::from(ipv6.header.destination()),
                    // NOTE: "Fragment" is dropped here too.
                    proto: ipv6.header.next_protocol(),
                    payload: &ipv6.payload,
                })
            }
            _ => None,
        }
    }
}
/// Extract connection lifecycle changes from an outbound TCP packet.
///
/// For routing return traffic, we need to care about the following types of TCP packets:
/// - SYN - when a SYN is observed, we should start tracking this connection
/// - RST - implies an immediate untrack
/// - FIN from source - implies a partial untrack
fn tcp_tracking_event(payload: &[u8], src_ip: IpAddr, dst_ip: IpAddr) -> Option<ConnectionUpdate> {
    let tcp = Tcp::<[u8]>::ref_from_bytes(payload).ok()?;
    let connection_identifier = SockAddrPair {
        src_ip,
        src_port: tcp.header.source_port.get(),
        dst_ip,
        dst_port: tcp.header.destination_port.get(),
    };

    if tcp.header.rst() {
        Some(ConnectionUpdate::UntrackTcp(connection_identifier))
    } else if tcp.header.syn() {
        Some(ConnectionUpdate::TrackTcp(connection_identifier))
    } else if tcp.header.fin() {
        Some(ConnectionUpdate::LocalFin(connection_identifier))
    } else {
        None
    }
}

fn udp_socket_pair(payload: &[u8], src_ip: IpAddr, dst_ip: IpAddr) -> Option<SockAddrPair> {
    let udp = Udp::<[u8]>::ref_from_bytes(payload).ok()?;
    Some(SockAddrPair {
        src_ip,
        src_port: udp.header.source_port.get(),
        dst_ip,
        dst_port: udp.header.destination_port.get(),
    })
}

/// Tracks outbound flows and recognizes their return traffic.
#[derive(Default)]
pub struct ConnectionTracker {
    tcp: HashMap<SockAddrPair, TcpConnection>,
    udp: HashMap<SockAddrPair, Instant>,
    icmp: HashMap<IcmpFlow, Instant>,
    last_expiration_sweep: Option<Instant>,
    // O(1) check if a flow that we are removing might be tracked.
    maybe_tracked_port: HashSet<u16>,
    maybe_tracked_ident: HashSet<u16>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
struct IcmpFlow {
    local: IpAddr,
    remote: IpAddr,
    ident: u16,
}

struct TcpConnection {
    fins: FinState,
    /// Whether the remote has replied.
    established: bool,
    last_activity: Instant,
}

impl TcpConnection {
    fn is_expired(&self, now: Instant) -> bool {
        let idle_timeout = if self.established {
            TCP_ESTABLISHED_IDLE_TIMEOUT
        } else {
            TCP_OPENING_IDLE_TIMEOUT
        };
        now.saturating_duration_since(self.last_activity) >= idle_timeout
    }
}

/// Which sides of a tracked TCP connection have sent a FIN.
#[derive(Default)]
struct FinState {
    local: bool,
    remote: bool,
}

impl ConnectionTracker {
    /// Track an outbound raw IP packet when it starts or updates a supported flow.
    pub fn track_outbound(&mut self, packet: &[u8]) {
        let Ok(packet) = Ip::ref_from_bytes(packet) else {
            return;
        };
        if let Some(update) = outbound_update(packet) {
            self.apply_update(update);
        }
    }

    /// Stop tracking all flows with a given source port or ICMP ident
    pub fn untrack_outbound(&mut self, packet: &[u8]) {
        let Ok(packet) = Ip::ref_from_bytes(packet) else {
            return;
        };
        let Some(ip) = ParsedIp::parse(packet) else {
            return;
        };

        match ip.proto {
            IpNextProtocol::Tcp => {
                let Ok(tcp) = Tcp::<[u8]>::ref_from_bytes(ip.payload) else {
                    return;
                };
                let port = tcp.header.source_port.get();
                if self.maybe_tracked_port.take(&port).is_some() {
                    // Drop all flows with source port
                    self.tcp.retain(|k, _| k.src_port != port);
                    self.udp.retain(|k, _| k.src_port != port);
                }
            }
            IpNextProtocol::Udp => {
                let Ok(udp) = Udp::<[u8]>::ref_from_bytes(ip.payload) else {
                    return;
                };
                let port = udp.header.source_port.get();
                if self.maybe_tracked_port.take(&port).is_some() {
                    // Drop all flows with source port
                    self.tcp.retain(|k, _| k.src_port != port);
                    self.udp.retain(|k, _| k.src_port != port);
                }
            }
            IpNextProtocol::Icmp => {
                let Some(ident) = icmp_echo_ident(ip.payload, ICMPV4_ECHO_REQUEST) else {
                    return;
                };
                if self.maybe_tracked_ident.take(&ident).is_some() {
                    self.icmp.retain(|k, _| k.ident != ident);
                }
            }
            IpNextProtocol::Icmpv6 => {
                let Some(ident) = icmp_echo_ident(ip.payload, ICMPV6_ECHO_REQUEST) else {
                    return;
                };
                if self.maybe_tracked_ident.take(&ident).is_some() {
                    self.icmp.retain(|k, _| k.ident != ident);
                }
            }
            _ => (),
        }
    }

    /// Rebuild hash sets of source idents and ports.
    fn rebuild_maybe_tracked(&mut self) {
        self.maybe_tracked_port.clear();
        self.tcp.iter().for_each(|(k, _)| {
            self.maybe_tracked_port.insert(k.src_port);
        });
        self.udp.iter().for_each(|(k, _)| {
            self.maybe_tracked_port.insert(k.src_port);
        });

        self.maybe_tracked_ident.clear();
        self.icmp.iter().for_each(|(k, _)| {
            self.maybe_tracked_ident.insert(k.ident);
        });
    }

    /// Return whether a raw IP packet belongs to a tracked outbound flow.
    pub fn is_return_traffic(&mut self, packet: &[u8]) -> bool {
        Ip::ref_from_bytes(packet)
            .map(|packet| self.is_secondary_return(packet))
            .unwrap_or(false)
    }

    /// Forget all tracked flows.
    pub fn clear(&mut self) {
        self.tcp.clear();
        self.udp.clear();
        self.icmp.clear();
        self.last_expiration_sweep = None;
        self.maybe_tracked_port.clear();
        self.maybe_tracked_ident.clear();
    }

    /// Apply a tracking event produced by [`outbound_conntrack_event`].
    pub(crate) fn apply(&mut self, event: ConnectionTrackerEvent) {
        self.apply_update(event.0);
    }

    fn apply_update(&mut self, update: ConnectionUpdate) {
        let now = Instant::now();
        self.remove_expired(now);
        match update {
            ConnectionUpdate::TrackTcp(connection_identifier) => {
                make_room_for(&mut self.tcp, &connection_identifier, |connection| {
                    connection.last_activity
                });
                self.tcp.insert(
                    connection_identifier,
                    TcpConnection {
                        fins: FinState::default(),
                        established: false,
                        last_activity: now,
                    },
                );
                self.maybe_tracked_port
                    .insert(connection_identifier.src_port);
            }
            // Only a SYN starts tracking a connection. Its return traffic would otherwise be
            // recognized again after the connection was closed or forgotten.
            ConnectionUpdate::LocalFin(connection_identifier) => {
                if let Some(connection) = self.tcp.get_mut(&connection_identifier) {
                    connection.fins.local = true;
                    connection.last_activity = now;
                }
            }
            ConnectionUpdate::UntrackTcp(connection_identifier) => {
                self.tcp.remove(&connection_identifier);
            }
            ConnectionUpdate::TrackUdp(connection_identifier) => {
                make_room_for(&mut self.udp, &connection_identifier, |last_activity| {
                    *last_activity
                });
                self.udp.insert(connection_identifier, now);
                self.maybe_tracked_port
                    .insert(connection_identifier.src_port);
            }
            ConnectionUpdate::TrackIcmp(flow) => {
                make_room_for(&mut self.icmp, &flow, |last_activity| *last_activity);
                self.icmp.insert(flow, now);
                self.maybe_tracked_ident.insert(flow.ident);
            }
        }
    }

    /// Check if inbound `packet` is return traffic for a tracked secondary
    /// connection, advancing TCP close tracking as a side effect.
    pub(crate) fn is_secondary_return(&mut self, packet: &Ip) -> bool {
        let Some(ip) = ParsedIp::parse(packet) else {
            return false;
        };

        self.remove_expired(Instant::now());

        match ip.proto {
            IpNextProtocol::Tcp => self.tcp_return(ip.payload, ip.src, ip.dst),
            IpNextProtocol::Udp => self.udp_return(ip.payload, ip.src, ip.dst),
            IpNextProtocol::Icmp => self.icmp_return(ip.payload, ip.src, ip.dst, ICMPV4_ECHO_REPLY),
            IpNextProtocol::Icmpv6 => {
                self.icmp_return(ip.payload, ip.src, ip.dst, ICMPV6_ECHO_REPLY)
            }
            _ => false,
        }
    }

    /// Remove old idle connections
    fn remove_expired(&mut self, now: Instant) {
        if let Some(last_sweep) = &mut self.last_expiration_sweep
            && now.saturating_duration_since(*last_sweep) < EXPIRATION_SWEEP_INTERVAL
        {
            return;
        }
        self.last_expiration_sweep = Some(now);
        self.tcp.retain(|_, connection| !connection.is_expired(now));
        self.udp.retain(|_, last_activity| {
            now.saturating_duration_since(*last_activity) < UDP_IDLE_TIMEOUT
        });
        self.icmp.retain(|_, last_activity| {
            now.saturating_duration_since(*last_activity) < ICMP_IDLE_TIMEOUT
        });

        self.rebuild_maybe_tracked();
    }

    fn icmp_return(
        &mut self,
        payload: &[u8],
        src_ip: IpAddr,
        dst_ip: IpAddr,
        echo_reply_type: u8,
    ) -> bool {
        if self.icmp.is_empty() {
            return false;
        }
        let Some(ident) = icmp_echo_ident(payload, echo_reply_type) else {
            return false;
        };
        let flow = IcmpFlow {
            local: dst_ip,
            remote: src_ip,
            ident,
        };
        let Some(last_activity) = self.icmp.get_mut(&flow) else {
            return false;
        };
        *last_activity = Instant::now();
        true
    }

    fn udp_return(&mut self, payload: &[u8], src_ip: IpAddr, dst_ip: IpAddr) -> bool {
        if self.udp.is_empty() {
            return false;
        }
        let Ok(udp) = Udp::<[u8]>::ref_from_bytes(payload) else {
            return false;
        };
        let connection_identifier = SockAddrPair {
            src_ip: dst_ip,
            src_port: udp.header.destination_port.get(),
            dst_ip: src_ip,
            dst_port: udp.header.source_port.get(),
        };
        let Some(last_activity) = self.udp.get_mut(&connection_identifier) else {
            return false;
        };
        *last_activity = Instant::now();
        true
    }

    /// Match an inbound TCP packet against the tracked connections and advance
    /// close tracking.
    fn tcp_return(&mut self, payload: &[u8], src_ip: IpAddr, dst_ip: IpAddr) -> bool {
        if self.tcp.is_empty() {
            return false;
        }
        let Ok(tcp) = Tcp::<[u8]>::ref_from_bytes(payload) else {
            return false;
        };
        let connection_identifier = SockAddrPair {
            src_ip: dst_ip,
            src_port: tcp.header.destination_port.get(),
            dst_ip: src_ip,
            dst_port: tcp.header.source_port.get(),
        };

        let Some(connection) = self.tcp.get_mut(&connection_identifier) else {
            return false;
        };
        connection.last_activity = Instant::now();
        connection.established = true;
        connection.fins.remote |= tcp.header.fin();
        if tcp.header.rst() || (connection.fins.local && connection.fins.remote) {
            self.tcp.remove(&connection_identifier);
        }
        true
    }
}

/// Forget the least recently active flow in `flows` if there are already [MAX_FLOWS_PER_PROTOCOL],
/// and drop the oldest one.
fn make_room_for<K: Copy + Eq + Hash, V>(
    flows: &mut HashMap<K, V>,
    new_flow: &K,
    last_activity: impl Fn(&V) -> Instant,
) {
    if flows.len() < MAX_FLOWS_PER_PROTOCOL || flows.contains_key(new_flow) {
        return;
    }
    log::trace!("Exceeded max number of connections: {MAX_FLOWS_PER_PROTOCOL}. Dropping oldest");
    let least_recently_active = flows
        .iter()
        .min_by_key(|(_, flow)| last_activity(flow))
        .map(|(key, _)| *key);
    if let Some(key) = least_recently_active {
        flows.remove(&key);
    }
}

/// Identifies a specific transport flow between two socket addresses.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
struct SockAddrPair {
    src_ip: IpAddr,
    src_port: u16,
    dst_ip: IpAddr,
    dst_port: u16,
}

#[cfg(test)]
mod tests {
    use crate::tcp_packet;

    use super::*;

    /// View raw bytes as an [`Ip`] packet for the tracker entry points.
    fn as_ip(bytes: &[u8]) -> &Ip {
        Ip::ref_from_bytes(bytes).expect("valid IP packet bytes")
    }

    fn apply_outbound(tracker: &mut ConnectionTracker, packet: &[u8]) {
        tracker.track_outbound(packet);
    }

    fn udp_packet(
        src: impl Into<std::net::Ipv4Addr>,
        dst: impl Into<std::net::Ipv4Addr>,
        source_port: u16,
        destination_port: u16,
    ) -> Vec<u8> {
        use gotatun::packet::{Udp, UdpHeader};

        let udp = Udp {
            header: UdpHeader {
                source_port: source_port.into(),
                destination_port: destination_port.into(),
                length: 0.into(),
                checksum: 0.into(),
            },
            payload: [0u8; 0],
        };
        Ipv4 {
            header: Ipv4Header::new(src.into(), dst.into(), IpNextProtocol::Udp, udp.as_bytes()),
            payload: udp,
        }
        .as_bytes()
        .to_vec()
    }

    fn icmp_packet(src: [u8; 4], dst: [u8; 4], icmp_type: u8, ident: u16) -> Vec<u8> {
        let mut packet = vec![0u8; 28];
        packet[0] = 0x45;
        packet[2..4].copy_from_slice(&28u16.to_be_bytes());
        packet[8] = 64;
        packet[9] = 1;
        packet[12..16].copy_from_slice(&src);
        packet[16..20].copy_from_slice(&dst);
        packet[20] = icmp_type;
        packet[24..26].copy_from_slice(&ident.to_be_bytes());
        packet
    }

    /// With nothing applied, no inbound packet is treated as secondary return.
    #[test]
    fn empty_tracker_reports_no_match() {
        let mut tracker = ConnectionTracker::default();
        let synack = tcp_packet([1, 1, 1, 1], [10, 0, 0, 1], 1337, 49152, 0x12);
        assert!(!tracker.is_secondary_return(as_ip(&synack)));
    }

    /// Tests if connection tracker removes a TCP connection only after both peers have issued a
    /// FIN.
    #[test]
    fn tcp_close_untracks_after_both_fins() {
        let mut tracker = ConnectionTracker::default();
        let synack = tcp_packet([1, 1, 1, 1], [10, 0, 0, 1], 1337, 49152, 0x12);

        let syn = tcp_packet([10, 0, 0, 1], [1, 1, 1, 1], 49152, 1337, 0x02);
        apply_outbound(&mut tracker, &syn);
        assert!(tracker.is_secondary_return(as_ip(&synack)));

        let fin = tcp_packet([10, 0, 0, 1], [1, 1, 1, 1], 49152, 1337, 0x01);
        apply_outbound(&mut tracker, &fin);
        assert!(tracker.is_secondary_return(as_ip(&synack)));

        // The peer's FIN+ACK completes the close: delivered, then untracked.
        let fin_ack = tcp_packet([1, 1, 1, 1], [10, 0, 0, 1], 1337, 49152, 0x11);
        assert!(tracker.is_secondary_return(as_ip(&fin_ack)));
        assert!(!tracker.is_secondary_return(as_ip(&synack)));

        let final_ack = tcp_packet([10, 0, 0, 1], [1, 1, 1, 1], 49152, 1337, 0x10);
        apply_outbound(&mut tracker, &final_ack);
        assert!(!tracker.is_return_traffic(&synack));
    }

    /// When the peer closes first, the connection stays tracked until our FIN
    /// is answered: the peer's final ACK is still delivered, then untracked.
    #[test]
    fn tcp_close_by_peer_first_delivers_final_ack() {
        let mut tracker = ConnectionTracker::default();
        let syn = tcp_packet([10, 0, 0, 1], [1, 1, 1, 1], 49152, 1337, 0x02);
        apply_outbound(&mut tracker, &syn);

        let peer_fin = tcp_packet([1, 1, 1, 1], [10, 0, 0, 1], 1337, 49152, 0x11);
        assert!(tracker.is_secondary_return(as_ip(&peer_fin)));

        let our_fin = tcp_packet([10, 0, 0, 1], [1, 1, 1, 1], 49152, 1337, 0x01);
        apply_outbound(&mut tracker, &our_fin);

        let final_ack = tcp_packet([1, 1, 1, 1], [10, 0, 0, 1], 1337, 49152, 0x10);
        assert!(tracker.is_secondary_return(as_ip(&final_ack)));
        assert!(!tracker.is_secondary_return(as_ip(&final_ack)));
    }

    /// An inbound RST is delivered to the secondary and untracks immediately.
    #[test]
    fn inbound_rst_is_delivered_then_untracked() {
        let mut tracker = ConnectionTracker::default();
        let syn = tcp_packet([10, 0, 0, 1], [1, 1, 1, 1], 49152, 1337, 0x02);
        apply_outbound(&mut tracker, &syn);

        let rst = tcp_packet([1, 1, 1, 1], [10, 0, 0, 1], 1337, 49152, 0x04);
        assert!(tracker.is_secondary_return(as_ip(&rst)));

        let ack = tcp_packet([1, 1, 1, 1], [10, 0, 0, 1], 1337, 49152, 0x10);
        assert!(!tracker.is_secondary_return(as_ip(&ack)));
    }

    #[test]
    fn mid_stream_tcp_packet_produces_no_event() {
        let ack = tcp_packet([10, 0, 0, 1], [1, 1, 1, 1], 49152, 1337, 0x10);
        assert!(outbound_conntrack_event(as_ip(&ack)).is_none());
    }

    #[test]
    fn tcp_return_requires_exact_reverse_socket_pair() {
        let mut tracker = ConnectionTracker::default();
        let outbound = tcp_packet([10, 0, 0, 1], [1, 1, 1, 1], 49152, 443, 0x02);
        let reply = tcp_packet([1, 1, 1, 1], [10, 0, 0, 1], 443, 49152, 0x12);
        apply_outbound(&mut tracker, &outbound);

        assert!(tracker.is_return_traffic(&reply));
        assert!(
            !tracker.is_return_traffic(&tcp_packet([1, 1, 1, 2], [10, 0, 0, 1], 443, 49152, 0x10,)),
            "response from unexpected source IP should be rejected"
        );
        assert!(
            !tracker.is_return_traffic(&tcp_packet([1, 1, 1, 1], [10, 0, 0, 1], 444, 49152, 0x10,)),
            "response from unexpected source port should be rejected"
        );
        assert!(
            !tracker.is_return_traffic(&tcp_packet([1, 1, 1, 1], [10, 0, 0, 2], 443, 49152, 0x10,)),
            "response to unexpected destination should be rejected"
        );
    }

    #[test]
    fn udp_return_requires_exact_reverse_socket_pair() {
        let mut tracker = ConnectionTracker::default();
        let outbound = udp_packet([10, 0, 0, 1], [1, 1, 1, 1], 49152, 53);
        let reply = udp_packet([1, 1, 1, 1], [10, 0, 0, 1], 53, 49152);
        apply_outbound(&mut tracker, &outbound);

        assert!(tracker.is_return_traffic(&reply));
        assert!(!tracker.is_return_traffic(&udp_packet([1, 1, 1, 2], [10, 0, 0, 1], 53, 49152,)));
        assert!(!tracker.is_return_traffic(&udp_packet([1, 1, 1, 1], [10, 0, 0, 2], 53, 49152,)));
        assert!(!tracker.is_return_traffic(&udp_packet([1, 1, 1, 1], [10, 0, 0, 1], 54, 49152,)));
        assert!(!tracker.is_return_traffic(&udp_packet([1, 1, 1, 1], [10, 0, 0, 1], 53, 49153,)));
    }

    #[test]
    fn icmp_return_requires_exact_addresses_and_identifier() {
        let mut tracker = ConnectionTracker::default();
        let request = icmp_packet([10, 0, 0, 1], [1, 1, 1, 1], 8, 1234);
        let reply = icmp_packet([1, 1, 1, 1], [10, 0, 0, 1], 0, 1234);
        apply_outbound(&mut tracker, &request);

        assert!(tracker.is_return_traffic(&reply));
        assert!(!tracker.is_return_traffic(&icmp_packet([1, 1, 1, 2], [10, 0, 0, 1], 0, 1234,)));
        assert!(!tracker.is_return_traffic(&icmp_packet([1, 1, 1, 1], [10, 0, 0, 2], 0, 1234,)));
        assert!(!tracker.is_return_traffic(&icmp_packet([1, 1, 1, 1], [10, 0, 0, 1], 0, 1235,)));
    }

    #[test]
    fn unanswered_tcp_connection_expires() {
        let mut tracker = ConnectionTracker::default();
        let syn = tcp_packet([10, 0, 0, 1], [1, 1, 1, 1], 49152, 80, 0x02);
        let synack = tcp_packet([1, 1, 1, 1], [10, 0, 0, 1], 80, 49152, 0x12);
        apply_outbound(&mut tracker, &syn);
        let connection = tracker.tcp.values_mut().next().unwrap();
        connection.last_activity = Instant::now() - TCP_OPENING_IDLE_TIMEOUT;

        // force sweep
        tracker.last_expiration_sweep.take();

        assert!(!tracker.is_return_traffic(&synack));
        assert!(tracker.tcp.is_empty());
    }

    #[test]
    fn idle_udp_flow_expires() {
        let mut tracker = ConnectionTracker::default();
        let outbound = udp_packet([10, 0, 0, 1], [1, 1, 1, 1], 49152, 53);
        let reply = udp_packet([1, 1, 1, 1], [10, 0, 0, 1], 53, 49152);
        apply_outbound(&mut tracker, &outbound);
        let last_activity = tracker.udp.values_mut().next().unwrap();
        *last_activity = Instant::now() - UDP_IDLE_TIMEOUT;

        // force sweep
        tracker.last_expiration_sweep.take();

        assert!(!tracker.is_return_traffic(&reply));
        assert!(tracker.udp.is_empty());
    }
}
