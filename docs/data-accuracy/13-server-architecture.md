# 13 — Server & Feed Ingress Architecture (Draft KDD)

**Status:** Proposed — lives in `docs/data-accuracy/` for review; promote to `docs/kdd/` once approved.  
**Context:** Release 0.7.8 Rust rewrite on `t4g.micro` (1 GB RAM, arm64, 30 GB gp3).  
**Constraint discovered:** Rail Data Marketplace (RDM) **allows only one `KAFKA_GROUP_ID` per subscription** and rejects any other group ID (see `apps/local-timetable/docs/kafka-updates.md` and `docs/kdd/007-aws-deployment.md`). Resume position comes from local offsets, never from Kafka broker commits.

---

## 1. Architectural decision

**Decouple RDM Kafka connectivity from the application server by making `feed-recorder` the single Kafka ingress process.**

- **Only `feed-recorder`** connects to RDM Kafka using the sole permitted `KAFKA_GROUP_ID` (never commits offsets to the broker; persists its own cursor locally).
- **`feed-recorder` tees every raw message** to:
  1. **Local rolling spool** on disk (`/data/spool/kafka/YYYYMMDD-HH.jsonl`, rotated hourly, 24–48 h local retention).
  2. **S3 archive** (`YYYY/MM/DD/HH.jsonl.gz`, 90-day lifecycle → Glacier/delete), plus copies of incoming `.MCA`/`.CFA` files from `raildata-ingest-0701`.
- **`server-rs` (Rust backend)** does **not** connect to RDM Kafka directly. It tails the local spool written by `feed-recorder`, tracks its own cursor in SQLite `kafka_offsets`, runs the pure `no_std + alloc` kernel (`apply(store, update)`), enforces `INV-06` persist checks, and serves HTTP (`/board`, `/service`, `/load`, `/network*`, `/pair`, `/sim/*`).

---

## 2. System topology (steady state on `t4g.micro`)

```mermaid
flowchart LR
    RDM["RDM Kafka\n(single KAFKA_GROUP_ID\nno broker commit)"] --> REC["feed-recorder (Rust)\n~10-20 MB RSS"]
    S3IN["S3: raildata-ingest-0701\n(.MCA / .CFA)"] --> ING["server-rs CIF loader\n(per-file tx)"]
    S3IN --> REC
    REC --> SPOOL["Local spool\n/data/spool/kafka/*.jsonl\n(24-48 h rolling)"]
    REC --> S3ARC["S3 Archive\n*.jsonl.gz\n(90-day lifecycle)"]
    SPOOL --> SRV["server-rs (Rust)\nkernel + adapters + HTTP\n~50-100 MB RSS"]
    ING --> DB[("SQLite (WAL)\n~11-21 GB / 30 GB")]
    SRV --> DB
    SRV --> FE["CloudFront / FE / Android\n(KDD-008 wire contract)"]
    S3ARC --> UI["investigate-ui (07)\n& offline replay"]
    DB --> AUD["Daily audit (08)\n& weekly drift"]
    SRV --> DET["Accuracy detector (06)\nvs OpenLDBWS"]
```

### Text fallback
- `RDM Kafka (1 KAFKA_GROUP_ID)` → `feed-recorder` → (a) local hourly spool + (b) S3 gzip archive.
- `S3 raildata-ingest-0701 (.MCA/.CFA)` → `feed-recorder` (archive copy) and `server-rs` (per-file SQLite tx).
- `Local spool` → `server-rs` (pure kernel → SQLite WAL + `INV-06` persist check) → HTTP endpoints (KDD-008).
- `SQLite` + `S3 archive` → `investigate-ui`, offline replay, daily audit, weekly drift, and accuracy detector.

---

## 3. Why this solves the single-consumer-group problem

