# Build arm64 release binary for feed-recorder (runs on t4g.micro).
FROM rust:1.85-bookworm AS builder

RUN apt-get update && apt-get install -y --no-install-recommends \
    cmake \
    build-essential \
    pkg-config \
    libsasl2-dev \
    libssl-dev \
    libz-dev \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY Cargo.toml rust-toolchain.toml ./
COPY crates ./crates

RUN cargo build --release -p feed-recorder

FROM debian:bookworm-slim AS runtime

RUN apt-get update && apt-get install -y --no-install-recommends \
    ca-certificates \
    libsasl2-2 \
    libssl3 \
    curl \
    && rm -rf /var/lib/apt/lists/*

COPY --from=builder /app/target/release/feed-recorder /usr/local/bin/feed-recorder

RUN mkdir -p /data/spool/kafka

EXPOSE 8085
ENTRYPOINT ["/usr/local/bin/feed-recorder"]
