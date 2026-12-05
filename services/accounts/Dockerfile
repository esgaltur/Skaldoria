# Builds the accounts service for the Raspberry Pi (Linux, 64-bit ARM) on any x86-64 Docker host.
# scripts/deploy-accounts.ps1 runs it; the result is the binary alone. glibc here (Debian 12,
# 2.36) is older than the Pi's (Ubuntu 24.04, 2.39), so the binary runs there.
FROM rust:1.93.1-bookworm AS build
RUN apt-get update \
 && apt-get install -y --no-install-recommends gcc-aarch64-linux-gnu libc6-dev-arm64-cross \
 && rm -rf /var/lib/apt/lists/*
RUN rustup target add aarch64-unknown-linux-gnu
# The C compiler builds the bundled SQLite; the Unix-only code is checked here, so warnings fail.
ENV CARGO_TARGET_AARCH64_UNKNOWN_LINUX_GNU_LINKER=aarch64-linux-gnu-gcc \
    CC_aarch64_unknown_linux_gnu=aarch64-linux-gnu-gcc \
    RUSTFLAGS="-D warnings"
WORKDIR /src
COPY Cargo.toml Cargo.lock ./
COPY src ./src
RUN --mount=type=cache,target=/usr/local/cargo/registry \
    --mount=type=cache,target=/src/target \
    cargo build --release --locked --target aarch64-unknown-linux-gnu \
 && cp target/aarch64-unknown-linux-gnu/release/skaldoria-accounts /skaldoria-accounts

FROM scratch
COPY --from=build /skaldoria-accounts /
