{
  config,
  lib,
  pkgs,
  ...
}:
{
  assertions = [
    {
      assertion = config.users.users.appteam.openssh.authorizedKeys.keys != [ ];
      message = "users.users.appteam.openssh.authorizedKeys.keys must not be empty";
    }
    {
      assertion = config.bastion.peers != [ ];
      message = "config.bastion.peers must not be empty";
    }
  ];

  imports = [
    # ./hardware-configuration.nix # generated on the target by nixos-anywhere
    ./services
    ./bastion
  ]
  ++ lib.optional (!builtins.pathExists ./hardware-configuration.nix) ./placeholder-root.nix;

  # Boot (UEFI). For legacy BIOS, use boot.loader.grub instead.
  boot.loader.systemd-boot.enable = true;
  boot.loader.efi.canTouchEfiVariables = true;

  networking.hostName = "appteam-bastion";
  networking.networkmanager.enable = true;

  time.timeZone = "Europe/Stockholm";
  i18n.defaultLocale = "en_US.UTF-8";
  console.keyMap = "us";

  nix.settings = {
    experimental-features = [
      "nix-command"
      "flakes"
    ];
    trusted-users = [
      "root"
      "appteam"
    ];
  };

  bastion = {
    enable = true;
    # TODO: Use a secrets-manager to get this to the machine instead of putting it unencrypted
    # in the Nix Store
    # TODO: Determine what security features we want to manage secrets in this project
    wireguardPrivateKeyPath = lib.mkDefault "/run/user/1000/server.private.key";
    wireguardPublicKey = lib.mkDefault (lib.trim (builtins.readFile ./server.pub.key));
    wireguardEndpoint = lib.mkDefault "bastion.mullvad.net";
    peers = [
      {
        description = "My test host";
        publicKey = "xmGKdQQdWfEaxHgkgfZN5pfGdkI++pwSoLlg+51Sd1I=";
      }
    ];
    # wireguardEndpoint = "";
  };
  users = {
    mutableUsers = false;
    users.appteam = {
      isNormalUser = true;
      extraGroups = [ "wheel" ];
      initialHashedPassword = "$y$j9T$HDZICw0X4XcKOOggrE/ck.$Otm7a24wWnDLcb6VK0CR1CjFfRxXwpgvgJ35cj/U4o5";
      openssh.authorizedKeys.keys = [ "" ];
    };
  };

  environment.systemPackages = with pkgs; [
    netcat
    tcpdump
    vim
    wireguard-tools
  ];

  # Do not change this unless you're very sure about what you're doing ...
  system.stateVersion = "26.05";

  ## Virtualisation
  virtualisation.vmVariant = {
    virtualisation = {
      graphics = false;
      cores = 2;
      memorySize = 4096;
      forwardPorts = [
        {
          from = "host";
          proto = "udp";
          host.port = config.bastion.wireguardPort;
          guest.port = config.bastion.wireguardPort;
        }
      ];
    };

    bastion.wireguardEndpoint = "127.0.0.1";
  };
}
