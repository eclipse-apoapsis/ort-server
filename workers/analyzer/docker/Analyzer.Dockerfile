# syntax=docker/dockerfile:1.29

# This Dockerfile is the base image for the Analyzer Docker image. It contains all the tooling required to run the
# Analyzer.

# Copyright (C) 2020 The ORT Project Authors (see <https://github.com/oss-review-toolkit/ort/blob/main/NOTICE>)
# Copyright (C) 2022 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     https://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#
# SPDX-License-Identifier: Apache-2.0
# License-Filename: LICENSE

ARG ABOM_VERSION=0.2.1
ARG ANDROID_CMD_VERSION=13114758
ARG BAZELISK_VERSION=1.29.0
ARG BOMBOM_VERSION=1.1.1
ARG BOWER_VERSION=1.8.14
ARG BUILDOZER_VERSION=f6a1982250030df9c2d24a675a04f150ff6aca6b # v8.5.1
ARG BUN_VERSION=1.4.0
ARG COCOAPODS_VERSION=1.16.2
ARG COREPACK_VERSION=0.34.7
ARG COSIGN_VERSION=3.0.3
ARG COMPOSER_VERSION=2.8.12
ARG CONAN_VERSION=1.66.0
ARG CONAN2_VERSION=2.21.0
ARG DART_VERSION=2.18.4
ARG DOTNET_VERSION=6.0
ARG GLEAM_VERSION=1.13.0
ARG GO_VERSION=1.27.4
ARG HASKELL_STACK_VERSION=2.13.1
ARG FNM_VERSION=1.38.1
ARG MIX_SBOM_VERSION=0.9.1
ARG NODEJS_VERSION=24.19.0
ARG NUGET_INSPECTOR_VERSION=0.10.0
ARG PHP_VERSION=8.3
ARG PIP_VERSION=25.3.0
ARG PYENV_GIT_TAG=v2.6.11
ARG PYTHON_INSPECTOR_VERSION=0.15.3
ARG PYTHON_PIPENV_VERSION=2023.12.1
ARG PYTHON_POETRY_PLUGIN_EXPORT_VERSION=1.9.0
ARG PYTHON_POETRY_VERSION=2.1.3
ARG PYTHON_SETUPTOOLS_VERSION=74.1.3
ARG PYTHON_SETUPTOOLS_RUST_VERSION=1.13.0
ARG PYTHON_VERSION=3.13.5
ARG RUBY_VERSION=4.0.10
ARG RUST_VERSION=1.91.0
ARG SBT_VERSION=1.10.0
ARG SWIFT_VERSION=6.3.1

ARG BASE_REGISTRY=""
ARG BASE_IMAGE_TAG="latest"

FROM ${BASE_REGISTRY}ort-server-base-image:$BASE_IMAGE_TAG AS ort-base-image

# Check and set apt proxy
COPY --chmod=755 scripts/set_apt_proxy.sh /etc/analyzer_scripts/set_apt_proxy.sh
RUN /etc/analyzer_scripts/set_apt_proxy.sh

# Base package set
RUN --mount=type=cache,target=/var/cache,sharing=locked \
    --mount=type=cache,target=/var/lib/apt,sharing=locked \
    --mount=type=tmpfs,target=/var/log \
    sudo apt-get update -qq \
    && DEBIAN_FRONTEND=noninteractive sudo apt-get install -y --no-install-recommends extrepo \
    && sudo extrepo enable mise \
    && sudo apt-get update -qq \
    && DEBIAN_FRONTEND=noninteractive sudo apt-get install -y --no-install-recommends \
    ca-certificates \
    cmake \
    coreutils \
    curl \
    dirmngr \
    file \
    gcc \
    git \
    git-lfs \
    g++ \
    gnupg2 \
    iproute2 \
    libarchive-tools \
    libffi-dev \
    libgmp-dev \
    libmagic1 \
    libyaml-dev \
    libz-dev \
    locales \
    lzma \
    make \
    mise \
    netbase \
    openssh-client \
    openssl \
    procps \
    rsync \
    sudo \
    tzdata \
    uuid-dev \
    unzip \
    wget \
    xz-utils \
    && sudo git lfs install

