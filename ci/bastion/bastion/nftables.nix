{ options, ... }:
let
  opts = options;
in
{
  networking.nftables.enable = true;
  networking.nftables.tables = {
    wg-peer-acl = {
      family = "inet";
      content = ''
        chain forward {
          type filter hook forward priority 0; policy drop;

          # Drop invalid, accept established/related
          ct state vmap { invalid : drop, established : accept, related : accept }

          # Permit ICMP for diagnostics
          meta l4proto { icmp, ipv6-icmp } accept

          # Only forward traffic that stays inside ${opts.wireguardInterfaceName}
          iifname "${opts.wireguardInterfaceName}" oifname "${opts.wireguardInterfaceName}" goto wg-peer-rules

          # Anything else (wg0 -> eth0, eth0 -> wg0, etc.) is denied
          reject with icmpx type admin-prohibited
        }

        chain wg-peer-rules {
          # Example: Peer A may SSH and HTTPS to Peer B
          ip saddr 10.200.0.2 ip daddr 10.200.0.3 \
             tcp dport { 22, 443 } accept

          # Example: Peer B may SSH back to Peer A
          ip saddr 10.200.0.3 ip daddr 10.200.0.2 \
             tcp dport 22 accept

          # Default deny with a clear ICMP message
          drop with icmpx type admin-prohibited
        }
      '';
    };
  };
}
