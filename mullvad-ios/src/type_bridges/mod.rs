use std::net::{IpAddr, Ipv4Addr, Ipv6Addr, SocketAddr};

#[cfg(any(target_os = "ios", target_os = "tvos"))]
pub mod api;
#[cfg(any(target_os = "ios", target_os = "tvos"))]
pub mod error;

#[derive(Debug, Clone, Copy)]
pub struct UniIpAddr(pub IpAddr);
#[cfg(any(target_os = "ios", target_os = "tvos"))]
uniffi::custom_type!(UniIpAddr, String, {
    lower: |ip| ip.0.to_string(),
    try_lift: |val| Ok(UniIpAddr(val.parse().unwrap()))
});

#[derive(Debug, Clone, Copy)]
pub struct UniIpv4Addr(pub Ipv4Addr);
#[cfg(any(target_os = "ios", target_os = "tvos"))]
uniffi::custom_type!(UniIpv4Addr, String, {
    lower: |ip| ip.0.to_string(),
    try_lift: |val| Ok(UniIpv4Addr(val.parse().unwrap()))
});

#[derive(Debug, Clone, Copy)]
pub struct UniIpv6Addr(pub Ipv6Addr);
#[cfg(any(target_os = "ios", target_os = "tvos"))]
uniffi::custom_type!(UniIpv6Addr, String, {
    lower: |ip| ip.0.to_string(),
    try_lift: |val| Ok(UniIpv6Addr(val.parse().unwrap()))
});

#[derive(Debug, Clone, Copy)]
pub struct UniSocketAddr(pub SocketAddr);
#[cfg(any(target_os = "ios", target_os = "tvos"))]
uniffi::custom_type!(UniSocketAddr, String, {
    lower: |addr| addr.0.to_string(),
    try_lift: |val| Ok(UniSocketAddr(val.parse().unwrap()))
});
