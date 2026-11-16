{
  lib,
  netLib,
  network,
  gateway,
}:
let
  isUsable = ip: ip != gateway && !lib.hasSuffix ".0" ip && !lib.hasSuffix ".255" ip;

  addressFor =
    peer:
    netLib.hashedAddress {
      inherit network;
      salt = peer.publicKey;
      name = peer.description;
    };

  build =
    peer: ip:
    if !isUsable ip then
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

  # Adapted from upstream to show the "name" upon conflict
  # https://github.com/0xCCF4/nix-net-lib/blob/040fcef6f7db46d7c09d52a7df2373c81aa48857/lib.nix#L1187-L1197
  assertUniqueAddressesWithPeers =
    peers:
    let
      ips = map addressFor peers;
      groups = lib.groupBy (ip: ip) ips; # same grouping logic
      duplicates = lib.filterAttrs (_: g: lib.length g > 1) groups;

      describe =
        ip: _:
        let
          matches = lib.filter (p: addressFor p == ip) peers;
        in
        "${ip} (${lib.concatMapStringsSep ", " (p: p.description) matches})";
    in
    if duplicates == { } then
      ips
    else
      throw "assertUniqueAddresses: duplicate addresses: ${lib.concatStringsSep "; " (lib.mapAttrsToList describe duplicates)}";

  assignAll =
    peers:
    let
      checked = assertUniqueAddressesWithPeers peers;
    in
    lib.zipListsWith build peers checked;
in
{
  inherit assignAll;
}
