use futures::channel::mpsc;
use serde::{Deserialize, Serialize};
use std::{
    fmt, io,
    net::SocketAddr,
    path::Path,
    pin::Pin,
    task::{self, Poll},
};
use talpid_error::ErrorExt;
use talpid_types::net::{Endpoint, TransportProtocol, proxy};
use tokio::{
    fs,
    io::{AsyncRead, AsyncWrite, AsyncWriteExt, ReadBuf},
};
use tracing::{Level, instrument};

use crate::{access_mode::AccessModeSelectorHandle, domain_fronting::DfConfigResolved};

const CURRENT_CONFIG_FILENAME: &str = "api-endpoint.json";

/// Source of [`ApiConnectionMode`]s for a `RequestService`.
///
/// A static source provides a single, fixed connection mode. A dynamic source
/// is connected to a running `AccessModeSelector`, which announces new
/// connection modes over a channel and which may be asked to rotate the
/// current mode when API requests fail.
pub enum ConnectionModeSource {
    Static(ApiConnectionMode),
    Dynamic {
        handle: AccessModeSelectorHandle,
        change_rx: mpsc::UnboundedReceiver<ApiConnectionMode>,
    },
}

impl From<ApiConnectionMode> for ConnectionModeSource {
    fn from(mode: ApiConnectionMode) -> Self {
        Self::Static(mode)
    }
}

impl ConnectionModeSource {
    /// Initial connection mode
    pub async fn initial(&self) -> ApiConnectionMode {
        match self {
            Self::Static(mode) => mode.clone(),
            Self::Dynamic { handle, .. } => match handle.get_current().await {
                Ok(resolved_mode) => resolved_mode.connection_mode,
                Err(err) => {
                    tracing::error!(
                        "Failed to resolve an access method, falling back to DIRECT: {err}"
                    );
                    ApiConnectionMode::Direct
                }
            },
        }
    }

    /// Ask the source to rotate to a new connection mode. No-op for static sources.
    pub async fn rotate(&self) {
        match self {
            Self::Static(_) => {}
            Self::Dynamic { handle, .. } => {
                let _ = handle.rotate().await;
            }
        }
    }
}

#[derive(Clone, Debug, PartialEq, Deserialize, Serialize)]
pub enum ApiConnectionMode {
    /// Connect directly to the target.
    Direct,
    /// Connect to the destination via a proxy.
    Proxied(ProxyConfig),
}

impl fmt::Display for ApiConnectionMode {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            ApiConnectionMode::Direct => write!(f, "Direct"),
            ApiConnectionMode::Proxied(proxy_config) => write!(f, "Proxied({:?})", proxy_config),
        }
    }
}

#[derive(Clone, Debug, PartialEq, Deserialize, Serialize)]
pub enum ProxyConfig {
    Shadowsocks(proxy::Shadowsocks),
    Socks5Local(proxy::Socks5Local),
    Socks5Remote(proxy::Socks5Remote),
    EncryptedDnsProxy(mullvad_encrypted_dns_proxy::config::ProxyConfig),
    DomainFronting(DfConfigResolved),
}

impl ProxyConfig {
    /// Returns the remote endpoint describing how to reach the proxy.
    fn get_endpoint(&self) -> Endpoint {
        match self {
            ProxyConfig::Shadowsocks(shadowsocks) => {
                Endpoint::from_socket_address(shadowsocks.endpoint, TransportProtocol::Tcp)
            }
            ProxyConfig::Socks5Local(local) => local.remote_endpoint,
            ProxyConfig::Socks5Remote(remote) => {
                Endpoint::from_socket_address(remote.endpoint, TransportProtocol::Tcp)
            }
            ProxyConfig::EncryptedDnsProxy(proxy) => {
                let addr = SocketAddr::V4(proxy.addr);
                Endpoint::from_socket_address(addr, TransportProtocol::Tcp)
            }
            ProxyConfig::DomainFronting(config) => {
                // TODO: The result of this function is presently passed to the tunnel state
                // machine, where connections to this address is allowed to leak in the BLOCKED
                // and CONNECTING states. This needs to be refactored, due to two reasons:
                // - Domain Fronting requires a DNS lookup to work. This lookup will not work
                //   in the BLOCKED/CONNECTING states.
                // - The DNS lookup will return *multiple* potential IP addresses, and we will
                //   attempt request to all of them if necessary.
                // - We shouldn't allow all (root) processes to leak traffic to those addresses,
                //   since they are used for many things, not just our API proxy.
                //
                // For now, we're passing `addrs.first()` to make this compile, but Domain Fronting
                // will be broken in those states anyway due to the aforementioned DNS issue.
                let &addr = config.addrs.first();
                Endpoint::from_socket_address(addr, TransportProtocol::Tcp)
            }
        }
    }
}

