# Build arm64 release binary for metro-layout (good_lp + HiGHS).
# Keeps HiGHS C++ and cmake completely off the t4g.micro host.
FROM rust:1.85-bookworm AS builder

RUN apt-get update && apt-get install -y --no-install-recommends \
    cmake \
    build-essential \
    pkg-config \
    libclang-dev \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY Cargo.toml ./
COPY src ./src

RUN cargo build --release --bin metro-layout

FROM debian:bookworm-slim AS runtime

RUN apt-get update && apt-get install -y --no-install-recommends \
    ca-certificates \
    libstdc++6 \
    libgomp1 \
    && rm -rf /var/lib/apt/lists/*

COPY --from=builder /app/target/release/metro-layout /usr/local/bin/metro-layout

# Default Lambda-compatible invocation: configurable via TOC_ALLOWLIST (e.g. "LM").
ENTRYPOINT ["/usr/local/bin/metro-layout"]
