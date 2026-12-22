#!/usr/bin/env bash

set -eu

SCRIPT_DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" && pwd )"
BUILD_DIR="$SCRIPT_DIR/mullvadvpn-app"
REPO_MOUNT_TARGET="/build"
CONTAINER_IMAGE_NAME=$(cat "$BUILD_DIR/building/android-container-image.txt")

if [[ -n ${PLAY_CREDENTIALS_PATH-} ]]; then
    optional_play_credentials_file=(
        -v "$PLAY_CREDENTIALS_PATH:$REPO_MOUNT_TARGET/android/credentials/play-api-key.json:Z"
        -e "PLAY_CREDENTIALS_PATH=$REPO_MOUNT_TARGET/android/credentials/play-api-key.json"
    )
fi

set -x
exec podman run --rm -it \
    -v "$BUILD_DIR:$REPO_MOUNT_TARGET:Z" \
    -v "cargo-target-android:/cargo-target:Z" \
    -e CARGO_TARGET_DIR=/cargo-target/target \
    -v "cargo-registry-android:/root/.cargo/registry:Z" \
    -v "gradle-cache:/root/.gradle:Z" \
    "${optional_play_credentials_file[@]}" \
    -- "$CONTAINER_IMAGE_NAME" bash -c "$*"
