{ ... }:
{
  services.openssh = {
    enable = true;

    settings = {
      PasswordAuthentication = false;

      # Use a non-root user, which then elevates to `root` with a password.
      # Even if someone would be able to gain access to the server, they're not
      # immediately dangerous.
      PermitRootLogin = "no";

      # This disables any "keyboard-interactive login", meaning physically as well.
      # If we ever lose access to the machine, we'd have to redeploy it.
      # Might need to be reconsidered if we want to 2-factor (TOTP) the login.
      KbdInteractiveAuthentication = false;
    };

    # The wireguard module will open this on the hosts' wireguard IP
    # to avoid this being publicly exposed.
    openFirewall = false;

    settings = {
      AllowUsers = [ "appteam" ];
    };
  };

  systemd.services.sshd = {
    wants = [ "network-online.target" ];
    after = [ "network-online.target" ];
  };
}
