# syntax=docker/dockerfile:1.29

# This Dockerfile is the base image for the Scanner Docker image. It contains all the tooling required to run the
# Scanner.

# Copyright (C) 2023 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

ARG BASE_REGISTRY=""
ARG BASE_IMAGE_TAG="latest"

FROM ${BASE_REGISTRY}ort-server-base-image:$BASE_IMAGE_TAG AS base-image

RUN --mount=type=cache,target=/var/cache/apt,sharing=locked \
    --mount=type=cache,target=/var/lib/apt,sharing=locked \
    sudo apt-get update \
    && DEBIAN_FRONTEND=noninteractive sudo apt-get install -y --no-install-recommends \
    bzip2 \
    cmake \
    curl \
    gcc \
    git \
    libffi-dev \
    libgcrypt20 \
    libgmp-dev \
    libgomp1 \
    libpopt0 \
    libsqlite3-0 \
    libssl-dev \
    libxml2-dev \
    libxslt1-dev \
    libyaml-dev \
    libzstd1 \
    make \
    pkg-config \
    python3 \
    python3-pip \
    python3-venv \
    sudo \
    unzip \
    xz-utils \
    zlib1g \
    zlib1g-dev

# renovate: datasource=github-releases depName=fossology/fossology
ARG FOSSOLOGY_NOMOSSA_VERSION=4.7.3
# renovate: datasource=rubygems depName=licensee
ARG LICENSEE_VERSION=10.1.0
# renovate: datasource=github-releases depName=getprovenant/provenant extractVersion=^v(?<version>.*)$
ARG PROVENANT_VERSION=1.0.18
# renovate: datasource=ruby-version depName=ruby
ARG RUBY_VERSION=4.0.10
# renovate: datasource=pypi depName=scancode-toolkit
ARG SCANCODE_VERSION=33.0.0

# Use rbenv to install Licensee.
ENV RBENV_ROOT=/opt/rbenv
ENV PATH=$RBENV_ROOT/bin:$RBENV_ROOT/shims/:$RBENV_ROOT/plugins/ruby-build/bin:$PATH

RUN git clone --depth 1 https://github.com/rbenv/rbenv.git $RBENV_ROOT
RUN git clone --depth 1 https://github.com/rbenv/ruby-build.git "$(rbenv root)"/plugins/ruby-build
WORKDIR $RBENV_ROOT

RUN src/configure \
    && make -C src

RUN rbenv install $RUBY_VERSION -v \
    && rbenv global $RUBY_VERSION \
    && gem install licensee:$LICENSEE_VERSION

WORKDIR $HOME

# Install the Provenant binary from GitHub releases.
RUN mkdir -p /opt/provenant && \
    if [ "$(arch)" = "aarch64" ]; then \
        PROVENANT_ARCHIVE="provenant-linux-aarch64.tar.gz"; \
    else \
        PROVENANT_ARCHIVE="provenant-linux-x86_64.tar.gz"; \
    fi \
    && curl -LSs "https://github.com/getprovenant/provenant/releases/download/v$PROVENANT_VERSION/$PROVENANT_ARCHIVE" | tar -xz -C /opt/provenant

ENV PATH=/opt/provenant:$PATH

# Install the FOSSology-nomossa binary from GitHub releases.
RUN mkdir -p /opt/FOSSology-nomossa/bin \
    && curl -LSs "https://github.com/fossology/fossology/releases/download/$FOSSOLOGY_NOMOSSA_VERSION/FOSSology-nomossa" \
        -o /opt/FOSSology-nomossa/bin/FOSSology-nomossa \
    && chmod a+x /opt/FOSSology-nomossa/bin/FOSSology-nomossa

ENV PATH=/opt/FOSSology-nomossa/bin:$PATH

# Use pip to install ScanCode.
RUN curl -Os https://raw.githubusercontent.com/nexB/scancode-toolkit/v$SCANCODE_VERSION/requirements.txt && \
    python3 -m venv /opt/scancode && \
    /opt/scancode/bin/pip install --constraint requirements.txt scancode-toolkit==$SCANCODE_VERSION && \
    rm requirements.txt

ENV PATH=/opt/scancode/bin:$PATH
