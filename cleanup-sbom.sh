#!/usr/bin/env bash

set -euo pipefail

SCRIPT_DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" && pwd )"
# TODO: If `SCRIPT_DIR` changes, fixup `REPO_ROOT` accordingly.
# TODO: Keep in sync with `generate-sbom.sh`
REPO_ROOT="$( cd "$SCRIPT_DIR/" && pwd )"

# Clean up intermediate SBOM files created by cargo-cyclonedx next to every Cargo.toml
find "$REPO_ROOT" -name '*.cdx.json' -delete
