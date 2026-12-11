#!/usr/bin/env bash
#
# Tries to build the app in a reproducible way. This script can be deleted when our stable
# builds have upgraded to Rust 1.101, that stabilize `trim-paths`.

set -eu

SCRIPT_DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" && pwd )"
REPO_DIR="$( cd "$SCRIPT_DIR/.." && pwd )"

# RUSTUP_TOOLCHAIN names an exact beta release rather than plain "beta", so that everyone who
# rebuilds a given commit uses the same compiler. A change to this version changes the bytes of
# the built binaries.
# RUSTUP_TOOLCHAIN takes precedence over rust-toolchain.toml. Because the variable is exported,
# the variable also reaches the cargo commands that build.sh does not start itself. Examples are
# the cargo commands that npm starts to build the native modules, and cargo-deb.
# https://rust-lang.github.io/rustup/overrides.html
export RUSTUP_TOOLCHAIN="1.101.0-beta.5"

# Makes rustc replace machine specific paths in the release binaries with paths that are the same
# on every machine. Set here because cargo older than 1.101 rejects the `trim-paths` key in
# Cargo.toml. When rust-toolchain.toml pins 1.101 or newer, set `trim-paths = "object"` in the
# release profile in Cargo.toml instead, so that the builds we ship also have fixed paths.
export CARGO_PROFILE_RELEASE_TRIM_PATHS="object"

echo "Building with $RUSTUP_TOOLCHAIN for reproducibility. Not a release build."

exec "$REPO_DIR/build.sh" "$@"
