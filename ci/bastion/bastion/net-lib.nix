{ pkgs, lib, ... }:
let
  src = pkgs.fetchFromGitHub {
    owner = "0xCCF4";
    repo = "nix-net-lib";
    rev = "040fcef6f7db46d7c09d52a7df2373c81aa48857";
    sha256 = "sha256-GWhLn3BvzA0sOjPzdHJDL9a/zdF1A//25usRmEidT9o=";
  };
in
{
  _module.args.netLib = import "${src}/lib.nix" { inherit lib; };
}
