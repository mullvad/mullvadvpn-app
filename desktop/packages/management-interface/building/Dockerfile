# mullvadvpn-app-build-node-grpc-bindings
#
# This image builds the grpc-tools binaries from source, which are then
# used to generate node gRPC bindings from .proto files.
#
# Note: This Dockerfile must be built from the desktop folder's context.
# See the build-and-publish-container-image.sh file in the same folder
# as this file for an automated way to build and publish the image.
#
# Refer to README.md for the management-interface package for more
# information on how to use this image.

# This checksum points to a Debian 11.6-slim image.
# Note that this image is independent, and as such does not need to be
# kept in sync with any other image in the mullvadvpn-app repo.
FROM debian@sha256:77f46c1cf862290e750e913defffb2828c889d291a93bdd10a7a0597720948fc

LABEL org.opencontainers.image.source=https://github.com/mullvad/mullvadvpn-app
LABEL org.opencontainers.image.description="Mullvad VPN app management interface Linux build container"
LABEL org.opencontainers.image.licenses=GPL-3.0-or-later

# Pinned to grpc-node repository's commit hash for tag 1.14.3
ARG GRPC_NODE_REF=ccd29b27d28ce8937f8250f72e5e6027ed5af09a

# === Setup volumes ===

# Input folder for .proto files to generate bindings for
VOLUME /proto
# Output folder for bindings generated for the .proto files
VOLUME /proto-bindings

# === Setup work folders ===

RUN mkdir -p \
    # The grpc-node folder is where the grpc-node repo will be cloned to.
    /node-grpc-bindings/grpc-node \
    # The bindings-dependencies folder holds dependencies needed to
    # node gRPC generate bindings from .proto files.
    #
    # The folder contains:
    # - The grpc-tools binaries built from the grpc-node repo.
    # - Additional npm dependencies needed to generate bindings.
    /node-grpc-bindings/bindings-dependencies \
    # The entrypoint folder contains the container entrypoint script
    # which invokes the generation of node gRPC bindings for the
    # .proto files in the /proto volume.
    /node-grpc-bindings/entrypoint

# === Copy entrypoint script ===

COPY packages/management-interface/building/container-entrypoint-generate-bindings.sh /node-grpc-bindings/entrypoint
RUN chmod +x /node-grpc-bindings/entrypoint/container-entrypoint-generate-bindings.sh

# === Copy npm config ===

COPY package-lock.json /node-grpc-bindings/bindings-dependencies
COPY packages/management-interface/package.json /node-grpc-bindings/bindings-dependencies
COPY .nvmrc /node-grpc-bindings/bindings-dependencies

# === Install build dependencies ===

# Install packages from a fixed point in time on snapshot.debian.org, so that every build of
# this image installs the exact same package versions. This helps make the image reproducible.
# Bump the timestamp to pick up newer packages. snapshot.debian.org resolves it to the latest
# snapshot taken at or before that time, separately for each archive.
# The current timestamp is after the final Debian 11 LTS security update.
# check-valid-until=no is required since the Release files in old snapshots have expired.
ARG DEBIAN_SNAPSHOT=20260901T000000Z
RUN . /etc/os-release && \
    rm -f /etc/apt/sources.list.d/debian.sources && \
    printf '%s\n' \
    "deb [check-valid-until=no] http://snapshot.debian.org/archive/debian/$DEBIAN_SNAPSHOT $VERSION_CODENAME main" \
    "deb [check-valid-until=no] http://snapshot.debian.org/archive/debian/$DEBIAN_SNAPSHOT $VERSION_CODENAME-updates main" \
    "deb [check-valid-until=no] http://snapshot.debian.org/archive/debian-security/$DEBIAN_SNAPSHOT $VERSION_CODENAME-security main" \
    > /etc/apt/sources.list

