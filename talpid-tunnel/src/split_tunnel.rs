//! Lets split tunneling on macOS take over the packets that are routed to the tunnel device.
//!
//! Split tunneling needs to know which process sent each packet, which reading from the tunnel
//! device does not tell. Instead, it captures outgoing packets on the tunnel device using a pktap
//! and decides for each one whether it enters the tunnel or leaves on the default interface. While
//! it does so, the tunnel must discard everything that it reads from the tunnel device and only
//! send the packets that split tunneling passes on to it.

use bytes::BytesMut;
use std::sync::Arc;
use tokio::sync::{Mutex, mpsc, watch};

/// Maximum number of packets that may be queued in each direction.
const PACKET_QUEUE_SIZE: usize = 1024;

/// Create a [PacketRedirect] for split tunneling, and the [PacketRedirectReceiver] to give to the
/// tunnel whose packets it redirects.
pub fn packet_redirect() -> (PacketRedirect, PacketRedirectReceiver) {
    let (enabled_tx, enabled_rx) = watch::channel(0);
    let (tunnel_tx, tunnel_rx) = mpsc::channel(PACKET_QUEUE_SIZE);
    let (tun_tx, tun_rx) = mpsc::channel(PACKET_QUEUE_SIZE);
    let redirect = PacketRedirect {
        enabled: Arc::new(enabled_tx),
        tunnel_tx,
        tun_tx,
    };
    let receiver = PacketRedirectReceiver {
        tunnel_packets: TunnelPackets {
            enabled: enabled_rx,
            packets: Arc::new(Mutex::new(tunnel_rx)),
        },
        tun_packets: tun_rx,
    };
    (redirect, receiver)
}

/// Failed to queue a packet.
#[derive(thiserror::Error, Debug)]
pub enum SendError {
    /// The packet queue is full.
    #[error("The packet queue is full")]
    Full,
    /// The tunnel has been closed.
    #[error("The tunnel has been closed")]
    Closed,
}

impl<T> From<mpsc::error::TrySendError<T>> for SendError {
    fn from(error: mpsc::error::TrySendError<T>) -> Self {
        match error {
            mpsc::error::TrySendError::Full(_) => SendError::Full,
            mpsc::error::TrySendError::Closed(_) => SendError::Closed,
        }
    }
}

/// The split tunneling end of a packet redirect. See the [module-level documentation](self).
#[derive(Clone, Debug)]
pub struct PacketRedirect {
    /// The number of live [RedirectGuard]s.
    enabled: Arc<watch::Sender<usize>>,
    tunnel_tx: mpsc::Sender<BytesMut>,
    tun_tx: mpsc::Sender<BytesMut>,
}

impl PacketRedirect {
    /// Make the tunnel discard what it reads from the tunnel device, and only send the packets
    /// passed to [Self::send_to_tunnel], until the returned guard is dropped.
    pub fn enable(&self) -> RedirectGuard {
        self.enabled.send_modify(|count| *count += 1);
        RedirectGuard {
            redirect: self.clone(),
        }
    }

    /// Queue an IP packet to be sent through the tunnel.
    pub fn send_to_tunnel(&self, packet: &[u8]) -> Result<(), SendError> {
        Ok(self.tunnel_tx.try_send(BytesMut::from(packet))?)
    }

    /// Queue an IP packet to be written to the tunnel device, as if it arrived through the tunnel.
    pub fn send_to_tun(&self, packet: &[u8]) -> Result<(), SendError> {
        Ok(self.tun_tx.try_send(BytesMut::from(packet))?)
    }
}

/// Keeps a [PacketRedirect] enabled until dropped.
#[derive(Debug)]
pub struct RedirectGuard {
    redirect: PacketRedirect,
}

impl Drop for RedirectGuard {
    fn drop(&mut self) {
        self.redirect.enabled.send_modify(|count| *count -= 1);
    }
}

/// The tunnel end of a packet redirect. See the [module-level documentation](self).
pub struct PacketRedirectReceiver {
    /// Packets to send through the tunnel.
    pub tunnel_packets: TunnelPackets,
    /// Packets to write to the tunnel device.
    pub tun_packets: mpsc::Receiver<BytesMut>,
}

/// Packets that split tunneling sends through the tunnel.
#[derive(Clone)]
pub struct TunnelPackets {
    enabled: watch::Receiver<usize>,
    packets: Arc<Mutex<mpsc::Receiver<BytesMut>>>,
}

impl TunnelPackets {
    /// Whether packets read from the tunnel device must be discarded, and only the packets
    /// returned by [Self::recv] be sent through the tunnel.
    pub fn is_enabled(&mut self) -> bool {
        *self.enabled.borrow_and_update() > 0
    }

    /// Wait for the next packet to send through the tunnel. Return `None` if the redirect is
    /// enabled or disabled while waiting.
    pub async fn recv(&mut self) -> Option<BytesMut> {
        let mut packets = self.packets.lock().await;
        tokio::select! {
            packet = packets.recv() => packet,
            _ = self.enabled.changed() => None,
        }
    }
}