#------------------------------------------------------------------------
# PYTHON - Build Python as a separate component with pyenv
FROM ort-base-image AS pythonbuild

ARG CONAN_VERSION
ARG CONAN2_VERSION
ARG PIP_VERSION
ARG PYENV_GIT_TAG
ARG PYTHON_INSPECTOR_VERSION
ARG PYTHON_PIPENV_VERSION
ARG PYTHON_POETRY_PLUGIN_EXPORT_VERSION
ARG PYTHON_POETRY_VERSION
ARG PYTHON_SETUPTOOLS_VERSION
ARG PYTHON_SETUPTOOLS_RUST_VERSION
ARG PYTHON_VERSION

SHELL ["/bin/bash", "-o", "pipefail", "-c"]

RUN --mount=type=cache,target=/var/cache,sharing=locked \
    --mount=type=cache,target=/var/lib/apt,sharing=locked \
    --mount=type=tmpfs,target=/var/log \
    sudo apt-get update -qq \
    && DEBIAN_FRONTEND=noninteractive sudo apt-get install -y --no-install-recommends \
    libreadline-dev \
    libgdbm-dev \
    libsqlite3-dev \
    libssl-dev \
    libbz2-dev \
    liblzma-dev \
    tk-dev

ENV PYENV_ROOT=/opt/python
ENV PATH=$PATH:$PYENV_ROOT/shims:$PYENV_ROOT/bin:$PYENV_ROOT/conan2/bin
RUN curl -kSs https://pyenv.run | bash \
    && pyenv install -v $PYTHON_VERSION \
    && pyenv global $PYTHON_VERSION

RUN pip install --no-cache-dir -U \
    pip=="$PIP_VERSION" \
    wheel \
    && pip install --no-cache-dir -U \
    Mercurial \
    conan=="$CONAN_VERSION" \
    pipenv=="$PYTHON_PIPENV_VERSION" \
    poetry=="$PYTHON_POETRY_VERSION" \
    poetry-plugin-export=="$PYTHON_POETRY_PLUGIN_EXPORT_VERSION" \
    python-inspector=="$PYTHON_INSPECTOR_VERSION" \
    setuptools=="$PYTHON_SETUPTOOLS_VERSION" \
    setuptools_rust=="$PYTHON_SETUPTOOLS_RUST_VERSION"
RUN mkdir /tmp/conan2 && cd /tmp/conan2 \
    && wget https://github.com/conan-io/conan/releases/download/$CONAN2_VERSION/conan-$CONAN2_VERSION-linux-x86_64.tgz \
    && tar -xvf conan-$CONAN2_VERSION-linux-x86_64.tgz\
    # Rename the Conan 2 executable to "conan2" to be able to call both Conan version from the package manager.
    && mkdir $PYENV_ROOT/conan2 && mv /tmp/conan2/bin $PYENV_ROOT/conan2/ \
    && mv $PYENV_ROOT/conan2/bin/conan $PYENV_ROOT/conan2/bin/conan2

RUN find /opt/python -type d -name "__pycache__" -exec rm -rf {} + 2>/dev/null || true

FROM scratch AS python
COPY --from=pythonbuild /opt/python /opt/python

#------------------------------------------------------------------------
# NODEJS - Build NodeJS as a separate component with fnm
FROM ort-base-image AS nodebuild

ARG BOWER_VERSION
ARG BUN_VERSION
ARG COREPACK_VERSION
ARG FNM_VERSION
ARG NODEJS_VERSION

ENV FNM_DIR=/opt/fnm
ENV PATH=$PATH:$FNM_DIR:$FNM_DIR/node-versions/v$NODEJS_VERSION/installation/bin

SHELL ["/bin/bash", "-o", "pipefail", "-c"]
RUN if [ "$(arch)" = "aarch64" ]; then \
        FNM_ARCHIVE="fnm-arm64.zip"; \
    else \
        FNM_ARCHIVE="fnm-linux.zip"; \
    fi \
    && curl -fsSL "https://github.com/Schniz/fnm/releases/download/v$FNM_VERSION/$FNM_ARCHIVE" \
       -o /tmp/fnm.zip \
    && unzip /tmp/fnm.zip -d $FNM_DIR \
    && chmod a+x $FNM_DIR/fnm \
    && rm /tmp/fnm.zip
