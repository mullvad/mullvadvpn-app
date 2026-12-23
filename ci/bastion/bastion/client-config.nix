{ lib }:
{
  address,
  serverPublicKey,
  endpoint,
  allowedIPs,
}:
lib.generators.toINI { } {
  Interface = {
    PrivateKey = "@PRIVATE_KEY@";
    Address = address;
  };
  Peer = {
    PublicKey = serverPublicKey;
    Endpoint = endpoint;
    AllowedIPs = allowedIPs;
    PersistentKeepalive = "25";
  };
}
