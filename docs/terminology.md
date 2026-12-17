# Terminology

Terms used in the Mullvad VPN app documentation, each with exactly one meaning.

<!-- Keep the terms in alphabetical order. -->

<!--
TODO: Update the other documents in this folder, such as security.md, known-issues.md,
relay-selector.md and split-tunneling.md, to use these terms and link here instead of defining
their own.
-->

### Anti-censorship

Measures that help establish a tunnel on networks that block VPN traffic: a non-default WireGuard
port, or [obfuscation](#obfuscation). The app's setting that selects such a measure is also named
"Anti-censorship". The code often calls all of these measures "obfuscation".

### API access method

A way to reach the [Mullvad API](#mullvad-api): directly, or through a proxy. An API access method
is not an [anti-censorship](#anti-censorship) measure, because it carries Mullvad API traffic and
not tunnel traffic.

### Auto-connect

A setting of the [system service](#system-service). When the setting is on, the system service
connects when it starts. The desktop graphical interface has a separate "Auto-connect" setting. The
desktop graphical interface enables the system service's setting only when the graphical interface's
"Auto-connect" and "Launch app on start-up" settings are both on.

### Custom relay

A user-configured WireGuard server that the device connects to in place of any [VPN
relay](#vpn-relay). The custom relay is the only server in the tunnel's path, so
[multihop](#multihop) is not available with a custom relay. Compare [custom VPN](#custom-vpn).

### Custom VPN

A user-configured WireGuard server, reached through a second tunnel inside the tunnel to the [VPN
relay](#vpn-relay). Only traffic to the addresses configured for the custom VPN goes to that server.
Compare [custom relay](#custom-relay).

### DAITA

Defense against AI-guided traffic analysis. Padding and cover traffic between the device and the
[entry relay](#entry-relay).

### Entry relay

The [VPN relay](#vpn-relay) the device connects to. Without [multihop](#multihop), it is also the
[exit relay](#exit-relay).

### Excluded application

An application whose traffic bypasses the tunnel, through [split tunneling](#split-tunneling).

### Exit relay

The [VPN relay](#vpn-relay) where traffic leaves for the internet. Without [multihop](#multihop),
it is also the [entry relay](#entry-relay).

### Leak

Traffic that leaves the device in a way the [security policy](#security-policy) does not allow.

### Local network sharing

A setting that allows local network traffic outside the tunnel in [secured
states](threat-model.md#the-core-guarantee). "Allow LAN" in the code.

### Lockdown mode

A setting that blocks traffic also while disconnected, which makes the disconnected state a [secured
state](threat-model.md#the-core-guarantee). On Android, lockdown mode is the system setting "Block
connections without VPN". The app has no lockdown mode on iOS.

### Management interface

The channel through which a frontend controls the component that manages tunnels. On desktop and
Android, the management interface is a local inter-process interface. On iOS, the management
interface uses the operating system's Network Extension framework.

### Mullvad API

The REST API at `api.mullvad.net`, used for example for account management and the
[relay list](#relay-list). Always written "Mullvad API", never just "API".

### Multihop

Routing traffic through an [entry relay](#entry-relay) and then a separate
[exit relay](#exit-relay).

### Obfuscation

Wrapping WireGuard packets in another protocol, such as UDP-over-TCP or Lightweight WireGuard
Obfuscation (LWO). One kind of [anti-censorship](#anti-censorship).

### Quantum-resistant tunnel

A tunnel whose pre-shared key is negotiated with post-quantum algorithms through the
[tunnel configuration service](#tunnel-configuration-service).

### Real IP address

The public IP address the device's traffic has without the VPN.

### Relay address override

A user-imported file that replaces [VPN relay](#vpn-relay) IP addresses. "IP overrides" in the
code.

### Relay list

The [VPN relays](#vpn-relay) with their addresses, public keys and features, downloaded from the
[Mullvad API](#mullvad-api).

### Security policy

The rules for what traffic is allowed and blocked in each [tunnel state](#tunnel-state).

### Split tunneling

A feature that makes selected applications, called
[excluded applications](#excluded-application), send their traffic outside the tunnel.

### System service

The Mullvad VPN background service on desktop, `mullvad-daemon`, commonly called "the daemon".

### Tunnel

A WireGuard VPN tunnel, for example between a device and a [VPN relay](#vpn-relay).

### Tunnel configuration service

A service on each [VPN relay](#vpn-relay), reachable only through the tunnel, that negotiates
[quantum-resistant tunnels](#quantum-resistant-tunnel) and [DAITA](#daita).

### Tunnel IP address

The device's address inside the tunnel. Mullvad assigns one tunnel IP address to each WireGuard key.

### Tunnel state

One of the states the app's tunnel can be in: disconnected, connecting, connected, disconnecting or
error.

### VPN relay

A WireGuard server operated by Mullvad that carries tunnel traffic onward, listed in the [relay
list](#relay-list). A user-configured WireGuard server that is used in place of a VPN relay is a
[custom relay](#custom-relay). Write "VPN relay" when the word stands alone. Compounds such as entry
relay and relay list leave out "VPN".
