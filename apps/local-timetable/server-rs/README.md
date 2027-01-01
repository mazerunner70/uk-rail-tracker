# `server-rs` — Release 0.7.8 Rust Backend Workspace

Cargo workspace for the `uk-rail-tracker` Release 0.7.8 data-accuracy rewrite (see `docs/data-accuracy/12-epic-breakdown.md` and `docs/data-accuracy/13-server-architecture.md`).

## Crates

| Crate | Purpose | Epic |
|-------|---------|------|
| `feed-recorder` | Sole RDM Kafka consumer (single `KAFKA_GROUP_ID`, no broker commits); local rolling spool + hourly `.jsonl.gz` S3 archive + `.MCA`/`.CFA` mirror + `/health` | E1 |
| `kernel` | Pure `no_std + alloc` closed transform kernel with mandatory `kani` proofs | E2 |
| `adapters` | SQLite schema (`11-target-schema.md`), CIF/MSN/BH decoders, spool reader, `INV-06` persist check | E3 |
| `server` | HTTP server (KDD-008 wire parity) | E4 |
| `detector` | Live accuracy detector vs OpenLDBWS | E6 |
| `investigate-ui` | Side-by-side journey investigation web UI | E6 |

## Build & Test

```bash
# Run unit tests across the workspace
cargo test --workspace

# Release build for arm64 (t4g.micro)
cargo build --release -p feed-recorder --target aarch64-unknown-linux-gnu
```

## Running `feed-recorder`

`feed-recorder` requires the same `KAFKA_*` environment variables as the TS server (`KAFKA_BOOTSTRAP_SERVERS`, `KAFKA_CONSUMER_KEY`, `KAFKA_CONSUMER_SECRET`, `KAFKA_GROUP_ID`, `KAFKA_TOPIC_JSON`).

Optional configuration:
- `SPOOL_DIR` (default: `/data/spool/kafka`)
- `SPOOL_RETENTION_HOURS` (default: `48`)
- `SPOOL_ALERT_BYTES` (default: `4294967296`, 4 GiB)
- `STATE_FILE` (default: `/data/spool/recorder_offsets.json`)
- `ARCHIVE_BUCKET` (S3 bucket for hourly `.jsonl.gz` + mirrored `.MCA`/`.CFA` files)
- `ARCHIVE_PREFIX` (default: `feed-archive`)
- `RECEPTION_BUCKET` (default: `raildata-ingest-0701`)
- `MCA_MIRROR_INTERVAL_SECS` (default: `300`)
- `HEALTH_PORT` (default: `8085`)
- `STALL_TIMEOUT_SECS` (default: `300`)
- `AWS_REGION` (default: `eu-west-2`)

> **Important:** Rail Data Marketplace permits only one `KAFKA_GROUP_ID` per subscription. Stop the frozen TS server (`urt-lt-server`) before starting `feed-recorder`. `feed-recorder` never commits offsets to the Kafka broker.
