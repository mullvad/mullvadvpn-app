//! LWO obfuscation/deobfuscation wrappers for GotaTun UDP transports.
//!
//! LWO v2 also changes the timing of some WireGuard timers; see [`lwo_timer_params`]. These must
//! be applied to the GotaTun peers of LWO v2 relays.
// TODO: v1 support can be removed when all servers support v2

use std::{io, net::SocketAddr};

use gotatun::{
    noise::TimerParams,
    packet::{Packet, PacketBufPool},
    udp::{UdpRecv, UdpSend, UdpTransportFactory, UdpTransportFactoryParams},
};

use crate::lwo::{
    self,
    v2::{self, Verdict, timers},
};

/// The keys used to obfuscate traffic.
#[derive(Clone, Copy)]
pub enum LwoKeys {
    /// v1 obfuscates each direction with a different key.
    V1 {
        /// The server public key, used to obfuscate outgoing packets.
        tx_key: [u8; 32],
        /// The client public key, used to deobfuscate incoming packets.
        rx_key: [u8; 32],
    },
    /// v2 obfuscates both directions with the server public key.
    V2 { key: [u8; 32] },
}

/// WireGuard timer tuning for LWO v2 peers.
pub fn lwo_timer_params() -> TimerParams {
    TimerParams {
        keepalive_timeout: timers::KEEPALIVE_TIMEOUT,
        new_handshake_timeout: timers::NEW_HANDSHAKE_TIMEOUT,
        rekey_timeout: timers::REKEY_TIMEOUT,
        rekey_after_time: timers::REKEY_AFTER_TIME,
    }
}

/// Pad (v2 handshakes only) and obfuscate an outgoing packet in place.
fn pad_and_obfuscate(packet: &mut Packet, keys: &LwoKeys) {
    match keys {
        LwoKeys::V1 { tx_key, .. } => lwo::obfuscate_thread_local(packet, tx_key),
        LwoKeys::V2 { key } => {
            if let Some(padded) = v2::pad(packet) {
                let buf = packet.buf_mut();
                buf.clear();
                buf.extend_from_slice(&padded);
            }
            v2::obfuscate(packet, key)
        }
    }
}

/// Deobfuscate an incoming packet in place, trimming v2 handshake padding.
///
/// Returns `false` if the packet is invalid and must be dropped. Only v2 validates packets;
/// v1 accepts everything.
fn deobfuscate_and_trim(packet: &mut Packet, keys: &LwoKeys) -> bool {
    match keys {
        LwoKeys::V1 { rx_key, .. } => {
            lwo::deobfuscate(packet, rx_key);
            true
        }
        LwoKeys::V2 { key } => match v2::deobfuscate(packet, key) {
            Verdict::Plain => true,
            Verdict::Lwo { trim_to } => {
                if let Some(len) = trim_to {
                    packet.truncate(len);
                }
                true
            }
            Verdict::Invalid => {
                if cfg!(debug_assertions) {
                    log::trace!("Dropping invalid LWO packet");
                }
                false
            }
        },
    }
}

/// A [`UdpSend`] wrapper that LWO-obfuscates every outgoing packet before forwarding it to the
/// inner sender.
#[derive(Clone)]
pub struct LwoSend<S: UdpSend> {
    inner: S,
    keys: LwoKeys,
    endpoint: SocketAddr,
}

impl<S: UdpSend> UdpSend for LwoSend<S> {
    type SendManyBuf = S::SendManyBuf;

    async fn send_to(&self, mut packet: Packet, _destination: SocketAddr) -> io::Result<()> {
        pad_and_obfuscate(&mut packet, &self.keys);
        self.inner.send_to(packet, self.endpoint).await
    }

    fn max_number_of_packets_to_send(&self) -> usize {
        self.inner.max_number_of_packets_to_send()
    }

    async fn send_many_to(
        &self,
        send_buf: &mut Self::SendManyBuf,
        packets: &mut Vec<(Packet, SocketAddr)>,
    ) -> io::Result<()> {
        for (packet, destination) in packets.iter_mut() {
            pad_and_obfuscate(packet, &self.keys);
            *destination = self.endpoint;
        }
        self.inner.send_many_to(send_buf, packets).await
    }

    fn local_addr(&self) -> io::Result<Option<SocketAddr>> {
        self.inner.local_addr()
    }

    #[cfg(target_os = "linux")]
    fn set_fwmark(&self, mark: u32) -> io::Result<()> {
        self.inner.set_fwmark(mark)
    }
}

/// A [`UdpRecv`] wrapper that LWO-deobfuscates every incoming packet after receiving it from the
/// inner receiver. Packets that fail LWO validation are dropped.
pub struct LwoRecv<R: UdpRecv> {
    inner: R,
    keys: LwoKeys,
}

impl<R: UdpRecv> UdpRecv for LwoRecv<R> {
    type RecvManyBuf = R::RecvManyBuf;

    async fn recv_from(&mut self, pool: &mut PacketBufPool) -> io::Result<(Packet, SocketAddr)> {
        loop {
            let (mut packet, addr) = self.inner.recv_from(pool).await?;
            if deobfuscate_and_trim(&mut packet, &self.keys) {
                return Ok((packet, addr));
            }
        }
    }

    async fn recv_many_from(
        &mut self,
        recv_buf: &mut Self::RecvManyBuf,
        pool: &mut PacketBufPool,
        packets: &mut Vec<(Packet, SocketAddr)>,
    ) -> io::Result<()> {
        // The trait contract appends to `packets`; only touch the entries the inner call
        // actually added so we don't process packets the caller already owned.
        let start = packets.len();
        self.inner.recv_many_from(recv_buf, pool, packets).await?;

        let mut index = 0;
        packets.retain_mut(|(packet, _addr)| {
            let keep = index < start || deobfuscate_and_trim(packet, &self.keys);
            index += 1;
            keep
        });

        Ok(())
    }

    fn enable_udp_gro(&self) -> io::Result<()> {
        self.inner.enable_udp_gro()
    }
}

/// A [`UdpTransportFactory`] that wraps another factory and applies LWO obfuscation inline.
///
/// * `keys` - the obfuscation keys, which also select the protocol version.
/// * `endpoint` - endpoint to forward traffic to.
pub struct LwoUdpTransportFactory<F: UdpTransportFactory> {
    pub inner: F,
    pub keys: LwoKeys,
    pub endpoint: SocketAddr,
}

impl<F: UdpTransportFactory> UdpTransportFactory for LwoUdpTransportFactory<F> {
    type Send = LwoSend<F::Send>;
    type Recv = LwoRecv<F::Recv>;

    async fn bind(
        &mut self,
        params: &UdpTransportFactoryParams,
    ) -> io::Result<(Self::Send, Self::Recv)> {
        let (send, recv) = self.inner.bind(params).await?;
        Ok((
            LwoSend {
                inner: send,
                keys: self.keys,
                endpoint: self.endpoint,
            },
            LwoRecv {
                inner: recv,
                keys: self.keys,
            },
        ))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::gotatun_transport::{self, tests::*};
    use std::sync::{Arc, Mutex};

    #[tokio::test]
    async fn send_many_to_uses_the_selected_endpoint() {
        let destination = Arc::new(Mutex::new(STALE_ENDPOINT.parse().unwrap()));
        let send = gotatun_transport::MaybeObfuscatingSend::Lwo(LwoSend {
            inner: RecordingSend(destination.clone()),
            keys: LwoKeys::V2 { key: [0; 32] },
            endpoint: SELECTED_ENDPOINT.parse().unwrap(),
        });

        assert_selected_destinations(send, destination).await;
    }
}
