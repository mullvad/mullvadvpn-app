# Reproducible builds

A build is reproducible when anyone can take the same source and produce byte-for-byte the same
binaries, no matter which machine they build on. That is what lets someone check that a released
binary really was built from the published source. See https://reproducible-builds.org/.

**Status:** Supported on Android, baby steps on Desktop, not on iOS

## Android

The Android app has been reproducible since `2025.2-beta1`, and its build instructions cover both
building reproducibly and verifying an official release:
[android/docs/BuildInstructions.md](../android/docs/BuildInstructions.md#reproducible-builds). The
rest of this document is about the desktop app.

## Desktop

The desktop releases of this app are not yet reproducible. But there has been work to eliminate
non-deterministic and machine dependent sections in the produced binaries.

The desktop binaries we release are **not** reproducible, and this document does not claim
otherwise. One step towards reproducible builds works today: when you build with
`building/reproducible-build.sh`, the Rust binaries no longer contain the file paths of the machine
that built them. The script uses a pinned beta release of the Rust toolchain. We do not build
releases with that script, because we are not willing to compile the software we ship with a beta
compiler.

Concretely, what is and is not in place:

- Machine specific paths in the Rust binaries: removed on the pinned beta toolchain, see below.
- Other sources of nondeterminism in those binaries: only partly dealt with. The Windows PE
  timestamp is handled by the `/Brepro` link argument in `.cargo/config.toml`; the macOS Mach-O
  `LC_UUID`, which the linker derives from something other than the input, is not.
- The `.deb` and `.rpm` packages: the timestamps they record are derived from the commit being built
  rather than the time of the build, so two builds of the same commit produce the same packages. The
  Windows installer and the macOS `.pkg` have not been investigated in this repository yet.
- The build environment, which is as much of an input as the source: pinned on Linux only, by the
  digest of the build container image. See below.
- Verifying a release: possible for the `.rpm`, see below. Publishing hashes that a rebuild can be
  compared against, and checking reproducibility in CI: not done.

## How the Rust part works

Everything absolute that ends up in a binary comes from paths the compiler records: the source
directory, the cargo registry, the rustup sysroot, and the cargo target directory. The last one is
the one that is easy to miss. The gRPC bindings are generated into `OUT_DIR` at build time, and the
absolute path of that directory is baked into every panic location of the generated code, so two
builds from different directories produce different binaries even when the sources are identical.

Cargo's [`trim-paths`] replaces all four with fixed values. `building/reproducible-build.sh` turns
`trim-paths` on for the release profile by setting the environment variable
`CARGO_PROFILE_RELEASE_TRIM_PATHS=object`. The profiles that inherit from the release profile, such
as `release-debuginfo`, inherit the setting.

Cargo then passes rustc a remapping for each of the four paths, and the release binaries come out
free of machine specific paths:

```
$CARGO_HOME/registry/src               ->  (dependencies become foo-1.2.3/src/...)
$RUSTUP_HOME/.../lib/rustlib/src/rust  ->  /rustc/<commit hash>
<this repository>                      ->  .
<cargo target directory>               ->  /cargo/build-dir
```

The dev profile is left alone, so debuggers and backtraces still resolve sources in the builds where
that matters.

## Why it needs a beta toolchain

Rust 1.101 is the first Rust release in which `trim-paths` is stable. At the time of writing, Rust
1.101 is only available as a beta release. `rust-toolchain.toml` pins an older stable release, and
cargo older than 1.101 rejects the `trim-paths` profile key. For that reason, the `trim-paths` key
cannot be committed to `Cargo.toml` yet, and the release builds we ship do not use `trim-paths`.

`building/reproducible-build.sh` makes the build use Rust 1.101 anyway. The script sets
[`RUSTUP_TOOLCHAIN`] to an exact beta release and then runs `build.sh`. The `RUSTUP_TOOLCHAIN`
variable [takes precedence over `rust-toolchain.toml`]. The script exports the variable instead of
passing `+toolchain` to cargo. As a result, the variable also reaches the cargo commands that
`build.sh` does not start itself: the npm scripts that build the native node modules, and cargo
subcommands such as cargo-deb.

The beta toolchain is pinned to an exact version rather than plain `beta`, since a reproducible
build has to name its compiler. Recent rustup versions download the toolchain on first use. If your
rustup does not, install the toolchain first:

```bash
rustup toolchain install 1.101.0-beta.5
```

[`RUSTUP_TOOLCHAIN`]: https://rust-lang.github.io/rustup/environment-variables.html
[takes precedence over `rust-toolchain.toml`]: https://rust-lang.github.io/rustup/overrides.html

## Trying it

The build environment is part of the input. Identical source only gives identical binaries if the
compiler, C library and linker are also identical, so on Linux the build has to run in the build
container:

```bash
./building/container-run.sh linux ./building/reproducible-build.sh --optimize
```

Build the same commit twice, from two different directories, and compare, for example with
`sha256sum` over `dist-assets/`. On macOS the binaries will still differ, because of the `LC_UUID`
mentioned above.

Running `building/reproducible-build.sh` on the host works too, but such a build is only comparable
to other builds on that same host. A host build and a container build differ in **every** binary,
including ones containing no C code of their own, because `crt1.o`, `libgcc` and the C library are
taken from whatever distribution the build ran on. What changes is not just a version string: the
startup and relocation sections, the required glibc symbol versions and the compiled code itself all
differ. Nothing in Rust or in this repository can compensate for that, which is what the container
is for.

Windows and macOS have no such container, so there the toolchain has to be matched by hand, and the
same caveat applies to any two builds made on different machines.

[`building/linux-container-image.txt`](../building/linux-container-image.txt) names the container
image by its `@sha256:<digest>`. A digest cannot be repointed at a rebuilt image, so two builds of
the same commit use the same build environment, no matter how far apart in time they run.

## Verifying a released `.rpm`

The `.rpm` packages we publish are signed with `rpm --addsign` after they are built. That signature
can never be reproduced by someone rebuilding the same commit: it is made with a key they do not
have, and it covers the moment it was made, so even signing the same package twice with the same key
does not produce the same bytes. Comparing a downloaded `.rpm` against a locally built one therefore
always differs, whether or not the build itself was reproducible.

Signing only rewrites the signature header at the front of the file, and removing it restores the
file to exactly what the build produced. So checking a release is two separate questions, and it is
worth keeping them apart: whether the file is really ours, and whether its contents are what the
source produces.

```bash
# 1. Is it ours? Requires our public key to be imported first.
rpm --checksig MullvadVPN-<version>_x86_64.rpm

# 2. Strip the signature, restoring the bytes the build produced. `rpmsign` is part of rpm's own
#    tooling, in the `rpm-sign` package on Fedora.
cp MullvadVPN-<version>_x86_64.rpm unsigned.rpm
rpmsign --delsign unsigned.rpm

# 3. Compare against your own build of the same commit
sha256sum unsigned.rpm dist/MullvadVPN-<version>_x86_64.rpm
```

Note that the `.sha256` files published next to the packages are computed after signing, so they
describe the signed artifact and will not match a rebuild either. Step 3 is a comparison against
your own build, not against a published checksum.

[`trim-paths`]: https://doc.rust-lang.org/beta/cargo/reference/profiles.html#trim-paths