| Concern | Direct Kafka in each app | `feed-recorder` ingress + local spool |
|---------|--------------------------|---------------------------------------|
| RDM `KAFKA_GROUP_ID` limit | Violated by running recorder + server together | **Respected** — exactly one RDM connection ever |
| Restart / crash of `server-rs` | Risks RDM session churn or missed bursts | `feed-recorder` keeps recording uninterrupted; `server-rs` catches up from its SQLite cursor in seconds |
| Offline replay & regression tests | Needs separate capture hack | Same spool/archive format feeds the kernel directly |
| TS ↔ Rust backend switch | Both would fight for `KAFKA_GROUP_ID` | Only `server-rs` reads the spool; TS rollback reconnects to RDM when `feed-recorder` is stopped |
| Memory footprint (`t4g.micro`) | Duplicate Kafka TLS/SASL stacks | One tiny Rust TLS consumer (~10–20 MB RSS) |

---

## 4. Transition & rollback with the frozen TS server

Because the frozen TS server reads directly from RDM Kafka using the **same** `KAFKA_GROUP_ID`, **`feed-recorder` and the TS server cannot both consume RDM simultaneously**.

**Decision:** To keep cut-over simple, **switch off the TS server completely once `feed-recorder` is deployed.**

- **`feed-recorder` deploys first** and immediately takes over the single RDM `KAFKA_GROUP_ID`, writing the local rolling spool and S3 hourly `.jsonl.gz` archive (plus mirroring `.MCA`/`.CFA` from `raildata-ingest-0701`).
- **Live serving resumes on `server-rs`** once Epics 2–4 land; it tails the local spool written by `feed-recorder` (with S3 replay covering the recorded archive).
- **Fallback / rollback (`backend: ts`):** The TS server remains deployable only in case the Rust rewrite is abandoned — GHA stops `feed-recorder` + `server-rs` and restarts TS on the single `KAFKA_GROUP_ID`.

> **Important:** `feed-recorder` tracks its own **single** offset file (`recorder_offsets.json` / small SQLite) and never commits to RDM.

---

## 5. Process & failure boundaries

| Failure | Behaviour | Impact |
|---------|-----------|--------|
| `server-rs` crashes or restarts | `feed-recorder` keeps writing local spool + S3 | Zero data loss; `server-rs` resumes from SQLite `kafka_offsets` |
| `feed-recorder` disconnects from RDM | Exponential backoff reconnect from last local offset | Resumes from RDM retention window; alerts if stalled > 5 min |
| S3 upload fails temporarily | Local spool retained; uploader retries hourly `.gz` objects | Disk-pressure alert if spool exceeds 4 GB |
| Bad / undecodable Kafka message | `feed-recorder` still archives raw bytes untouched; `server-rs` writes raw message to `dead_letter` + alarm and advances cursor | Consumer never stalls; message remains inspectable |
| Local spool pruned before `server-rs` catches up | `server-rs` detects offset gap and pulls missing hourly `.jsonl.gz` from S3 | Automatic recovery without touching RDM |

---

## 6. Resource budget (`t4g.micro` — 1 GB RAM, 30 GB gp3)

| Component | RAM (RSS) | Disk |
|-----------|-----------|------|
| OS + systemd/Docker | ~150–200 MB | ~6–8 GB |
| `feed-recorder` | ~10–20 MB | Local spool: ~0.5–1.5 GB (24–48 h rolling) |
| `server-rs` (ingest + HTTP) | ~50–100 MB | SQLite: ~11–21 GB (see [`11-target-schema.md`](11-target-schema.md)) |
| SQLite page cache (remaining RAM) | ~650–750 MB | — |
| **Total** | **Fits comfortably in 1 GB** | **~18–30 GB (monitor `applied_updates` 7-day cap)** |

*Note: If total disk usage exceeds 22 GB, automatically reduce SQLite `applied_updates` retention from 7 days to 2–3 days; full history always remains in S3.*

---

## 7. Security & IAM

- `feed-recorder` holds RDM Kafka credentials and `s3:PutObject` scoped to the archive prefix (`feed-archive/`).
- `server-rs` needs **no RDM Kafka credentials** at runtime (only `s3:GetObject` on `raildata-ingest-0701` and archive prefix for gap recovery / `investigate-ui`).
- Admin drift endpoints stay protected by the existing Cognito JWT `admin` group (`localhost` bypass in dev).
