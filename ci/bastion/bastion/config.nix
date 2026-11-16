{ ... }: {
  config = {
    bastion = {
      wireguardInterfaceName = "burp";
      peers = [ ];
    };
  };
}