impl From<proxy::CustomProxy> for ProxyConfig {
    fn from(value: proxy::CustomProxy) -> Self {
        match value {
            proxy::CustomProxy::Shadowsocks(shadowsocks) => ProxyConfig::Shadowsocks(shadowsocks),
            proxy::CustomProxy::Socks5Local(socks) => ProxyConfig::Socks5Local(socks),
            proxy::CustomProxy::Socks5Remote(socks) => ProxyConfig::Socks5Remote(socks),
        }
    }
}

impl From<mullvad_encrypted_dns_proxy::config::ProxyConfig> for ProxyConfig {
    fn from(value: mullvad_encrypted_dns_proxy::config::ProxyConfig) -> Self {
        ProxyConfig::EncryptedDnsProxy(value)
    }
}

impl ApiConnectionMode {
    /// Reads the proxy config from `CURRENT_CONFIG_FILENAME`.
    /// This returns `ApiConnectionMode::Direct` if reading from disk fails for any reason.
    pub async fn try_from_cache(cache_dir: &Path) -> Self {
        Self::from_cache(cache_dir).await.unwrap_or_else(|error| {
            tracing::error!(
                "{}",
                error.display_chain_with_msg("Failed to read API endpoint cache")
            );
            ApiConnectionMode::Direct
        })
    }

    /// Reads the proxy config from `CURRENT_CONFIG_FILENAME`.
    /// If the file does not exist, this returns `Ok(ApiConnectionMode::Direct)`.
    #[instrument(level = Level::TRACE, ret)]
    async fn from_cache(cache_dir: &Path) -> io::Result<Self> {
        let path = cache_dir.join(CURRENT_CONFIG_FILENAME);
        match fs::read_to_string(path).await {
            Ok(s) => serde_json::from_str(&s).map_err(|error| {
                tracing::error!(
                    "{}",
                    error.display_chain_with_msg(&format!(
                        "Failed to deserialize \"{CURRENT_CONFIG_FILENAME}\""
                    ))
                );
                io::Error::other("deserialization failed")
            }),
            Err(error) => {
                if error.kind() == io::ErrorKind::NotFound {
                    Ok(ApiConnectionMode::Direct)
                } else {
                    Err(error)
                }
            }
        }
    }

    /// Stores this config to `CURRENT_CONFIG_FILENAME`.
    #[instrument(level = Level::TRACE, ret)]
    pub async fn save(&self, cache_dir: &Path) -> io::Result<()> {
        let mut file = mullvad_fs::AtomicFile::new(cache_dir.join(CURRENT_CONFIG_FILENAME)).await?;
        let json = serde_json::to_string_pretty(self)
            .map_err(|_| io::Error::other("serialization failed"))?;
        file.write_all(json.as_bytes()).await?;
        file.write_all(b"\n").await?;
        file.finalize().await
    }

    /// Attempts to remove `CURRENT_CONFIG_FILENAME`, if it exists.
    #[instrument(level = Level::TRACE)]
    pub async fn try_delete_cache(cache_dir: &Path) {
        let path = cache_dir.join(CURRENT_CONFIG_FILENAME);
        if let Err(err) = fs::remove_file(path).await
            && err.kind() != std::io::ErrorKind::NotFound
        {
            tracing::error!(
                "{}",
                err.display_chain_with_msg("Failed to remove old API config")
            );
        }
    }

    /// Returns the remote endpoint required to reach the API, or `None` for
    /// `ApiConnectionMode::Direct`.
    pub fn get_endpoint(&self) -> Option<Endpoint> {
        match self {
            ApiConnectionMode::Direct => None,
            ApiConnectionMode::Proxied(proxy_config) => Some(proxy_config.get_endpoint()),
        }
    }

