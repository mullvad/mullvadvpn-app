{
  system ? "aarch64-linux",
  pkgs ? import <nixpkgs> { inherit system; },
  nix-net-lib,
}:

let
  lib = pkgs.lib;

  # Two client keypairs, generated at build time.
  clientKeys =
    pkgs.runCommand "bastion-test-client-keys" { nativeBuildInputs = [ pkgs.wireguard-tools ]; }
      ''
        mkdir -p $out
        for name in a b; do
          wg genkey > $out/client-$name.key
          wg pubkey < $out/client-$name.key > $out/client-$name.pub
        done
      '';

  serverKeys =
    pkgs.runCommand "bastion-test-server-keys" { nativeBuildInputs = [ pkgs.wireguard-tools ]; }
      ''
        mkdir -p $out
        wg genkey > $out/bastion-server.key
        wg pubkey < $out/bastion-server.key > $out/bastion-server.pub
      '';
  clientPublicKey = name: lib.trim (builtins.readFile "${clientKeys}/client-${name}.pub");

  # Maps the short name to the peer description used in bastion.clientAddresses.
  peerDescription = {
    a = "test client a";
    b = "test client b";
  };

  # Builds a client node module for the given short name ("a" or "b").
  mkClient =
    name:
    { nodes, ... }:
    let
      bastionCfg = nodes.bastion.bastion;
      bastionUnderlayIp = nodes.bastion.networking.primaryIPAddress;
      clientAddress = bastionCfg.clientAddresses.${peerDescription.${name}};
    in
    {
      environment.systemPackages = [ pkgs.wireguard-tools ];

      networking.wireguard.interfaces.${bastionCfg.wireguardInterfaceName} = {
        ips = [ "${clientAddress}/32" ];
        privateKeyFile = "${clientKeys}/client-${name}.key";
        peers = [
          {
            publicKey = bastionCfg.wireguardPublicKey;
            endpoint = "${bastionUnderlayIp}:${toString bastionCfg.wireguardPort}";
            allowedIPs = [ bastionCfg.network ];
            persistentKeepalive = 25;
          }
        ];
      };
    };
in
pkgs.testers.runNixOSTest {
  name = "appteam-bastion";

  nodes.bastion = { lib, ... }: {
    imports = [
      nix-net-lib.nixosModules.default
      ../configuration.nix
    ];

    boot.kernel.sysctl."net.ipv4.conf.all.log_martians" = 1;
    networking.firewall.logReversePathDrops = true;
    bastion.wireguardEndpoint = lib.mkForce "bastion";

    bastion.wireguardPrivateKeyPath = "${serverKeys}/bastion-server.key";
    bastion.wireguardPublicKey = lib.trim (builtins.readFile "${serverKeys}/bastion-server.pub");

    bastion.peers = lib.mkForce [
      {
        description = peerDescription.a;
        publicKey = clientPublicKey "a";
      }
      {
        description = peerDescription.b;
        publicKey = clientPublicKey "b";
      }
    ];

    bastion.peerPolicy = [
      {
        from = peerDescription.a;
        to = peerDescription.b;
      }
      {
        from = peerDescription.b;
        to = peerDescription.a;
      }
    ];

    users.users.appteam.openssh.authorizedKeys.keys = [ "some-key" ];
  };

  nodes.clientA = mkClient "a";
  nodes.clientB = mkClient "b";

  testScript =
    { nodes, ... }:
    let
      bastionCfg = nodes.bastion.bastion;
      iface = bastionCfg.wireguardInterfaceName;
      port = toString bastionCfg.wireguardPort;
      bastionUnderlayIp = nodes.bastion.networking.primaryIPAddress;
      addrA = bastionCfg.clientAddresses.${peerDescription.a};
      addrB = bastionCfg.clientAddresses.${peerDescription.b};
    in
    ''
      bastion.wait_for_unit("default.target")
      clientA.wait_for_unit("default.target")
      clientB.wait_for_unit("default.target")

      # SSH
      ## Running and enabled
      bastion.wait_for_unit("sshd.service")
      bastion.wait_for_open_port(22)

      # WireGuard
      ## Configuration
      bastion.succeed("wg show ${iface} listen-port | grep -qx ${port}")

      ## Reachability
      bastion.wait_until_succeeds("ss -lun | grep -q ':${port} '", timeout=15)
      clientA.wait_until_succeeds("nc -z -w 3 ${bastionCfg.gateway} 22", timeout=15)
      clientA.fail("nc -z -w 3 ${bastionUnderlayIp} 22")

      # Only the wireguard interface forwards.
      bastion.succeed("sysctl -n net.ipv4.conf.all.forwarding | grep -qx 0")
      bastion.succeed("sysctl -n net.ipv4.conf.${iface}.forwarding | grep -qx 1")

      # Tunnels up and handshaken on all three nodes.
      bastion.wait_until_succeeds("wg show ${iface} latest-handshakes | awk '$1 == \"${clientPublicKey "a"}\" && $2 > 0' | grep -q .")
      bastion.wait_until_succeeds("wg show ${iface} latest-handshakes | awk '$1 == \"${clientPublicKey "b"}\" && $2 > 0' | grep -q .")

      clientA.wait_until_succeeds("wg show ${iface} latest-handshakes | awk '$1 == \"${bastionCfg.wireguardPublicKey}\" && $2 > 0' | grep -q .")
      clientB.wait_until_succeeds("wg show ${iface} latest-handshakes | awk '$1 == \"${bastionCfg.wireguardPublicKey}\" && $2 > 0' | grep -q .")

      # Allowed: A <-> B through the bastion
      clientA.wait_until_succeeds("ping -c 1 -W 2 ${addrB}", timeout=15)
      clientB.wait_until_succeeds("ping -c 1 -W 2 ${addrA}", timeout=15)

      # Blocked: Bastion drops pings
      clientA.fail("ping -c 1 -W 1 ${bastionUnderlayIp}", timeout=15)
      clientB.fail("ping -c 1 -W 1 ${bastionUnderlayIp}", timeout=15)
    '';
}