RUN fnm install "$NODEJS_VERSION" \
    && fnm default "$NODEJS_VERSION" \
    && npm install --global bower@$BOWER_VERSION bun@$BUN_VERSION corepack@$COREPACK_VERSION \
    && corepack enable

FROM scratch AS node
COPY --from=nodebuild /opt/fnm /opt/fnm

#------------------------------------------------------------------------
# RUBY - Build Ruby as a separate component with rbenv
FROM ort-base-image AS rubybuild

ARG COCOAPODS_VERSION
ARG RUBY_VERSION

# hadolint ignore=DL3004
RUN --mount=type=cache,target=/var/cache,sharing=locked \
    --mount=type=cache,target=/var/lib/apt,sharing=locked \
    --mount=type=tmpfs,target=/var/log \
    sudo apt-get update -qq \
    && DEBIAN_FRONTEND=noninteractive sudo apt-get install -y --no-install-recommends \
    libreadline6-dev \
    libssl-dev \
    libz-dev \
    make \
    xvfb \
    zlib1g-dev

ENV RBENV_ROOT=/opt/rbenv
ENV PATH=$RBENV_ROOT/bin:$RBENV_ROOT/shims/:$RBENV_ROOT/plugins/ruby-build/bin:$PATH

RUN git clone --depth 1 https://github.com/rbenv/rbenv.git $RBENV_ROOT
RUN git clone --depth 1 https://github.com/rbenv/ruby-build.git "$(rbenv root)"/plugins/ruby-build
WORKDIR $RBENV_ROOT
RUN src/configure \
    && make -C src
RUN rbenv install $RUBY_VERSION -v \
    && rbenv global $RUBY_VERSION \
    && gem install cocoapods:$COCOAPODS_VERSION

FROM scratch AS ruby
COPY --from=rubybuild /opt/rbenv /opt/rbenv

#------------------------------------------------------------------------
# RUST - Build as a separate component
FROM ort-base-image AS rustbuild

ARG RUST_HOME=/opt/rust
ARG CARGO_HOME=$RUST_HOME/cargo
ARG RUSTUP_HOME=$RUST_HOME/rustup
ARG RUST_VERSION

RUN curl -ksSf https://sh.rustup.rs | sh -s -- -y --profile minimal --default-toolchain $RUST_VERSION

FROM scratch AS rust
COPY --from=rustbuild /opt/rust /opt/rust

#------------------------------------------------------------------------
# cargo-credential-netrc
FROM rustbuild AS cargo-credential-netrc-build

ENV PATH=$PATH:$CARGO_HOME/bin

RUN cargo install cargo-credential-netrc --locked --root /opt/cargo-credential-netrc

FROM scratch AS cargo-credential-netrc
COPY --from=cargo-credential-netrc-build /opt/cargo-credential-netrc /opt/cargo-credential-netrc

#------------------------------------------------------------------------
# GOLANG - Build as a separate component
FROM ort-base-image AS gobuild

ARG GO_VERSION

ENV GOBIN=/opt/go/bin
ENV PATH=$PATH:/opt/go/bin

SHELL ["/bin/bash", "-o", "pipefail", "-c"]
RUN arch=$(arch | sed s/aarch64/arm64/ | sed s/x86_64/amd64/) \
    && curl -L https://dl.google.com/go/go${GO_VERSION}.linux-${arch}.tar.gz | tar -C /opt -xz

FROM scratch AS golang
COPY --from=gobuild /opt/go /opt/go

#------------------------------------------------------------------------
# HASKELL STACK
FROM ort-base-image AS haskellbuild

ARG HASKELL_STACK_VERSION

ENV PATH=$PATH:$HOME/.ghcup/bin

RUN curl --proto '=https' --tlsv1.2 -sSf https://get-ghcup.haskell.org | BOOTSTRAP_HASKELL_MINIMAL=1 BOOTSTRAP_HASKELL_NONINTERACTIVE=1 sh && \
    ghcup install stack $HASKELL_STACK_VERSION && \
    mv $HOME/.ghcup /opt/haskell

FROM scratch AS haskell
COPY --from=haskellbuild /opt/haskell /opt/haskell

#------------------------------------------------------------------------
# REPO / ANDROID SDK
FROM ort-base-image AS androidbuild

