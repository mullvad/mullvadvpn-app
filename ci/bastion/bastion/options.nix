{
  lib,
  config,
  netLib,
  ...
}:
let
  cfg = config.bastion;
  inherit (lib) mkEnableOption mkIf types;
  allocate = import ./allocate.nix {
    inherit lib netLib;
    inherit (cfg) network gateway;
  };
  clientConfig = import ./client-config.nix { inherit lib; };

  base64Type = lib.types.strMatching "([A-Za-z0-9+/]{4})*(([A-Za-z0-9+/]{2}==)|([A-Za-z0-9+/]{3}=))?";
  peers = allocate.assignAll cfg.peers;
  prefixLength = lib.toInt (lib.last (lib.splitString "/" cfg.network));
  addrOf = desc: cfg.clientAddresses.${desc};
  wg = cfg.wireguardInterfaceName;
  pairs = map (p: "${addrOf p.from} . ${addrOf p.to}") cfg.peerPolicy;
in
{
  options.bastion = {
    enable = mkEnableOption "Bastion Configuration";

    network = lib.mkOption {
      type = netLib.types.ip4Network;
      default = "10.200.0.0/24";
      description = "Subnet for WireGuard peers, in normalized CIDR form.";
    };

    gateway = lib.mkOption {
      type = netLib.types.ip4NoMask;
      default = "10.200.0.1";
      description = "Bastion's own address inside `network`, without a mask.";
    };

    wireguardInterfaceName = lib.mkOption {
      type = types.nonEmptyStr;
      default = "wg0";
    };

    wireguardPublicKey = lib.mkOption {
      type = base64Type;
    };

    wireguardEndpoint = lib.mkOption {
      type = types.either netLib.types.ipNetwork types.str;
      description = "The endpoint over which the WireGuard connection flows (DNS or IP)";
    };

    # TODO: Research some secret management tools, and determine what we want
    wireguardPrivateKeyPath = lib.mkOption {
      description = "The Bastion's private WireGuard key";
      type = types.str;
    };

    wireguardPort = lib.mkOption {
      type = types.port;
      default = 51820;
    };

    peers = lib.mkOption {
      description = "Peers with their WireGuard public keys";
      type = types.listOf (
        types.submodule {
          options = {
            publicKey = lib.mkOption { type = base64Type; };
            description = lib.mkOption { type = types.nonEmptyStr; };
          };
        }
      );
      default = [ ];
    };

    peerPolicy = lib.mkOption {
      type = types.listOf (
        types.submodule {
          options = {
            from = lib.mkOption { type = types.str; };
            to = lib.mkOption { type = types.str; };
          };
        }
      );
      default = [ ];
      description = "Directed peer pairs, by description, allowed to forward between each other.";
    };

    clientAddresses = lib.mkOption {
      description = "Tunnel address allocated to each peer, keyed by peer description.";
      type = types.attrsOf netLib.types.ip4NoMask;
      readOnly = true;
    };

    clientConfigs = lib.mkOption {
      type = types.attrsOf types.str;
      readOnly = true;
    };
  };

  config = mkIf cfg.enable {
    assertions = [
      {
        assertion = (netLib.types.ip4WithinNetwork cfg.network).check cfg.gateway;
        message = "bastion.gateway (${cfg.gateway}) must lie inside bastion.network (${cfg.network}).";
      }
    ];

    boot.kernel.sysctl = {
      "net.ipv4.conf.all.send_redirects" = 0;
      "net.ipv4.conf.default.send_redirects" = 0;
    };

    bastion.clientAddresses = lib.listToAttrs (map (p: lib.nameValuePair p.description p.ip) peers);

    bastion.clientConfigs = lib.listToAttrs (
      map (
        p:
        lib.nameValuePair p.description (clientConfig {
          address = "${p.ip}/32";
          serverPublicKey = cfg.wireguardPublicKey;
          endpoint = "${toString cfg.wireguardEndpoint}:${toString cfg.wireguardPort}";
          allowedIPs = cfg.network;
        })
      ) peers
    );

    systemd.network = {
      netdevs."50-wg0" = {
        netdevConfig = {
          Kind = "wireguard";
          Name = wg;
        };
        wireguardConfig = {
          ListenPort = cfg.wireguardPort;
          PrivateKeyFile = cfg.wireguardPrivateKeyPath;
        };
        wireguardPeers = map (p: p.wireGuardConfig) peers;
      };

      networks."50-wg0" = {
        matchConfig.Name = wg;
        address = [ "${cfg.gateway}/${toString prefixLength}" ];
        networkConfig.IPv4Forwarding = true;
      };
    };

    networking = {
      firewall = {
        enable = lib.mkDefault false;
        filterForward = false;
        allowedUDPPorts = [ cfg.wireguardPort ];
        interfaces.${wg}.allowedTCPPorts = [ 22 ];
      };
      useNetworkd = true;

      nftables = {
        enable = true;

        ruleset =
          let
            pairs = map (e: "${addrOf e.from} . ${addrOf e.to}") cfg.peerPolicy;

            peerPairElements = lib.optionalString (pairs != [ ]) ''
              elements = { ${lib.concatStringsSep ", " pairs} }
            '';
          in
          ''
            table inet bastion {
              set peer_pairs {
                type ipv4_addr . ipv4_addr;
                ${peerPairElements}
              }

              chain prerouting {
                type filter hook prerouting priority raw; policy accept;
                fib saddr . iif oif missing drop
              }

              chain input {
                type filter hook input priority filter; policy drop;
                iif lo accept
                ct state invalid drop
                ct state established,related accept
                udp dport ${toString cfg.wireguardPort} accept
                iifname "${wg}" tcp dport 22 accept
                icmpv6 type { nd-neighbor-solicit, nd-neighbor-advert, nd-router-advert } accept
                counter drop
              }

              chain forward {
                type filter hook forward priority filter; policy drop;
                ct state invalid drop
                ct state established,related accept

                # wg -> wg peer pairs
                iifname "${wg}" oifname "${wg}" ip saddr . ip daddr @peer_pairs accept

                iifname "${wg}" counter log prefix "bastion-drop: " flags all drop
              }
            }
          '';
      };
    };
  };
}
