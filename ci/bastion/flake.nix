{
  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-26.11";
    nix-net-lib.url = "github:0xCCF4/nix-net-lib";
    nix-net-lib.inputs.nixpkgs-lib.follows = "nixpkgs";
  };

  outputs =
    {
      self,
      nixpkgs,
      nix-net-lib,
      ...
    }:
    let
      lib = nixpkgs.lib.extend nix-net-lib.libOverlay;

      guestSystems = [
        "aarch64-linux"
        "x86_64-linux"
      ];

      # Darwin hosts run Linux guests of the same CPU architecture.
      guestFor = system: builtins.replaceStrings [ "-darwin" ] [ "-linux" ] system;

      # Every nixpkgs-exposed system that has a supported guest.
      hostSystems = builtins.filter (
        system: builtins.elem (guestFor system) guestSystems
      ) lib.systems.flakeExposed;

      pkgsFor = system: nixpkgs.legacyPackages.${system};

      vmFor =
        system:
        (lib.nixosSystem {
          system = guestFor system;
          specialArgs = { inherit nixpkgs; };
          modules = [
            nix-net-lib.nixosModules.default
            ./configuration.nix
            {
              virtualisation.vmVariant.virtualisation.host.pkgs = pkgsFor system;
            }
          ];
        }).config.system.build.vm;

      forAllHosts = lib.genAttrs hostSystems;

      guests = lib.genAttrs [ "aarch64-linux" "x86_64-linux" ] (
        guestSystem:
        lib.nixosSystem {
          system = guestSystem;
          specialArgs = { inherit nixpkgs; };
          modules = [
            nix-net-lib.nixosModules.default
            ./configuration.nix
          ];
        }
      );
    in
    {
      nixosConfigurations.appteam-bastion = guests.aarch64-linux;

      packages = forAllHosts (system: {
        vm = vmFor system;
      });

      # Runs on any host: the test is a Linux derivation for the mapped guest.
      checks = forAllHosts (system: {
        bastion = import ./tests/bastion.nix {
          pkgs = pkgsFor (guestFor system);
          inherit nix-net-lib;
        };
      });

      devShells = forAllHosts (
        system:
        let
          pkgs = pkgsFor system;
        in
        {
          default = pkgs.mkShell {
            packages = [ pkgs.wireguard-tools ];
            shellHook = ''
              echo "appteam-bastion environment loaded"
              echo "  nix build .#vm"
              echo "  nix build .#checks.${guestFor system}.bastion -L"
            '';
          };
        }
      );
    };
}