ARG ANDROID_CMD_VERSION

RUN --mount=type=cache,target=/var/cache,sharing=locked \
    --mount=type=cache,target=/var/lib/apt,sharing=locked \
    --mount=type=tmpfs,target=/var/log \
    sudo apt-get update -qq \
    && DEBIAN_FRONTEND=noninteractive sudo apt-get install -y --no-install-recommends \
    unzip

ENV ANDROID_HOME=/opt/android-sdk

RUN mkdir /tmp/android && chmod =1777 /tmp/android
RUN --mount=type=tmpfs,target=/tmp/android \
    cd /tmp/android \
    && curl -Os https://dl.google.com/android/repository/commandlinetools-linux-${ANDROID_CMD_VERSION}_latest.zip \
    && unzip -q commandlinetools-linux-${ANDROID_CMD_VERSION}_latest.zip -d $ANDROID_HOME \
    && PROXY_HOST_AND_PORT=${https_proxy#*://} \
    && PROXY_HOST_AND_PORT=${PROXY_HOST_AND_PORT%/} \
    && if [ -n "$PROXY_HOST_AND_PORT" ]; then \
        # While sdkmanager uses HTTPS by default, the proxy type is still called "http".
        SDK_MANAGER_PROXY_OPTIONS="--proxy=http --proxy_host=${PROXY_HOST_AND_PORT%:*} --proxy_port=${PROXY_HOST_AND_PORT##*:}"; \
    fi \
    && yes | $ANDROID_HOME/cmdline-tools/bin/sdkmanager $SDK_MANAGER_PROXY_OPTIONS --sdk_root=$ANDROID_HOME "platform-tools" "cmdline-tools;latest"

RUN curl -ksS https://storage.googleapis.com/git-repo-downloads/repo | tee $ANDROID_HOME/cmdline-tools/bin/repo > /dev/null 2>&1 \
    && sudo chmod a+x $ANDROID_HOME/cmdline-tools/bin/repo

RUN chmod -R o+rw "$ANDROID_HOME"

FROM scratch AS android
COPY --from=androidbuild /opt/android-sdk /opt/android-sdk

#------------------------------------------------------------------------
#  Dart
FROM ort-base-image AS dartbuild

ARG DART_VERSION

WORKDIR /opt/

ENV DART_SDK=/opt/dart-sdk
ENV PATH=$PATH:$DART_SDK/bin

SHELL ["/bin/bash", "-o", "pipefail", "-c"]

RUN mkdir /tmp/dart && chmod =1777 /tmp/dart
RUN --mount=type=tmpfs,target=/tmp/dart \
    arch=$(arch | sed s/aarch64/arm64/ | sed s/x86_64/x64/) \
    && curl -o /tmp/dart/dart.zip -L https://storage.googleapis.com/dart-archive/channels/stable/release/${DART_VERSION}/sdk/dartsdk-linux-${arch}-release.zip \
    && unzip /tmp/dart/dart.zip

FROM scratch AS dart
COPY --from=dartbuild /opt/dart-sdk /opt/dart-sdk

#------------------------------------------------------------------------
# SBT
FROM ort-base-image AS sbtbuild

ARG SBT_VERSION

ENV SBT_HOME=/opt/sbt
ENV PATH=$PATH:$SBT_HOME/bin

RUN curl -L https://github.com/sbt/sbt/releases/download/v$SBT_VERSION/sbt-$SBT_VERSION.tgz | tar -C /opt -xz

FROM scratch AS sbt
COPY --from=sbtbuild /opt/sbt /opt/sbt

#------------------------------------------------------------------------
# SWIFT
FROM ort-base-image AS swiftbuild

ARG SWIFT_VERSION

ENV SWIFT_HOME=/opt/swift
ENV PATH=$PATH:$SWIFT_HOME/bin

RUN mkdir -p $SWIFT_HOME \
    && if [ "$(arch)" = "aarch64" ]; then \
    SWIFT_PACKAGE="ubuntu2404-aarch64/swift-$SWIFT_VERSION-RELEASE/swift-$SWIFT_VERSION-RELEASE-ubuntu24.04-aarch64.tar.gz"; \
    else \
    SWIFT_PACKAGE="ubuntu2404/swift-$SWIFT_VERSION-RELEASE/swift-$SWIFT_VERSION-RELEASE-ubuntu24.04.tar.gz"; \
    fi \
    && curl -L https://download.swift.org/swift-$SWIFT_VERSION-release/$SWIFT_PACKAGE \
    | tar -xz -C $SWIFT_HOME --strip-components=2 \
    # Prune Swift installation: remove debugging tools, IDE support, static libraries,
    # sanitizers, and other components not needed for 'swift package show-dependencies'.
    && rm -rf \
    $SWIFT_HOME/bin/{*-swift-linux-musl-clang*,clangd,docc,lldb*,plutil,repl_swift,sourcekit-lsp,wasm-ld,wasmkit} \
    $SWIFT_HOME/bin/llvm-{cov,objcopy,objdump,profdata,symbolizer} \
    $SWIFT_HOME/bin/swift-{api-checker.py,build-sdk-interfaces,demangle,format,help} \
    $SWIFT_HOME/lib/{clang/*/lib,liblldb*,libLTO*,libsourcekitdInProc.so,lldb,sourcekitd.framework,swift_static} \
    $SWIFT_HOME/lib/swift/{embedded,FrameworkABIBaseline,migrator} \
    $SWIFT_HOME/{libexec,local,share}

FROM scratch AS swift
COPY --from=swiftbuild /opt/swift /opt/swift

#------------------------------------------------------------------------
# DOTNET
FROM ort-base-image AS dotnetbuild

ARG DOTNET_VERSION
ARG NUGET_INSPECTOR_VERSION

ENV DOTNET_HOME=/opt/dotnet
ENV NUGET_INSPECTOR_HOME=$DOTNET_HOME
ENV PATH=$PATH:$DOTNET_HOME:$DOTNET_HOME/tools:$DOTNET_HOME/bin

# Note: We are not installing a dotnet package directly because
# debian packages from Ubuntu and Microsoft are incomplete

RUN mkdir -p $DOTNET_HOME \
    && if [ "$(arch)" = "aarch64" ]; then \
    curl -L https://aka.ms/dotnet/$DOTNET_VERSION/dotnet-sdk-linux-arm64.tar.gz | tar -C $DOTNET_HOME -xz; \
    else \
    curl -L https://aka.ms/dotnet/$DOTNET_VERSION/dotnet-sdk-linux-x64.tar.gz | tar -C $DOTNET_HOME -xz; \
    fi

RUN mkdir -p $DOTNET_HOME/bin \
    && curl -L https://github.com/nexB/nuget-inspector/releases/download/v$NUGET_INSPECTOR_VERSION/nuget-inspector-v$NUGET_INSPECTOR_VERSION-linux-x64.tar.gz \
    | tar --strip-components=1 -C $DOTNET_HOME/bin -xz \
    # Prune .NET installation: keep only the runtime needed for nuget-inspector.
    && rm -rf $DOTNET_HOME/{templates,packs,sdk,sdk-manifests} \
    && rm -rf $DOTNET_HOME/shared/Microsoft.AspNetCore.App

FROM scratch AS dotnet
COPY --from=dotnetbuild /opt/dotnet /opt/dotnet

#------------------------------------------------------------------------
# BAZEL
FROM ort-base-image AS bazelbuild

ARG BAZELISK_VERSION
ARG BUILDOZER_VERSION

ENV BAZEL_HOME=/opt/bazel
ENV GOBIN=/opt/go/bin

RUN mkdir -p $BAZEL_HOME/bin \
    && if [ "$(arch)" = "aarch64" ]; then \
    curl -L https://github.com/bazelbuild/bazelisk/releases/download/v$BAZELISK_VERSION/bazelisk-linux-arm64 -o $BAZEL_HOME/bin/bazel; \
    else \
    curl -L https://github.com/bazelbuild/bazelisk/releases/download/v$BAZELISK_VERSION/bazelisk-linux-amd64 -o $BAZEL_HOME/bin/bazel; \
    fi \
    && chmod a+x $BAZEL_HOME/bin/bazel

COPY --from=gobuild /opt/go /opt/go

RUN $GOBIN/go install github.com/bazelbuild/buildtools/buildozer@$BUILDOZER_VERSION && chmod a+x $GOBIN/buildozer

FROM scratch AS bazel
COPY --from=bazelbuild /opt/bazel /opt/bazel
COPY --from=bazelbuild /opt/go/bin/buildozer /opt/go/bin/buildozer

#------------------------------------------------------------------------
# Cosign for signature verification
FROM ghcr.io/sigstore/cosign/cosign:v$COSIGN_VERSION AS cosign

#------------------------------------------------------------------------
# GLEAM
FROM ort-base-image AS gleambuild

COPY --from=cosign /ko-app/cosign /usr/local/bin/cosign

ARG GLEAM_VERSION

ENV GLEAM_HOME=/opt/gleam

SHELL ["/bin/bash", "-o", "pipefail", "-c"]

RUN mkdir -p $GLEAM_HOME/bin \
    && ARCH=$(arch) \
    && curl -L "https://github.com/gleam-lang/gleam/releases/download/v${GLEAM_VERSION}/gleam-v${GLEAM_VERSION}-${ARCH}-unknown-linux-musl.tar.gz" \
        -o /tmp/gleam.tar.gz \
    && curl -L "https://github.com/gleam-lang/gleam/releases/download/v${GLEAM_VERSION}/gleam-v${GLEAM_VERSION}-${ARCH}-unknown-linux-musl.tar.gz.sigstore" \
        -o /tmp/gleam.sigstore \
    && cosign verify-blob \
        --bundle /tmp/gleam.sigstore \
        --certificate-identity-regexp "^https://github.com/gleam-lang/gleam/.*@refs/tags/v${GLEAM_VERSION}$" \
        --certificate-oidc-issuer "https://token.actions.githubusercontent.com" \
        /tmp/gleam.tar.gz \
    && tar -xzf /tmp/gleam.tar.gz -C $GLEAM_HOME/bin \
    && chmod a+x $GLEAM_HOME/bin/gleam \
    && rm /tmp/gleam.tar.gz /tmp/gleam.sigstore \
    && $GLEAM_HOME/bin/gleam --version

FROM scratch AS gleam
COPY --from=gleambuild /opt/gleam /opt/gleam

#------------------------------------------------------------------------
# Elixir (Mix SBoM)
FROM ort-base-image AS mixsbombuild

COPY --from=cosign /ko-app/cosign /usr/local/bin/cosign

ARG MIX_SBOM_VERSION

ENV MIX_SBOM_HOME=/opt/mix_sbom

# Download and verify mix_sbom binary signature
RUN mkdir -p $MIX_SBOM_HOME/bin \
    && ARCH=$(arch | sed s/aarch64/ARM64/ | sed s/x86_64/X64/) \
    && curl -sSL "https://github.com/erlef/mix_sbom/releases/download/v${MIX_SBOM_VERSION}/mix_sbom_Linux_${ARCH}" \
       -o $MIX_SBOM_HOME/bin/mix_sbom \
    && curl -sSL "https://github.com/erlef/mix_sbom/releases/download/v${MIX_SBOM_VERSION}/mix_sbom_Linux_${ARCH}.sigstore" \
       -o /tmp/mix_sbom.sigstore \
    && cosign verify-blob \
       --bundle /tmp/mix_sbom.sigstore \
       --certificate-identity-regexp "^https://github.com/erlef/mix_sbom/.*@refs/tags/v${MIX_SBOM_VERSION}$" \
       --certificate-oidc-issuer "https://token.actions.githubusercontent.com" \
       $MIX_SBOM_HOME/bin/mix_sbom \
    && chmod a+x $MIX_SBOM_HOME/bin/mix_sbom \
    && rm /tmp/mix_sbom.sigstore \
    && $MIX_SBOM_HOME/bin/mix_sbom --version

FROM scratch AS mixsbom
COPY --from=mixsbombuild /opt/mix_sbom /opt/mix_sbom

#------------------------------------------------------------------------
# Erlang (Rebar3 SBoM wrapped in Bombom)
FROM ort-base-image AS bombombuild

COPY --from=cosign /ko-app/cosign /usr/local/bin/cosign

ARG BOMBOM_VERSION

ENV BOMBOM_HOME=/opt/bombom

# Download and verify bombom binary signature
RUN mkdir -p $BOMBOM_HOME/bin \
    && ARCH=$(arch | sed s/aarch64/arm64/ | sed s/x86_64/amd64/) \
    && curl -sSL "https://github.com/erlef/bombom/releases/download/${BOMBOM_VERSION}/bombom-linux-${ARCH}.bin" \
       -o $BOMBOM_HOME/bin/bombom \
    && curl -sSL "https://github.com/erlef/bombom/releases/download/${BOMBOM_VERSION}/bombom-linux-${ARCH}.bin.sigstore" \
       -o /tmp/bombom.sigstore \
    && cosign verify-blob \
       --bundle /tmp/bombom.sigstore \
       --certificate-identity-regexp "^https://github.com/erlef/bombom/.*@refs/tags/${BOMBOM_VERSION}$" \
       --certificate-oidc-issuer "https://token.actions.githubusercontent.com" \
       $BOMBOM_HOME/bin/bombom \
    && chmod a+x $BOMBOM_HOME/bin/bombom \
    && rm /tmp/bombom.sigstore

FROM scratch AS bombom
COPY --from=bombombuild /opt/bombom /opt/bombom

#------------------------------------------------------------------------
# Components container
FROM ort-base-image AS components

ARG ABOM_VERSION
ARG COMPOSER_VERSION
ARG PHP_VERSION

# Remove ort build scripts
RUN sudo rm -rf /etc/analyzer_scripts

# Apt install commands.
RUN --mount=type=cache,target=/var/cache,sharing=locked \
    --mount=type=cache,target=/var/lib/apt,sharing=locked \
    --mount=type=tmpfs,target=/var/log \
    curl -fsSL "https://keyserver.ubuntu.com/pks/lookup?op=get&search=0x14aa40ec0831756756d7f66c4f4ea0aae5267a6c" | sudo gpg --dearmor -o /usr/share/keyrings/ondrej-php-keyring.gpg && \
    echo "deb [signed-by=/usr/share/keyrings/ondrej-php-keyring.gpg] https://ppa.launchpadcontent.net/ondrej/php/ubuntu noble main" | sudo tee /etc/apt/sources.list.d/ondrej-php.list && \
    sudo apt-get update && \
    DEBIAN_FRONTEND=noninteractive sudo apt-get install -y --no-install-recommends \
        php${PHP_VERSION}-cli \
        subversion

ENV ABOM_HOME=/opt/abom
ENV PATH=$PATH:$ABOM_HOME
RUN sudo mise install-into github:JulietSecurity/abom@$ABOM_VERSION $ABOM_HOME

# Python
ENV PYENV_ROOT=/opt/python
ENV PATH=$PATH:$PYENV_ROOT/shims:$PYENV_ROOT/bin:$PYENV_ROOT/conan2/bin
COPY --from=python --chown=$USER:$USER $PYENV_ROOT $PYENV_ROOT

# NodeJS
ARG NODEJS_VERSION
ENV FNM_DIR=/opt/fnm
ENV PATH=$PATH:$FNM_DIR:$FNM_DIR/node-versions/v$NODEJS_VERSION/installation/bin
COPY --from=node --chown=$USER:$USER $FNM_DIR $FNM_DIR
# Required for Corepack to dynamically modify binaries of supported package managers.
RUN chmod -R a+rwX $FNM_DIR

# Rust
ENV RUST_HOME=/opt/rust
ENV CARGO_HOME=$RUST_HOME/cargo
ENV RUSTUP_HOME=$RUST_HOME/rustup
ENV PATH=$PATH:$CARGO_HOME/bin:$RUSTUP_HOME/bin
COPY --from=rust --chown=$USER:$USER /opt/rust /opt/rust
RUN chmod o+rwx $CARGO_HOME

# cargo-credential-netrc
ENV CARGO_CREDENTIAL_NETRC_HOME=/opt/cargo-credential-netrc
ENV PATH=$PATH:$CARGO_CREDENTIAL_NETRC_HOME/bin
COPY --from=cargo-credential-netrc $CARGO_CREDENTIAL_NETRC_HOME $CARGO_CREDENTIAL_NETRC_HOME

# Golang
ENV PATH=$PATH:/opt/go/bin
COPY --from=golang --chown=$USER:$USER /opt/go /opt/go

# Ruby
ENV RBENV_ROOT=/opt/rbenv/
ENV GEM_HOME=/var/tmp/gem
ENV PATH=$PATH:$RBENV_ROOT/bin:$RBENV_ROOT/shims:$RBENV_ROOT/plugins/ruby-install/bin
COPY --from=ruby --chown=$USER:$USER $RBENV_ROOT $RBENV_ROOT

# Repo and Android
ENV ANDROID_HOME=/opt/android-sdk
ENV ANDROID_SDK_ROOT=$ANDROID_HOME
ENV ANDROID_USER_HOME=$HOME/.android
ENV PATH=$PATH:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/cmdline-tools/bin
ENV PATH=$PATH:$ANDROID_HOME/platform-tools
COPY --from=android --chown=$USER:$USER $ANDROID_HOME $ANDROID_HOME
RUN chmod o+rw $ANDROID_HOME

# Swift
ENV SWIFT_HOME=/opt/swift
ENV PATH=$PATH:$SWIFT_HOME/bin
COPY --from=swift --chown=$USER:$USER $SWIFT_HOME $SWIFT_HOME
RUN --mount=type=cache,target=/var/cache,sharing=locked \
    --mount=type=cache,target=/var/lib/apt,sharing=locked \
    --mount=type=tmpfs,target=/var/log \
    sudo apt-get update \
    && DEBIAN_FRONTEND=noninteractive sudo apt-get install -y --no-install-recommends libncurses6

# SBT
ENV SBT_HOME=/opt/sbt
ENV PATH=$PATH:$SBT_HOME/bin
COPY --from=sbt --chown=$USER:$USER $SBT_HOME $SBT_HOME

# Dart
ENV DART_SDK=/opt/dart-sdk
ENV PATH=$PATH:$DART_SDK/bin
COPY --from=dart --chown=$USER:$USER $DART_SDK $DART_SDK

# Dotnet
ENV DOTNET_HOME=/opt/dotnet
ENV NUGET_INSPECTOR_HOME=$DOTNET_HOME
ENV PATH=$PATH:$DOTNET_HOME:$DOTNET_HOME/tools:$DOTNET_HOME/bin

COPY --from=dotnet --chown=$USER:$USER $DOTNET_HOME $DOTNET_HOME

# PHP composer
ENV PATH=$PATH:/opt/php/bin
RUN mkdir -p /opt/php/bin \
    && curl -ksS https://getcomposer.org/installer | php -- --install-dir=/opt/php/bin --filename=composer --$COMPOSER_VERSION

# Haskell
ENV HASKELL_HOME=/opt/haskell
ENV PATH=$PATH:$HASKELL_HOME/bin
COPY --from=haskell --chown=$USER:$USER $HASKELL_HOME $HASKELL_HOME

# Bazel
ENV BAZEL_HOME=/opt/bazel
ENV PATH=$PATH:$BAZEL_HOME/bin

COPY --from=bazel $BAZEL_HOME $BAZEL_HOME
COPY --from=bazel --chown=$USER:$USER /opt/go/bin/buildozer /opt/go/bin/buildozer

# Gleam
ENV GLEAM_HOME=/opt/gleam
ENV PATH=$PATH:$GLEAM_HOME/bin
COPY --from=gleam --chown=$USER:$USER $GLEAM_HOME $GLEAM_HOME

# Elixir (Mix SBoM)
ENV MIX_SBOM_HOME=/opt/mix_sbom
ENV PATH=$PATH:$MIX_SBOM_HOME/bin
COPY --from=mixsbom --chown=$USER:$USER $MIX_SBOM_HOME $MIX_SBOM_HOME

# Erlang (Rebar3 SBoM wrapped in Bombom)
ENV BOMBOM_HOME=/opt/bombom
ENV PATH=$PATH:$BOMBOM_HOME/bin
COPY --from=bombom --chown=$USER:$USER $BOMBOM_HOME $BOMBOM_HOME

# Make sure the user executing the container has access rights in the $CARGO_HOME directory.
RUN sudo chgrp -R 0 $CARGO_HOME && sudo chmod -R g+rwX $CARGO_HOME

COPY --chmod=755 scripts/await.sh /etc/analyzer_scripts/await.sh
