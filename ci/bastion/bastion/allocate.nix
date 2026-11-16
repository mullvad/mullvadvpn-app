{
  lib,
  netLib,
}:

let
  isUsable = gateway: ip: ip != gateway && !lib.hasSuffix ".0" ip && !lib.hasSuffix ".255" ip;

  addressFor =
    network: peer:
    netLib.hashedAddress {
      inherit network;
      salt = peer.publicKey;
      name = peer.description;
    };

  build =
    gateway: peer: ip:
    if !(isUsable gateway ip) then
      throw "Reserved address ${ip} for peer ${peer.description}"
    else
      {
        inherit (peer) publicKey description;
        inherit ip;
        wireGuardConfig = {
          PublicKey = peer.publicKey;
          AllowedIPs = [ "${ip}/32" ];
        };
      };

  assertUniqueAddressesWithPeers =
    network: peers: gateway:
    let
      ips = map (addressFor network) peers;
      groups = lib.groupBy (ip: ip) ips;
      duplicates = lib.filterAttrs (_: g: lib.length g > 1) groups;

      describe =
        ip: _:
        let
          matches = lib.filter (p: addressFor network p == ip) peers;
        in
        "${ip} (${lib.concatMapStringsSep ", " (p: p.description) matches})";
    in
    if duplicates == { } then
      ips
    else
      throw "assertUniqueAddresses: duplicate addresses: ${lib.concatStringsSep "; " (lib.mapAttrsToList describe duplicates)}";

  assignAll =
    peers: network: gateway:
    let
      checked = assertUniqueAddressesWithPeers network peers gateway;
    in
    lib.zipListsWith (build gateway) peers checked;

in
{
  inherit assignAll;
}
