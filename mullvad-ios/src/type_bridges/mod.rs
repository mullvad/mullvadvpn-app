use std::net::IpAddr;

#[cfg(any(target_os = "ios", target_os = "tvos"))]
pub mod api;
#[cfg(any(target_os = "ios", target_os = "tvos"))]
pub mod error;

pub struct UniIpAddr(pub IpAddr);
uniffi::custom_type!(UniIpAddr, String, {
    lower: |time_interval| time_interval.0.to_string(),
    try_lift: |val| Ok(UniIpAddr(val.parse().unwrap()))
});
