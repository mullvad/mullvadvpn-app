# Bastion

## Running in a VM

```sh
nix run .#vm
```

To force-kill the VM, press `Ctrl-A + X` on the login prompt.

## Extracting your personal WireGuard config

Look up the description belonging to your **public** WireGuard key and
use it in the following expression.

```sh
nix eval .#nixosConfigurations.appteam-bastion.config.bastion.clientConfigs
nix eval .\#nixosConfigurations.appteam-bastion.config.bastion.clientConfigs."My test host" --raw
```

If you are iterating against a local VM:

```sh
nix eval .#nixosConfigurations.appteam-bastion.config.virtualisation.vmVariant.bastion.clientConfigs
nix eval .#nixosConfigurations.appteam-bastion.config.virtualisation.vmVariant.bastion.clientConfigs."My test host" --raw
```

## Running the integration tests

In `tests/` you'll find files hich configure and orchestrate VMs in a pre-defined
fashion, to then verify some properties.

This allows us to check e.g. if `sshd` is running, on which interface(s), can
peers connect to each other, can they reach one-another, …

Run these by executing `nix flake check` or `nix build .#checks.aarch64-linux.bastion`.

Since `darwin` does not contain the NixOS foundation, these checks spin up a `linux`
VM through QEMU, and perform the checks there. If you are running on `aarch64-darwin`,
check out the [`linux-builder`][0] option.

## Notes

Since `nix-build` is not fully hermetic by default, i.e. it still reads your
overlays and config, we opted for flakes to ensure a pure environment in which the
configuration gets built.

[0]: https://search.nixos.org/options?channel=26.05&query=linux-builder&source=darwin&type=options
