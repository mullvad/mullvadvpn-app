# Mullvad VPN app threat model

This document defines what the Mullvad VPN app protects, whom it protects against, and what it does
not attempt to protect against. This document is the source of truth for what the app must achieve,
and auditors, reviewers and developers can check the app against it. Sections not yet written are
listed under [Planned extensions](#planned-extensions).

## Related documents

- **[Security design specification](security.md)** - the concrete rules: what traffic is allowed and
  blocked in each tunnel state on each platform, and how components, privileges, interfaces and
  stored data are protected.
- **[Known issues](known-issues.md)** - where the app currently falls short of the properties in
  this document and the rules in the security design specification.
- **[Update mechanism threat model](../mullvad-update/threat-model.md)** - a separate model for
  downloading, verifying and installing app updates.
- **[Architecture](architecture.md)** - how the app is built.
- **[Terminology](terminology.md)** - the exact meaning of terms used in this document.

<!--
The first occurrence of each term defined in terminology.md links to its definition. When editing,
keep these links on the first occurrence, and link any newly used term.
-->

## Scope

This document covers the runtime security properties of the app as shipped and running on a user's
device: Windows, macOS, Linux, Android and iOS. That includes:

- the component that enforces the [security policy](terminology.md#security-policy)
- the frontends
- [tunnel](terminology.md#tunnel) establishment and operation
- communication with Mullvad infrastructure
- what the app stores on the device

The scope also includes the cryptographic code Mullvad has written itself: its WireGuard
implementation, and the construction that combines post-quantum key exchange results into a
WireGuard pre-shared key together with the protocol that negotiates that pre-shared key.

How Mullvad secures its own infrastructure is out of scope. What an attacker can achieve after
compromising a [VPN relay](terminology.md#vpn-relay) or the
[Mullvad API](terminology.md#mullvad-api) is in scope. This document also states what the app
guarantees while VPN relays and the Mullvad API are not compromised.

This document covers all platforms. Where a platform makes stronger protection possible, such as
isolating apps from each other on mobile, the requirements are stricter on that platform. Each such
difference is stated where it occurs.

## System overview

One component enforces the security policy and manages tunnels. On desktop it is a [system
service](terminology.md#system-service) running as administrator or root, started at boot and
running whether or not a user interface is open. On Android that component is the VPN service and on
iOS the packet tunnel provider app extension.

Users control that component through frontends: a graphical interface on every platform, plus a
command line interface on desktop. On desktop and Android the frontends reach it over a local
inter-process interface. On iOS the graphical interface reaches the packet tunnel provider app
extension through the operating system's Network Extension framework. This document calls both
channels the [management interface](terminology.md#management-interface).

Tunnels go to VPN relays operated by Mullvad, either to a single VPN relay or through two in
sequence ([multihop](terminology.md#multihop)). [Anti-censorship](terminology.md#anti-censorship)
measures can wrap the WireGuard packets in another protocol
([obfuscation](terminology.md#obfuscation)).

The app also communicates with the Mullvad API, for account data, device registration, [relay
lists](terminology.md#relay-list) and version information. In the connected state, Mullvad API
traffic goes through the tunnel. In every other state, Mullvad API traffic goes outside the tunnel.

The device stores the app's settings, the account number, and the device's identity: its ID, name,
WireGuard keys and assigned [tunnel IP addresses](terminology.md#tunnel-ip-address).

## Assumptions

The properties in this document rest on these assumptions. If an assumption is violated, the
properties derived from it do not hold.

**Cryptography.** The TLS 1.3 specification, rustls, the WireGuard protocol specification and the
third-party WireGuard implementations in use are assumed sound. Cryptographic code Mullvad has
written itself is not assumed sound, and is in scope.

**Quantum adversaries.** This document assumes no attacker currently has a cryptographically
relevant quantum computer, so the classical cryptography mentioned above holds today. This document
still considers harvest-now-decrypt-later: an attacker may record encrypted tunnel traffic now and
decrypt it once a quantum computer exists. [Quantum-resistant
tunnels](terminology.md#quantum-resistant-tunnel) protect tunnel traffic against
harvest-now-decrypt-later unless every post-quantum algorithm used is broken. Even with
quantum-resistant tunnels, a quantum computer can extract the device's WireGuard public key from
recorded WireGuard handshakes, which links that device's tunnels together until the key is rotated.

**Operating system.** The operating system is assumed not to be compromised or malicious. On a
compromised system no guarantee holds. An operating system that is not compromised can still behave
in a way that stops the app from upholding a property in this document, by design or because of a
bug. The app remains responsible for the property in that case, and the behavior is recorded in
known issues.

**Hardware.** Device hardware and firmware are assumed trusted. Hardware compromise voids all
guarantees.

**App authenticity.** Every installed file of the app is assumed to be the one Mullvad built and
distributed, including files that are not code, such as service definitions. This assumption does
not apply to packages built by others, such as Linux distributions. Delivery and update integrity
are covered by the [update mechanism threat model](../mullvad-update/threat-model.md). Build
pipeline and supply chain security are not runtime properties, and are out of scope.

**Mullvad's infrastructure.** VPN relays and the Mullvad API may be compromised, and their
compromise is in scope, see [Trust boundaries](#trust-boundaries).

## Assets

Assets whose exposure would harm the user directly are listed first. [Trust
boundaries](#trust-boundaries) defines what a VPN relay, the Mullvad API and other parties are
allowed to see.

1. **Real IP address** - the public IP address the device's traffic has without the VPN, and what it
   reveals about the user's location and internet service provider.
2. **Tunnel IP address** - the device's address inside the tunnel. Mullvad assigns one tunnel IP
   address to each WireGuard key, and the address is the same on every VPN relay, so it can be used
   to link the device's sessions across VPN relays until the key is rotated.
3. **Destination identity** - what the user connects to: destination addresses and the domain names
   the device resolves.
4. **End-to-end identity** - the link between a real IP address and a destination identity, which
   tells which user communicates with which destination. Knowing users' real IP addresses, and
   separately knowing the destinations of traffic, does not reveal the link. The link is revealed
   when a single party, or parties acting together, can match a real IP address to its destinations.
   Preventing that is the primary purpose of the product.
5. **Traffic content** - the data carried through the tunnel.
6. **Traffic metadata** - timing, volume and packet sizes of the encrypted traffic, observable even
   when its content is not.
7. **Unobservability of VPN use** - keeping secret that the user runs a VPN at all. For users facing
   a censor that punishes VPN use, exposure of that fact is a safety concern.

The app must also protect the following, because they give access to the assets above or to the
user's account.

8. **Tunnel key material** - WireGuard private keys and pre-shared keys. A stolen private key lets
   an attacker impersonate the device to the VPN relay and receive traffic sent to the device's
   tunnel IP address. Because of forward secrecy, a stolen private key does not decrypt recorded
   traffic. Against a quantum computer, recorded traffic stays confidential only while the
   pre-shared key is secret.
9. **Account number, Mullvad API access tokens and device identity** - these reveal nothing about
   the content or destinations of the user's traffic, but each Mullvad API request links them to the
   address the request is sent from. A compromised Mullvad API would learn that link. A compromised
   account number, or a Mullvad API access token while it is valid, lets an attacker use the
   account's paid time by registering their own devices, and cause denial of service by removing the
   user's devices or filling the device limit. Only the account number allows deleting the account.

## Attackers

### Local network attacker

- **Position:** another device on the same local network, such as on public Wi-Fi.
- **Capabilities:** can send traffic to the device and probe it, and can spoof local network
  protocols, such as address configuration and neighbor discovery. Spoofing these protocols may put
  the attacker on the network path.

### Network path attacker

- **Position:** anywhere the device's traffic passes on its way to a VPN relay, from the local
  router or access point to an internet service provider, a transit provider or the VPN relay's
  datacenter.
- **Capabilities:** can observe the traffic it carries, including ciphertext, timing and volume. It
  can record the traffic to decrypt it later. It can modify, inject, drop and redirect traffic. On
  the local network, it can also control address and route configuration. An attacker that also
  observes the traffic leaving the same VPN relay, for example at the VPN relay's datacenter, can
  match traffic entering the VPN relay to traffic leaving it by timing.

### Global passive observer

- **Position:** many points across the internet at once.
- **Capabilities:** can only observe, and can correlate timing and volume between the device side
  and the destination side.

Nation-states can hold this position, and so can technology companies whose networks see a large
share of internet traffic.

### Censor

- **Position:** controls the user's network access at provider or national scale.
- **Goals:** detect VPN use and block it, and in some jurisdictions identify users in order to
  punish them.
- **Capabilities:** can use deep packet inspection and protocol fingerprinting, enumerate and block
  published relay addresses and the Mullvad API, and actively probe suspected endpoints.

The anti-censorship measures are aimed at the censor. If the censor defeats the anti-censorship
measures, the censor can block the tunnel but cannot read or modify tunnel traffic. While the tunnel
is blocked, the app cannot establish a tunnel, so the device has no internet access as long as the
app stays in a secured state. Where VPN use is punished, detection may also endanger users.

### Malicious destination

- **Position:** a website or service the user connects to through the tunnel, including code
  running in the user's browser.
- **Goals:** learn the user's real IP address and identity, and link sessions over time.
- **Capabilities:** can see the traffic sent to it, and run code in the user's browser.

### Mobile third-party app

- **Position:** an untrusted app installed on the same mobile device.
- **Goals:** send traffic outside the tunnel, control the VPN, or extract information about the VPN
  and the user's account.
- **Capabilities:** can do what the operating system allows an ordinary app, including reaching the
  network through the tunnel.

### Physical attacker on a locked mobile device

- **Position:** holds the device, without the passphrase.
- **Capabilities:** can use the lock screen, notifications and anything else reachable without
  unlocking.

With what is reachable without unlocking, the physical attacker must not be able to disable the VPN,
or learn the account number, the device identity, or which VPN relay the device is connected to.
Extracting stored data from the device is out of scope, as the Data at rest item under [Out of
scope](#out-of-scope) states.

### Compromised VPN relay or Mullvad API server

- **Position:** controls a VPN relay the device connects to, or controls the Mullvad API, or can
  forge the Mullvad API's responses.
- **Capabilities:** stated under [Trust boundaries](#trust-boundaries).

### Mullvad itself

A malicious Mullvad can break every property in this document, because Mullvad builds the binary and
operates every VPN relay. Multihop does not help, because both VPN relays are Mullvad's. The app
itself cannot protect against a malicious Mullvad. Instead, open source code, reproducible builds on
Android and ongoing work on other platforms, and recurring external audits make it possible for
others to detect a malicious app. Work to reduce how much the app has to trust Mullvad's
infrastructure limits what a malicious Mullvad could do.

## Security properties

Properties are stated as absolute invariants. They describe what the app must achieve, not
necessarily what today's implementation achieves. Any violation is either a bug in the app or
undesired operating system behavior, as described under [Assumptions](#assumptions). Neither
weakens a property. Known violations that Mullvad cannot fix, has decided not to fix, or expects to
remain for a longer time are recorded in known issues. Other known violations are tracked in the
public issue tracker under the label [`threat model violation`]. The exception is an exploitable
vulnerability that Mullvad is fixing. Mullvad keeps such a vulnerability private until the source
code of the fix is published, because disclosing it earlier could harm users.

[`threat model violation`]: https://github.com/mullvad/mullvadvpn-app/issues?q=state%3Aopen%20label%3A%22threat%20model%20violation%22

### The core guarantee

The app groups its tunnel states into two kinds, secured and unsecured. In **secured** states, the
app blocks all traffic outside the VPN tunnel, apart from the exceptions listed below. In the
**unsecured** state, the app does not restrict traffic.

Secured states are: connecting, connected, disconnecting, error, and disconnected while [lockdown
mode](terminology.md#lockdown-mode) is enabled. The unsecured state is disconnected without lockdown
mode.

In secured states, the only traffic allowed outside the tunnel is:

- the tunnel's own encrypted traffic, including the obfuscation protocol that wraps it
- connections that the app opens to reach the Mullvad API through the [API access
  method](terminology.md#api-access-method) in use, in every secured state except the connected
  state, and the replies to those connections
- DNS queries to custom DNS resolvers in private address ranges, and their replies
- local network traffic when [local network sharing](terminology.md#local-network-sharing) is on
- traffic to and from [excluded applications](terminology.md#excluded-application), including
  incoming connections
- address configuration and neighbor discovery

Loopback traffic is not restricted, because it never leaves the device. Traffic the operating system
exempts from the VPN is not an allowed exception, and is recorded in known issues.

On desktop, the app enforces the core guarantee itself. On mobile, enforcement depends on the
operating system's VPN framework. On Android, lockdown mode is the system's "Block connections
without VPN" setting. The app has no lockdown mode on iOS. On iOS, keeping all traffic in the tunnel
in the secured states requires the app's "Force all apps" setting, which is off by default. Even
with that setting on, some traffic goes outside the VPN. iOS always exempts some of that traffic,
and the app chooses to leave the rest exempt. Where a mobile platform does not meet an invariant,
this is recorded in known issues.

### Blocking is set up in advance

The app sets up the firewall and system configuration as the first step when it enters a secured
state, so that traffic can only flow as the security policy allows. When the tunnel fails, the rules
that are already in place block traffic the policy does not allow while the app reconnects. The
rules also stay in place if the system service stops unexpectedly. The VPN industry often calls such
blocking a kill switch. This document avoids the term, because it suggests a reactive design. A
reactive design would have a window between failure and blocking. The app must have no such window,
as invariant 2 states.

### Invariants

The concrete rules that enforce the invariants below are in the [security design
specification](security.md).

#### Traffic and DNS

1. In secured states, no traffic leaves the device outside the tunnel and no traffic from outside
   the tunnel is accepted, apart from the exceptions listed under
   [The core guarantee](#the-core-guarantee).
2. There is never a window during which traffic does not conform to the security policy, including
   while the app changes tunnel state or applies a changed setting.
3. Invariants 1 and 2 hold from the moment the device is powered on, including the time before the
   app's own components have started. On desktop, this requires lockdown mode or the
   [auto-connect](terminology.md#auto-connect) setting to be enabled. On Android, this requires
   lockdown mode, which the system allows only when its "Always-on VPN" setting is also enabled. On
   iOS, this requires the app's "Force all apps" setting to be enabled, and that the app was in a
   secured state when the device was shut down.
4. In secured states, DNS queries from the system and from applications that are not excluded go
   only to the resolver on the exit relay, through the tunnel. When the user has configured custom
   DNS, the queries go only to the custom DNS resolvers instead: outside the tunnel to a resolver in
   a private address range, and through the tunnel to any other resolver.
5. Excluded applications communicate only outside the tunnel. The only exception is their DNS
   queries. Depending on the platform, the DNS queries of an excluded application go either outside
   the tunnel like its other traffic, or to the resolvers named in invariant 4, by the path named in
   invariant 4.
6. An attacker on the local network must not be able to learn more about the tunnel by sending
   traffic to the device than the attacker can learn by observing the device's traffic on the local
   network.

#### Key material

7. WireGuard private keys are generated on the device and are never sent to any remote party. Only
   the public keys are uploaded to the Mullvad API. The WireGuard private keys that the app stores
   on the device are readable only with administrator-level access to the device.
8. No unprivileged user or process can obtain a tunnel's WireGuard private key or post-quantum
   pre-shared key, through the management interface or in any other way. There are two exceptions,
   both for a private key that the user has entered:
   - The device's private key for a [custom relay](terminology.md#custom-relay) is exposed through
     the management interface. On desktop, any local process can therefore obtain that key. This is
     accepted.
   - The device's private key for a [custom VPN](terminology.md#custom-vpn) is exposed through the
     management interface on mobile only, where only the app's own frontend can reach the management
     interface. On desktop, the management interface does not expose that key, because any local
     process can reach the management interface.

#### Identifiers

9. On mobile, no app data, including account numbers and keys, leaves the device through the
   operating system's backup or device transfer mechanisms.
10. [Telemetry](logging-and-telemetry.md) contains nothing that identifies a user or device.
11. Local logs contain no account number, device identity or key material.
12. The app redacts account numbers, device identities and key material from problem reports before
    they are sent. The user can choose to include an account token. The account token is an internal
    identifier of the account, which only Mullvad can link to the account. The account token is not
    the account number and not a Mullvad API access token.

#### Integrity

13. The app does not weaken the security of the device it runs on, and is not a local privilege
    escalation vector. No unprivileged process may use the app to execute code with higher
    privileges, or to read or modify files that the process's own privileges do not allow, other
    than data the system service intentionally exposes through the management interface.
14. No input arriving over the network, including from the Mullvad API and VPN relays, may
    compromise the app's integrity, for example by causing code execution or memory corruption.
15. Release builds only accept the production Mullvad API, identified by its hostname and a pinned
    TLS root certificate, both set at build time. No runtime input, including API access methods,
    can change that identity.
16. The app never changes the user's settings based on data received over the network, including
    from the Mullvad API. The app does use data from the Mullvad API to set up tunnels, such as VPN
    relay addresses, public keys and obfuscation parameters.
17. No process on the device other than the app can reach the [tunnel configuration
    service](terminology.md#tunnel-configuration-service) on the VPN relay, which negotiates
    post-quantum keys and [DAITA](terminology.md#daita) for the device.

#### Optional layers must not weaken the tunnel

18. Anti-censorship measures expose no tunnel content, keys or real IP address beyond what plain
    WireGuard would. This invariant does not cover whether the use of Mullvad VPN can be recognized.
    An anti-censorship measure can make the use of Mullvad VPN recognizable in a new way, for
    example through a relay hostname in a TLS handshake.
19. When quantum-resistant tunnels are enabled and the post-quantum key exchange cannot complete,
    the app does not reach the connected state, and no traffic other than the key exchange is sent
    through a tunnel that lacks the post-quantum pre-shared key. The app stays in a secured state.
20. If a post-quantum algorithm turns out to be broken, the tunnel's security is no weaker than
    WireGuard without post-quantum key exchange.

#### Availability

21. An attacker on the network path can always deny service, and this is accepted. Denial of service
    must never cause a [leak](terminology.md#leak), or cause the app to establish a tunnel with
    weaker protection than the user's settings require. The app stays in a secured state.

### Principles

**No silent fallback.** When the user configures a security- or privacy-relevant setting, the app
uses exactly that setting and never falls back to another one. This holds in particular for a
fallback to a less secure setting. If the configured choice cannot be used, the operation fails. For
example, if the selected anti-censorship mechanism does not work, no tunnel is established. The app
picks an alternative only when a setting is in an automatic mode.

**User opt-in to a different trust model.** Some features only work by trusting a party the user
chooses. The user enables each one deliberately, and accepts the following worst case if that party
is malicious:

- **Local network sharing:** the local network can reach services on the device, and can observe
  the device's traffic to the local network.
- **API access method proxy:** the proxy can learn that the device is contacting the Mullvad API,
  sees traffic timing and volume, and can block the connection, but cannot read or alter Mullvad API
  content. The built-in API access methods that involve a third party are the one case in this list
  that is enabled without the user's opt-in. [The Mullvad API connection](#trust-boundaries) gives
  the reason.
- **Custom DNS resolver:** it sees the DNS queries and can return false replies.
- **[Relay address override](terminology.md#relay-address-override):** whoever supplied the override
  file can send the tunnel to any address. The server at that address cannot decrypt the tunnel
  without the VPN relay's private key, so it can only observe the ciphertext or drop it.
- **Custom relay:** its operator sees the device's real IP address, can read and alter all traffic
  leaving the tunnel, and can open new connections to services on the device.
- **Custom VPN:** a user-configured WireGuard server reached through the Mullvad tunnel. The
  operator of that server can read and alter all traffic leaving that server, but sees a Mullvad VPN
  relay's address and not the device's address.

**TLS connections other than the Mullvad API connection.** Every other HTTPS connection from the app
to a Mullvad-operated service uses the same TLS configuration as [the Mullvad API
connection](#trust-boundaries), including the pinned root certificate. One example is the connection
check that tells the frontends the exit IP address. The installer download during an in-app update
does not use that configuration, because the installer is downloaded from a third party's servers
and Mullvad does not control their certificates. The installer's integrity is protected by a
checksum from the signed update metadata, not by the TLS connection. Some API access methods and
obfuscation methods wrap traffic in a TLS or QUIC layer of their own. That layer is not
authenticated and is not a security boundary. Inside an API access method, the Mullvad API
connection provides the protection. Inside an obfuscation method, the WireGuard tunnel provides the
protection.

## Trust boundaries

**Local software on desktop is trusted.** Any local process can control the VPN through the
management interface, including an unprivileged process and a process of another user. Such a
process can read the account number, turn off lockdown mode, run programs outside the tunnel, and
configure a custom relay so that later traffic goes to a server the process chooses. Lockdown mode
and the app's other settings therefore protect only against software that does not change those
settings. No unprivileged process can obtain tunnel keys, apart from the exceptions in invariant 8,
so no unprivileged process can impersonate the device to the VPN relay. Trusting local software is a
permanent design decision, for two reasons. Users choose what they install. The app's frontends are
unprivileged processes, and they must be able to reach the management interface.

**Web content is a remote attacker.** Code running on a website is an attacker's code executing
inside a sandbox on the user's machine. Users choose what software to install. Users do not choose
in the same way what code a website runs: visiting a website runs code from that site and from any
third party the site includes. Web content must not be able to reach the management interface or
otherwise control the VPN. What happens inside the browser is the browser's responsibility. Some
browsers expose the addresses of the device's network interfaces to web code by design, for use with
WebRTC, and the app cannot prevent this. These addresses include the tunnel IP address. The tunnel
IP address stays the same until the WireGuard key is rotated, so it is a stable identifier during
that time. This exposure is accepted, and reducing the value of the tunnel IP address as an
identifier is future work.

**The desktop graphical interface has no contact with the network.** The graphical interface never
loads remote content and never opens network connections. It communicates only with the system
service, through the management interface. To send a problem report, it starts the app's problem
report tool, which is a separate program that makes its own network connection. A remote attacker
therefore has no direct way to reach the graphical interface. Some of the data that the system
service passes to the graphical interface originates from the network, for example from the Mullvad
API or from a VPN relay. The graphical interface only displays that data, and never runs it as code.
The graphical interface is local software, and is trusted on desktop like all other local software.

**Third-party apps on mobile are untrusted.** They must not be able to leak traffic, unlike local
software on desktop. They must also not be able to control the VPN, reach the management interface,
or read the account number or device identity. Hiding connection details from them is best-effort:
the operating system may expose VPN state, and any app with network access can determine the exit
address by asking a remote service. Mobile operating systems make app isolation achievable and
desktop ones do not, so app isolation is required only on mobile.

**The local network is trusted only when the user says so.** With local network sharing off, the
local network is treated as hostile. The app protects against any attack from the local network,
including a malicious router or an address configuration server advertising public addresses as
local. The one exception is a custom DNS resolver in a private address range: the device can send
DNS queries to that resolver, and the user trusts the resolver as the opt-in principle describes.
With local network sharing on, the device is exposed to the local network as it would be without a
VPN. Invariant 6 holds in both cases.

**A VPN relay sees what it carries.** With a single VPN relay, that VPN relay sees the user's real
IP address and their traffic. With multihop, the [entry relay](terminology.md#entry-relay) sees the
user's real IP address and the [exit relay](terminology.md#exit-relay) sees where the traffic goes,
so neither alone has both. DAITA protects traffic only between the device and the entry relay, so
DAITA gives no protection against a compromised entry relay. All traffic on the tunnel interface is
permitted in both directions, so a compromised or misconfigured VPN relay can open new connections
to services listening on that interface.[^incoming-tunnel-connections] The tunnel's cryptography
stops anyone other than the VPN relay from sending such traffic.

**The Mullvad API is trusted more than Mullvad would like.** The app currently depends on the
Mullvad API for the relay list, which contains the VPN relays' public keys. A compromised Mullvad
API could therefore serve a relay list with attacker-controlled keys, directing users through a
server that reads their traffic in the clear. That is the worst case. A compromised Mullvad API
could also remove VPN relays to concentrate users, misreport relay capabilities, refuse service, or
serve stale data. It cannot make the app change the user's settings, cannot obtain tunnel private
keys, and, on the platforms with in-app updates, cannot forge update metadata, which is signed
offline. Reducing the app's dependency on the Mullvad API is ongoing work. The app already checks a
[transparency log](https://www.sigsum.org/) for the relay list, but when the check fails, the app
only writes the failure to its log file and the list is still used, so the check gives no protection
yet. Enforcing the transparency check is the main planned step.

**The Mullvad API connection.** In every tunnel state, from every component of the app, and through
every API access method, Mullvad API traffic always uses:

- rustls, restricted to TLS 1.3
- a pinned root certificate
- only the hybrid post-quantum key exchange X25519MLKEM768

Recorded Mullvad API traffic is therefore protected against harvest-now-decrypt-later. An API access
method is a route to the Mullvad API: a direct connection, or a connection through a proxy. Some API
access methods are built in and enabled by default, and the user can add more. Every API access
method carries the TLS connection described above unchanged. Some API access methods add their own
encryption around that TLS connection. An observer who breaks the added encryption still cannot read
or alter Mullvad API content, because the TLS connection remains. An API access method may involve
third parties. Such a third party can learn that the device is contacting the Mullvad API, see
traffic timing and volume, and block the connection. Built-in API access methods are enabled without
the user opting in, because users on a censored network must be able to reach the Mullvad API
without first changing a setting.

**Other remote endpoints.** Apart from API access methods and anything the user configures, the app
contacts third parties only for platform services, such as app store version checks and purchases.
Account numbers, device identities and keys are never sent to a third party, and the app contains no
third-party analytics, advertising or crash reporting.

## Out of scope

- **What the user reveals through the tunnel.** The app protects the network layer. Signing into a
  personal account over the VPN identifies the user to that service.
- **Fingerprinting and side channels inside the browser.** Canvas and font fingerprinting, cache
  timing attacks, history probing and similar techniques operate above the network layer.
- **Browser sandbox escapes.** Web code that escapes into a native process becomes local software,
  which is trusted on desktop and is contained by the operating system's app sandbox on mobile.
- **Physical access to a desktop device.** The app does not protect against a person who has
  physical access to a desktop device, whether the device is locked or unlocked. Physical access to
  an unlocked mobile device is also out of scope.
- **Data at rest.** Protecting what the app stores against someone holding the device or its disk is
  done by full disk encryption, which is the responsibility of the operating system and the user.
  Protecting the stored WireGuard private keys against unprivileged software on a running device is
  in scope, as invariant 7 states.
- **End-to-end correlation by a global observer.** A low-latency VPN cannot prevent a global passive
  observer from correlating the traffic on the device side with the traffic on the destination side.
  Multihop and DAITA make the correlation harder.
- **Targeted correlation by an active attacker.** An attacker who can observe the device's tunnel
  traffic, and inject or disturb traffic toward a suspected destination or exit relay, can test
  whether the device communicates with that destination, without global visibility. Multihop and
  DAITA make the test harder. Targeted correlation is accepted.
- **Guaranteed unobservability of VPN use.** Plain WireGuard is easy to recognize, and
  anti-censorship measures make it harder only on a best-effort basis. Anyone who sees the traffic
  can also recognize a Mullvad VPN relay at either end of it, because the relay list is public.
  Observers before the VPN relay see the VPN relay's address as the destination address. The
  destination and observers after the VPN relay see the VPN relay's address as the source address.
- **Programs launched through [split tunneling](terminology.md#split-tunneling).** Starting them is
  a user action. What such a program does after it has started is out of scope, because the program
  is ordinary local software.
- **Mullvad's development practices and supply chain**, because they are not runtime properties of
  the app.
- **The update mechanism**, which has its own [threat model](../mullvad-update/threat-model.md).
- **How Mullvad operates and secures its own infrastructure**, as the [Scope](#scope) section
  states.

## Maintenance

The app team leads own this document. Revisit it when a feature changes what the app trusts or
exposes, when an audit or incident reveals an attacker capability not described here, or when a
stated property turns out not to hold.

### Planned extensions

The following will be added incrementally:

- what each attacker achieves against the app with its default settings
- each optional protection, such as multihop, DAITA and quantum-resistant tunnels, as an independent
  layer, with its assumptions and limitations
- where platform constraints change what is achievable, per platform
- features not yet described here

[^incoming-tunnel-connections]: Nothing in the app needs new incoming connections through the
    tunnel. The rule remains from the time when Mullvad offered port forwarding. Mullvad is working
    on blocking new incoming connections from VPN relays. Blocking them reduces how much the app has
    to trust a VPN relay, and limits the damage a compromised or misconfigured VPN relay can do.
