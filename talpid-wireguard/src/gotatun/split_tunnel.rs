//! Let split tunneling decide which packets enter the tunnel. See [talpid_tunnel::split_tunnel].

use bytes::BytesMut;
use either::Either;
use gotatun::{
    packet::{Ip, Packet, PacketBufPool},
    tun::{IpRecv, IpSend, MtuWatcher},
};
use std::io;
use talpid_tunnel::split_tunnel::TunnelPackets;
use tokio::sync::mpsc;

/// Wraps an [`IpRecv`] for the tunnel device. While split tunneling is enabled, packets read from
/// `inner` are discarded, and packets from split tunneling are returned instead.
#[derive(Clone)]
pub struct Redirectable<R> {
    inner: R,
    packets: TunnelPackets,
}

impl<R: IpRecv> Redirectable<R> {
    pub fn new(inner: R, packets: TunnelPackets) -> Self {
        Self { inner, packets }
    }
}

impl<R: IpRecv> IpRecv for Redirectable<R> {
    async fn recv<'a>(
        &'a mut self,
        pool: &mut PacketBufPool,
    ) -> io::Result<impl Iterator<Item = Packet<Ip>> + Send + 'a> {
        while self.packets.is_enabled() {
            tokio::select! {
                packet = self.packets.recv() => {
                    if let Some(packet) = packet.and_then(to_ip_packet) {
                        return Ok(Either::Right(Some(packet).into_iter()));
                    }
                }
                // The tunnel device still has to be drained
                result = self.inner.recv(pool) => {
                    let _discarded = result?;
                }
            }
        }

        let packets = self.inner.recv(pool).await?;
        if self.packets.is_enabled() {
            // Split tunneling was enabled during the read. It may also have captured the packets,
            // so they must not be sent here
            return Ok(Either::Right(None.into_iter()));
        }
        Ok(Either::Left(packets))
    }

    fn mtu(&self) -> MtuWatcher {
        self.inner.mtu()
    }
}

/// Write packets from split tunneling to the tunnel device.
pub async fn write_to_tun(mut tun: impl IpSend, mut packets: mpsc::Receiver<BytesMut>) {
    while let Some(packet) = packets.recv().await {
        let Some(packet) = to_ip_packet(packet) else {
            continue;
        };
        if let Err(error) = tun.send(packet).await {
            log::trace!("Failed to write redirected packet to tunnel device: {error}");
        }
    }
}

