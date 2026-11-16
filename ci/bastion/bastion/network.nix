{ config, ... }:

{
  # NixOS wiki recommends systemd.network for routing flexibility
  systemd.network = {
    enable = true;

    netdevs."50-wg0" = {
      netdevConfig = {
        Kind = "wireguard";
        Name = "wg0";
      };
      wireguardConfig = {
        ListenPort = 51820;
        PrivateKeyFile = config.age.secrets.wg-bastion-key.path;
      };
      wireguardPeers = [
        {
          # Peer A
          PublicKey = "<PEER_A_PUBKEY>";
          AllowedIPs = [ "10.200.0.2/32" ];
        }
        {
          # Peer B
          PublicKey = "<PEER_B_PUBKEY>";
          AllowedIPs = [ "10.200.0.3/32" ];
        }
      ];
    };

    networks."50-wg0" = {
      matchConfig.Name = "wg0";
      address = [ "10.200.0.1/24" ];
      networkConfig = {
        IPv4Forwarding = true;
      };
    };
  };

}