RUN apt-get update -y && \
    apt-get install -y --mark-auto build-essential cmake curl file g++ git jq && \
    rm -rf /var/lib/apt/lists/*


# === Clone grpc-node repository ===

RUN cd /node-grpc-bindings/ && \
    git clone --recursive https://github.com/grpc/grpc-node && \
    # Checkout a pre-defined version of the repo
    cd grpc-node && git reset --hard "$GRPC_NODE_REF"

# === Build grpc-tools (grpc-node) ===

RUN cd /node-grpc-bindings/grpc-node/packages/grpc-tools && \
    # Compile the protoc/grpc_node binaries and copy them to the
    # node-bindings-dependencies folder.
    #
    # This cmake command is based on the build script in the grpc-tools
    # package (grpc-node/packages/node-grpc-bindings/build_binaries.sh), but is
    # stripped down to only build for the current platform/arch.
    cmake . && cmake --build . --target clean && cmake --build . -- -j 12

# === Install node using nvm ===

ARG NVM_SH=/root/.nvm/nvm.sh

# Pin and verify nvm version. nvm publishes no checksums, so compute it from ${NVM_URL}
ARG NVM_VERSION=0.41.0
ARG NVM_SHA256=532560c9ecc6ef484279fcc1c600e9346537bc7913b891ffd0ec0caca5072694
ARG NVM_ARCHIVE_NAME=nvm.tar.gz

ARG NVM_URL=https://github.com/nvm-sh/nvm/archive/refs/tags/v$NVM_VERSION.tar.gz

RUN curl --proto '=https' --tlsv1.2 -sSfL -o $NVM_ARCHIVE_NAME "$NVM_URL" && \
    # Validate SHA signature
    echo "$NVM_SHA256  $NVM_ARCHIVE_NAME" | sha256sum -c - && \
    mkdir -p $(dirname $NVM_SH) && \
    tar -xzf $NVM_ARCHIVE_NAME --strip-components=1 -C $(dirname $NVM_SH) && \
    rm $NVM_ARCHIVE_NAME

# === Make nvm available from bash ===

ENV BASH_ENV=/root/.bash_env
RUN touch "$BASH_ENV" \
    && echo '[ -s "$NVM_SH" ] && . "$NVM_SH"' >> "$BASH_ENV" \
    && echo '. "$BASH_ENV"' >> "$HOME/.bashrc"

# === Install node modules ===

RUN cd /node-grpc-bindings/bindings-dependencies && \ 
    # Install node version specified in `.nvmrc`, set it as the default version
    # used on the system and then use its bundled npm version to install the
    # npm dependencies
    /bin/bash -c 'nvm install && nvm alias default "$(nvm version)" && npm ci'

RUN cd /node-grpc-bindings/grpc-node/packages/grpc-tools && \
    # Note: protoc is a symlink to a versioned file, hence why we need the -L flag.
    cp -L "deps/protobuf/protoc" "/node-grpc-bindings/bindings-dependencies/protoc" && \
    cp "grpc_node_plugin" "/node-grpc-bindings/bindings-dependencies/grpc_node_plugin" && \
    # 2. Gather all google protobuf files in the bin folder in the
    # grpc-tools package.
    bash -c 'node "copy_well_known_protos.js"' && \
    # 3. Copy the "bin" files defined in grpc-tools package.json
    # (grpc-node/packages/node-grpc-bindings/package.json)
    #
    # TODO: We could use jq to read these "bin" files from the package.json
    cp "bin/protoc.js" "/node-grpc-bindings/bindings-dependencies/grpc_tools_node_protoc" && \
    cp "bin/protoc_plugin.js" "/node-grpc-bindings/bindings-dependencies/grpc_tools_node_protoc_plugin"

# === Remove build dependencies to trim image size ===

RUN apt-get autoremove -y

# === Set the entrypoint to run script to generate bindings

# Note that this command will not work if the associated volumes are
# not attached when the container is run.
ENTRYPOINT ["/bin/bash", "-c", "/node-grpc-bindings/entrypoint/container-entrypoint-generate-bindings.sh"]