    pub fn is_proxy(&self) -> bool {
        *self != ApiConnectionMode::Direct
    }
}

/// Implements `Connection` by wrapping a type.
pub struct ConnectionDecorator<T: AsyncRead + AsyncWrite>(pub T);

impl<T: AsyncRead + AsyncWrite + Unpin> AsyncRead for ConnectionDecorator<T> {
    fn poll_read(
        mut self: Pin<&mut Self>,
        cx: &mut task::Context<'_>,
        buf: &mut ReadBuf<'_>,
    ) -> Poll<io::Result<()>> {
        Pin::new(&mut self.0).poll_read(cx, buf)
    }
}

impl<T: AsyncRead + AsyncWrite + Unpin> AsyncWrite for ConnectionDecorator<T> {
    fn poll_write(
        mut self: Pin<&mut Self>,
        cx: &mut task::Context<'_>,
        buf: &[u8],
    ) -> Poll<io::Result<usize>> {
        Pin::new(&mut self.0).poll_write(cx, buf)
    }

    fn poll_flush(mut self: Pin<&mut Self>, cx: &mut task::Context<'_>) -> Poll<io::Result<()>> {
        Pin::new(&mut self.0).poll_flush(cx)
    }

    fn poll_shutdown(mut self: Pin<&mut Self>, cx: &mut task::Context<'_>) -> Poll<io::Result<()>> {
        Pin::new(&mut self.0).poll_shutdown(cx)
    }
}

trait Connection: AsyncRead + AsyncWrite + Unpin + Send {}

impl<T: AsyncRead + AsyncWrite + Unpin + Send> Connection for T {}

/// Stream that represents a Mullvad API connection
pub struct ApiConnection(Box<dyn Connection>);

impl ApiConnection {
    pub fn new<T: AsyncRead + AsyncWrite + Unpin + Send + 'static>(conn: Box<T>) -> Self {
        Self(conn)
    }
}

impl AsyncRead for ApiConnection {
    fn poll_read(
        mut self: Pin<&mut Self>,
        cx: &mut task::Context<'_>,
        buf: &mut ReadBuf<'_>,
    ) -> Poll<io::Result<()>> {
        let poll = Pin::new(&mut self.0).poll_read(cx, buf);
        tracing::trace!(name: "ApiConnection::poll_read", return = ?poll);
        poll
    }
}

impl AsyncWrite for ApiConnection {
    fn poll_write(
        mut self: Pin<&mut Self>,
        cx: &mut task::Context<'_>,
        buf: &[u8],
    ) -> Poll<io::Result<usize>> {
        let poll = Pin::new(&mut self.0).poll_write(cx, buf);
        tracing::trace!(name: "ApiConnection::poll_write", buf_len = buf.len(), return = ?poll);
        poll
    }

    fn poll_flush(mut self: Pin<&mut Self>, cx: &mut task::Context<'_>) -> Poll<io::Result<()>> {
        let poll = Pin::new(&mut self.0).poll_flush(cx);
        tracing::trace!(name: "ApiConnection::poll_flush", return = ?poll);
        poll
    }

    fn poll_shutdown(mut self: Pin<&mut Self>, cx: &mut task::Context<'_>) -> Poll<io::Result<()>> {
        let poll = Pin::new(&mut self.0).poll_shutdown(cx);
        tracing::trace!(name: "ApiConnection::poll_shutdown", return = ?poll);
        poll
    }

    fn poll_write_vectored(
        mut self: Pin<&mut Self>,
        cx: &mut task::Context<'_>,
        bufs: &[io::IoSlice<'_>],
    ) -> Poll<io::Result<usize>> {
        let poll = Pin::new(&mut self.0).poll_write_vectored(cx, bufs);
        tracing::trace!(name: "ApiConnection::poll_write_vectored", return = ?poll);
        poll
    }

    fn is_write_vectored(&self) -> bool {
        self.0.is_write_vectored()
    }
}

impl fmt::Debug for ApiConnection {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.debug_tuple("ApiConnection").finish_non_exhaustive()
    }
}
