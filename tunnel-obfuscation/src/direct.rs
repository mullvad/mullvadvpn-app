//! Unobfuscated UDP forwarding.

use std::{io, net::SocketAddr, sync::Arc};

use async_trait::async_trait;
use talpid_net::bypass::{BypassSocket, SocketBypass};
use tokio::net::UdpSocket;

use crate::{
    multiplexer::ip_udp_overhead, socket::create_remote_socket, transport::ObfuscatedTransport,
};

/// Plain unobfuscated obfuscation transport.
pub struct Direct {
    socket: BypassSocket<UdpSocket>,
    packet_overhead: u16,
}

impl Direct {
    pub async fn new(bypass: &Arc<dyn SocketBypass>, peer: SocketAddr) -> crate::Result<Self> {
        let socket = create_remote_socket(bypass, peer.is_ipv4()).await?;
        socket
            .connect(peer)
            .await
            .map_err(crate::Error::ConnectRemoteUdp)?;
        Ok(Self {
            socket,
            packet_overhead: ip_udp_overhead(peer.ip()),
        })
    }
}

#[async_trait]
impl ObfuscatedTransport for Direct {
    async fn send(&self, packet: &mut [u8]) -> io::Result<()> {
        self.socket.send(packet).await.map(drop)
    }

    async fn recv(&self, buf: &mut [u8]) -> io::Result<usize> {
        self.socket.recv(buf).await
    }

    fn packet_overhead(&self) -> u16 {
        self.packet_overhead
    }
}
