# Bastion

## Starting a VM

```sh
nix shell nixpkgs#npins
env -i PATH="$PATH" HOME="$(mktemp -d)" NIX_PATH= nix-build '<nixpkgs/nixos>' \
  --argstr system aarch64-linux \
  -A vm \
  -I nixpkgs=$(npins get-path nixos-26.05) \
  -I nixos-config=./configuration.nix
 ```

Then run the VM with

```sh
./result/bin/run-appteam-bastion-vm
```

To force-kill the VM, press `Ctrl-A + X` on the login prompt.

## Extracting your personal WireGuard config

Look up the description belonging to your **public** WireGuard key and
use it in the following expression.

```sh
nix shell nixpkgs#npins
nix-instantiate '<nixpkgs/nixos>' \
  --argstr system aarch64-linux \
  -I nixpkgs=$(npins get-path nixos-26.05) \
  -I nixos-config=./configuration.nix \
  -A 'config.bastion.clientConfigs."<description>"' --eval --raw
```

If you are iterating against a local VM:

```sh
nix-instantiate '<nixpkgs/nixos>' \
  --argstr system aarch64-linux \
  -I nixpkgs=channel:nixos-26.05 \
  -I nixos-config=./configuration.nix \
  -A 'config.virtualisation.vmVariant.bastion.clientConfigs."<description>"' \
  --eval --raw
```

## Running the integration tests

In `tests/` you'll find files hich configure and orchestrate VMs in a pre-defined
fashion, to then verify some properties.

This allows us to check e.g. if `sshd` is running, on which interface(s), can
peers connect to each other, can they reach one-another, …

Given the file `tests/bastion.nix`, execute the tests with the following command:

```
nix shell nixpkgs#npins
env -i PATH="$PATH"  HOME="$(mktemp -d)" NIX_PATH= nix-build tests/bastion.nix \
  --argstr system aarch64-linux \
  -I nixpkgs=$(npins get-path nixos-26.05) \
  -I nixos-config=./configuration.nix
```

## Notes

At this point, I have avoided committing to a format to force the dependencies
to be reproducible. This means no `flake` file is present, and you need to build
the image through invoking `nix-build`. My intent was to research whether `flakes`
are what we _need_, rather than default to it, though it may be a sane default
nonetheless.
I merely thought to put this choice off for as long as possible and focus on
building the actual thing.

The commands use `npins` for now, since it provides at least a stable channel
to build against. If you prefer not to use `npins`, but your built-in channels,
replace`-I nixpkgs=$(npins get-path nixos-26.05)` with
`-I nixpkgs=$(npins get-path nixos-26.05)`.

Note: `nix-build` is not fully hermetic by default. It still reads your overlays.
Argument in favour of flakes.