fn to_ip_packet(packet: BytesMut) -> Option<Packet<Ip>> {
    Packet::from_bytes(packet)
        .try_into_ip()
        .inspect_err(|error| log::trace!("Dropping invalid redirected packet: {error}"))
        .ok()
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::pin::pin;
    use talpid_tunnel::split_tunnel::{PacketRedirect, packet_redirect};

    /// An [`IpRecv`] that returns the packets sent on a channel, like a tunnel device would.
    struct FakeTun {
        packets: mpsc::UnboundedReceiver<Packet<Ip>>,
    }

    impl IpRecv for FakeTun {
        async fn recv<'a>(
            &'a mut self,
            _pool: &mut PacketBufPool,
        ) -> io::Result<impl Iterator<Item = Packet<Ip>> + Send + 'a> {
            let packet = self.packets.recv().await.ok_or(io::ErrorKind::BrokenPipe)?;
            Ok(Some(packet).into_iter())
        }

        fn mtu(&self) -> MtuWatcher {
            MtuWatcher::new(1280)
        }
    }

    struct Setup {
        tun: mpsc::UnboundedSender<Packet<Ip>>,
        redirect: PacketRedirect,
        redirectable: Redirectable<FakeTun>,
        pool: PacketBufPool,
    }

    fn setup() -> Setup {
        let (tun, packets) = mpsc::unbounded_channel();
        let (redirect, receiver) = packet_redirect();
        Setup {
            tun,
            redirect,
            redirectable: Redirectable::new(FakeTun { packets }, receiver.tunnel_packets),
            pool: PacketBufPool::new(1),
        }
    }

    /// An IPv4-sized packet whose first byte is `tag`.
    fn packet(tag: u8) -> Vec<u8> {
        let mut packet = vec![0u8; 20];
        packet[0] = tag;
        packet
    }

    fn ip_packet(tag: u8) -> Packet<Ip> {
        to_ip_packet(BytesMut::from(&packet(tag)[..])).unwrap()
    }

    async fn recv_tags(
        redirectable: &mut Redirectable<FakeTun>,
        pool: &mut PacketBufPool,
    ) -> Vec<u8> {
        let packets = redirectable.recv(pool).await.unwrap();
        packets.map(|packet| packet.into_bytes()[0]).collect()
    }

    #[tokio::test]
    async fn test_disabled_returns_tun_packets() {
        let mut setup = setup();
        setup.tun.send(ip_packet(1)).unwrap();
        setup.redirect.send_to_tunnel(&packet(2)).unwrap();

        let tags = recv_tags(&mut setup.redirectable, &mut setup.pool).await;
        assert_eq!(tags, [1]);
    }

    #[tokio::test]
    async fn test_enabled_discards_tun_packets() {
        let mut setup = setup();
        let _guard = setup.redirect.enable();
        setup.tun.send(ip_packet(1)).unwrap();

        let mut recv = pin!(recv_tags(&mut setup.redirectable, &mut setup.pool));
        assert!(futures::poll!(recv.as_mut()).is_pending());

        setup.redirect.send_to_tunnel(&packet(2)).unwrap();
        assert_eq!(recv.await, [2]);
    }

    #[tokio::test]
    async fn test_dropping_guard_disables() {
        let mut setup = setup();
        let guard = setup.redirect.enable();

        let mut recv = pin!(recv_tags(&mut setup.redirectable, &mut setup.pool));
        assert!(futures::poll!(recv.as_mut()).is_pending());

        drop(guard);
        setup.tun.send(ip_packet(1)).unwrap();
        assert_eq!(recv.await, [1]);
    }

    #[tokio::test]
    async fn test_guards_are_counted() {
        let mut setup = setup();
        let first = setup.redirect.enable();
        let _second = setup.redirect.enable();
        drop(first);

        setup.tun.send(ip_packet(1)).unwrap();
        setup.redirect.send_to_tunnel(&packet(2)).unwrap();
        assert_eq!(
            recv_tags(&mut setup.redirectable, &mut setup.pool).await,
            [2]
        );
    }

    /// Packets read while the redirect is being enabled may also have been captured by split
    /// tunneling, so they must be dropped.
    #[tokio::test]
    async fn test_enabling_during_read_drops_packet() {
        let mut setup = setup();

        let mut recv = pin!(recv_tags(&mut setup.redirectable, &mut setup.pool));
        assert!(futures::poll!(recv.as_mut()).is_pending());

        let _guard = setup.redirect.enable();
        setup.tun.send(ip_packet(1)).unwrap();
        assert_eq!(recv.await, [] as [u8; 0]);
    }

    #[tokio::test]
    async fn test_write_to_tun() {
        struct FakeTunWriter(mpsc::UnboundedSender<Packet<Ip>>);

        impl IpSend for FakeTunWriter {
            async fn send(&mut self, packet: Packet<Ip>) -> io::Result<()> {
                self.0
                    .send(packet)
                    .map_err(|_| io::ErrorKind::BrokenPipe.into())
            }
        }

        let (redirect, receiver) = packet_redirect();
        let (tx, mut rx) = mpsc::unbounded_channel();
        let writer = tokio::spawn(write_to_tun(FakeTunWriter(tx), receiver.tun_packets));

        redirect.send_to_tun(&packet(1)).unwrap();
        // Too short to be an IP packet
        redirect.send_to_tun(&[2]).unwrap();
        redirect.send_to_tun(&packet(3)).unwrap();
        drop(redirect);

        writer.await.unwrap();
        let mut tags = vec![];
        while let Ok(packet) = rx.try_recv() {
            tags.push(packet.into_bytes()[0]);
        }
        assert_eq!(tags, [1, 3]);
    }
}
