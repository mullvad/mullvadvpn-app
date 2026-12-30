{
  lib,
  config,
  ...
}:
let
  base64Type = lib.types.strMatching "([A-Za-z0-9+/]{4})*(([A-Za-z0-9+/]{2}==)|([A-Za-z0-9+/]{3}=))?";
  inherit (lib) types;
in
{
  options = {
    name = lib.mkOption { type = types.str; };
    publicKey = lib.mkOption { type = base64Type; };
    description = lib.mkOption { type = types.str; };
    ip = lib.mkOption { type = types.str; }; # bare address; swap for a netLib type after checking the source
    wireGuardConfig = lib.mkOption { type = types.attrs; };
  };

  config.wireGuardConfig = {
    PublicKey = config.publicKey;
    AllowedIPs = [ "${config.ip}/32" ];
  };
}
