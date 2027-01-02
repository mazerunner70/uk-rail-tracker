# 12 — Release 0.7.8 Epic & Story Breakdown (Confluence Draft)

**Status:** Draft for Confluence publish  
**Parent page:** [Release 0.7.8 - Data accuracy](https://mazer92.atlassian.net/wiki/spaces/URT/pages/7176193/Release+0.7.8+-+Data+accuracy)  
**Target:** **> 99.9%** agreement between `uk-rail-tracker` (`/board`, `/service`) and National Rail OpenLDBWS across the configured TOC allow-list (LM first), on an all-TOC Rust backend running on `t4g.micro` (1 GB RAM, 30 GB gp3).

**Source specs:** [`README.md`](README.md) · [`01`–`09`](README.md#document-index) · [`10-impl-notes.md`](10-impl-notes.md) · [`11-target-schema.md`](11-target-schema.md) · [`13-server-architecture.md`](13-server-architecture.md)

---

## Delivery sequencing overview

```mermaid
flowchart LR
    E1["E1: Feed Recorder\n& S3 Archive"] --> E5["E5: Replay Gate\n& GHA Switch"]
    E2["E2: Pure Rust Kernel\n& Kani Proofs"] --> E3["E3: SQLite Adapters\n& Ingest Pipelines"]
    E3 --> E4["E4: Rust HTTP Server\n(KDD-008 Parity)"]
    E3 --> E5
    E4 --> E5
    E5 --> E6["E6: Verification Tooling\n(Detector, Audit, UI)"]
    E6 --> E7["E7: Completeness &\n99.9% SLA Hardening"]
```

---

## Epic 1 — Permanent Feed Recorder & S3 Archive

**Goal:** Make `feed-recorder` the **sole RDM Kafka consumer** (respecting RDM's single-`KAFKA_GROUP_ID` limit — see [`13-server-architecture.md`](13-server-architecture.md)), writing raw messages to both a local rolling spool (for `server-rs` to tail) and S3 (90-day lifecycle → Glacier/delete), plus mirroring `.MCA`/`.CFA` files from `raildata-ingest-0701`.  
**Exit criterion:** Local hourly spool + gzipped S3 Kafka archive + MCA/CFA copies running reliably using the single permitted `KAFKA_GROUP_ID` (never committing offsets to the broker).

| Story | Summary | Acceptance criteria / Key notes |
|-------|---------|---------------------------------|
| **[SCRUM-127](https://mazer92.atlassian.net/browse/SCRUM-127)** | Scaffold `apps/local-timetable/server-rs` Cargo workspace | Workspace crates: `feed-recorder`, `kernel`, `adapters`, `server`, `detector`, `investigate-ui`; arm64 release build verified |
| **[SCRUM-128](https://mazer92.atlassian.net/browse/SCRUM-128)** | Implement `feed-recorder` single-consumer ingress, local spool & hourly gzip S3 writer | Uses the **sole permitted `KAFKA_GROUP_ID`** (no broker offset commits; persists local cursor); streams raw UTF-8 JSON untouched to `/data/spool/kafka/*.jsonl` (24–48 h rolling) and hourly `.jsonl.gz` objects in S3 |
| **[SCRUM-129](https://mazer92.atlassian.net/browse/SCRUM-129)** | Mirror MCA/CFA feed files & configure S3 lifecycle policy | Copies every incoming `.MCA`/`.CFA` from `raildata-ingest-0701` (no Kafka contention; safe to enable immediately while TS is live); Terraform lifecycle rule moves/expires archive objects after 90 days |
| **[SCRUM-130](https://mazer92.atlassian.net/browse/SCRUM-130)** | Deploy `feed-recorder` & switch off frozen TS server | Once `feed-recorder` is deployed, **switch off the TS server completely** so `feed-recorder` immediately owns the single `KAFKA_GROUP_ID` and begins accumulating the archive. TS stays deployable via GHA `backend: ts` only as rollback if the Rust rewrite is abandoned. Health alert on stalled writes or spool > 4 GB |
| **[SCRUM-131](https://mazer92.atlassian.net/browse/SCRUM-131)** | Add CloudWatch health metrics, SNS alerting & host watchdog for `feed-recorder` | 5-min `systemd` timer polls `127.0.0.1:8085/health`, publishes custom CloudWatch metrics (`urt-lt/feed-recorder`), and fires Terraform SNS alarms (optional `alert_email`) on stall, missing heartbeat, spool ≥ 4 GiB, or persistent S3 upload/mirror errors |

---

## Epic 2 — Pure Rust Kernel & Mandatory `kani` Proofs

**Goal:** Build the `no_std + alloc` closed transform kernel generic over a `Store` trait, with every rule ID in [`05-transform-and-dispositions.md`](05-transform-and-dispositions.md) formally proved.  
**Exit criterion:** Zero uncovered rule IDs in the CI compliance traceability matrix; all `kani` harnesses and `proptest` suites green.

| Story | Summary | Acceptance criteria / Key notes |
|-------|---------|---------------------------------|
| **E2-S1** | Define kernel newtypes & `Store` record shapes | `TrainUid`, `Rid`, `Tiploc`, `Crs`, `DateYyMmDd`, `PublicHhmm`, `WttTime`, `EpochMs`, `StopKey` (circular times); `BTreeMap`/fixed-capacity collections for `kani` |
| **E2-S2** | Implement `apply_cif` (`T-CIF-01`..`T-CIF-15`) | Per-file atomicity semantics; `MCA` full replace with `(uid, run_date)` live re-binding (`orphaned_live` audit); `CFA` `N`/`R`/`D`, `TI`/`TA`/`TD` (`TA` map-only), `AA` (`JJ`/`VV` type `P`); per-file-type sequence check (`CFA +1`, `999→001`) |
| **E2-S3** | Implement `apply_darwin` (`T-DAR-01`..`T-DAR-14`) | Per-message atomicity; per-field-group `last_ts` (`arr`/`dep`/`pass`/`plat`/`length`) + run-level `last_ts`; ignore-only stale handling (no buffering); `atRemoved`, `wet` isolation, `platsup`/`cisPlatsup`, partial ambiguous `TS` (`ambiguous_stop`), Darwin-only runs (`D:{rid}`), `deactivated` isolation, `live_associations` |
| **E2-S4** | Write mandatory `kani` harnesses (`T-CIF-*`, `T-DAR-*`, `INV-01`..`05`) | One harness per rule ID quoting the rule and stating bounds; verifies plan immutability, run-date isolation, cross-service isolation, refuse atomicity, and ignore purity |
| **E2-S5** | Add `proptest` suites & CI traceability matrix | Generates committed matrix (`rule ID → harness → pass/fail → bounds`); CI fails if any rule ID lacks a harness |

---

## Epic 3 — Target SQLite Schema, Adapters & Ingest Pipelines

**Goal:** Implement the fresh SQLite schema from [`11-target-schema.md`](11-target-schema.md), zero-copy CIF/MSN/bank-holiday decoders, Kafka micro-batch consumer with `dead_letter`, and the always-on persist check.  
**Exit criterion:** Full all-TOC MCA + CFA + Kafka stream ingests cleanly within 1 GB RAM and 30 GB disk budget; `INV-06` affected-key persist check green on every micro-batch.

| Story | Summary | Acceptance criteria / Key notes |
|-------|---------|---------------------------------|
| **[SCRUM-134](https://mazer92.atlassian.net/browse/SCRUM-134)** | Implement fresh SQLite DDL & retention pruning (`11-target-schema.md`) | `journeys` uses `date_runs_from` (never `run_date`); `live_stops`, `run_overrides`, `live_associations`, `dead_letter`, `feed_receipt`, `audit_events`, `applied_updates` (7-day retention pruned if DB > 18 GB) |
| **[SCRUM-132](https://mazer92.atlassian.net/browse/SCRUM-132)** | Build `.MSN` / `stations.xml` / bank-holiday reference loaders | `.MSN` primary for TIPLOC↔CRS/names, `stations.xml` fallback; committed static JSON from gov.uk `bank-holidays.json` (`X`/`E`/`G` rules) |
| **[SCRUM-133](https://mazer92.atlassian.net/browse/SCRUM-133)** | Build 80-byte zero-copy CIF (`.MCA`/`.CFA`) adapter | Parses `HD`, `TI`, `TA`, `TD`, `AA`, `BS`, `BX`, `LO`, `CR`, `LI`, `LT`, `ZZ`; fixes `AA` routing (`D-06`); extracts `planned_platform`, `Activity` → `call_kind` (`02` §4.2), `headcode`, `rsid`, `wtt_*`; one SQLite transaction per file |
| **[SCRUM-136](https://mazer92.atlassian.net/browse/SCRUM-136)** | Build Push Port v19 local-spool adapter & `dead_letter` handling | **Tails `feed-recorder`'s local spool** (no direct RDM Kafka connection in `server-rs`; S3 fallback on gap); decodes `Pport`/`uR`/`sR` into typed kernel updates; one transaction per message; decode errors/kernel `refuse` write raw payload to `dead_letter` + alarm and advance SQLite `kafka_offsets` |
| **[SCRUM-135](https://mazer92.atlassian.net/browse/SCRUM-135)** | Implement always-on affected-key persist check (`INV-06`) | Projects only modified keys back from SQLite after each micro-batch (`O(batch size)`) and asserts equality with kernel `NextStore` slice |

---

## Epic 4 — Rust HTTP Server (KDD-008 Wire Parity)

**Goal:** Port all HTTP routes to Rust (`axum` + `tokio`) so a single Rust process owns both ingest and reads with wire compatibility matching KDD-008, plus HTTP status/error monitoring. Live ingest loops (spool tailer + `.MCA`/`.CFA` loader) and ingest monitoring stay in Epic 5.  
**Exit criterion:** Existing `contract/board/cases` suite passes against the Rust `axum` app in `cargo test`; HTTP health/error monitoring (`urt-lt/server-rs`) is wired to CloudWatch, the shared SNS alerts topic, and dashboard.

| Story | Summary | Acceptance criteria / Key notes |
|-------|---------|---------------------------------|
| **[SCRUM-139](https://mazer92.atlassian.net/browse/SCRUM-139)** | Port `/board` and `/service` | `axum` + `tokio`; wire-compatible with KDD-008; hides `wet`; ORs `platsup \|\| cis_platsup`; surfaces `cancelled`, `deactivated`, `delayed`, per-stop `can`, `planned_platform`, and `Activity` rules |
| **[SCRUM-140](https://mazer92.atlassian.net/browse/SCRUM-140)** | Port `/service/alternatives`, `/network`, `/network-map`, `/load`, `/pair` | Full feature parity with the existing TS HTTP endpoints |
| **[SCRUM-137](https://mazer92.atlassian.net/browse/SCRUM-137)** | Port `/sim/*` routes | Matches existing simulator endpoints (`/sim`, `/sim/state`, `/sim/load`, `/sim/start`, `/sim/pause`, `/sim/reset`, `/sim/stop`, `/sim/jump-next-stop`, `/sim/rate`) |
| **[SCRUM-138](https://mazer92.atlassian.net/browse/SCRUM-138)** | Run `contract/board/cases` against Rust server | Native Rust integration test running all `contract/board/cases/*.json` fixtures directly against the `axum` app in `cargo test`; any intentional accuracy-fix output diffs updated with a KDD note |
| **[SCRUM-141](https://mazer92.atlassian.net/browse/SCRUM-141)** | Add HTTP status/error CloudWatch monitoring (`urt-lt/server-rs`) | Reuses `feed-recorder` pattern: loopback `/health` JSON exposes HTTP counters + 5-min `systemd` timer publishes to separate CloudWatch namespace `urt-lt/server-rs` sharing the existing SNS alerts topic + dedicated dashboard; tracks `2xx`, `3xx`, `4xx`, `5xx`, `non_200_3xx`, and per-route `4xx`/`5xx`; alarms on `5xx >= 1` (or `> 1%`) and sustained `4xx` spikes |

---

## Epic 5 — Coexistence, Offline Replay Gate, Live Ingest Monitoring & GHA Cut-Over Switch

**Goal:** Validate the Rust backend on real archived feeds, wire live ingest monitoring for recorder spool processing and inbound `.MCA`/`.CFA` arrival/processing, and enable zero-friction cut-over and rollback between TS and Rust via GitHub Actions.  
**Exit criterion:** Offline replay gate passes (0 dead letters, 0 panics, passing persist checks); live ingest alarms verified on `urt-lt/server-rs`; `backend: ts|rust` switch tested for both forward cut-over and rollback.

| Story | Summary | Acceptance criteria / Key notes |
|-------|---------|---------------------------------|
| **[SCRUM-142](https://mazer92.atlassian.net/browse/SCRUM-142)** | Expand EC2 volume to 30 GB & configure separate Rust DB | Terraform `root_volume_gb = 30`; Rust uses its own SQLite path and reads `feed-recorder`'s local spool; only one RDM Kafka consumer ever runs at a time |
| **[SCRUM-143](https://mazer92.atlassian.net/browse/SCRUM-143)** | Build offline replay runner over `feed-recorder` S3 archive | Replays accumulated MCA/CFA + Kafka archive through Rust kernel & SQLite adapter; asserts 0 dead letters, 0 panics, and full-table persist check |
| **[SCRUM-144](https://mazer92.atlassian.net/browse/SCRUM-144)** | Add `backend: ts\|rust` switch to `.github/workflows/aws-deploy.yml` | `rust` stops TS, starts `feed-recorder` + `server-rs`; `ts` stops `feed-recorder` + `server-rs`, starts TS (respects single `KAFKA_GROUP_ID`). TS image remains deployable for rollback |
| **[SCRUM-145](https://mazer92.atlassian.net/browse/SCRUM-145)** | Add live ingest monitoring (spool processing & inbound `.MCA`/`.CFA`) | Extends `urt-lt/server-rs` `/health`, CloudWatch metrics, alarms & dashboard: **(Spool)** lag behind spool head + stall alert (> 5 min with unread spool), disposition deltas (`applied`, `ignored`, `refused`, `dead_letter`) with immediate alarm on `dead_letter > 0`, `INV-06` persist-check failure P0 alarm, and S3 gap-recovery triggers; **(MCA/CFA processing)** tracks per-file-type **records read & applied** (total records read plus `BS` `N`/`R`/`D`, `AA`, `TI`/`TA`/`TD`, ignored/skipped, and `service_days` written) with **unusual change / anomaly detection** (e.g. CloudWatch anomaly band / delta threshold vs prior extract, plus alarm on zero/truncated `.MCA` or unexpected `.CFA` spike), **staleness detection** (age-since-last-applied gauges for `.MCA` and `.CFA`, CFA freshness alarm past `03:30` London `late_dtd`, expected `.MCA` freshness/staleness alarm, and mirror-to-apply lag from `raildata-ingest-0701`), **same-day duplicate-arrival CloudWatch alarm** (>1 `timetable_full.zip` or >1 `timetable_update.zip` in one day — CloudWatch alarm only, **no email/SNS notification**; continue using the latest file), per-file-type sequence continuity (`CFA +1`, `999→001`) alarm on gap/out-of-order/duplicate, parse/apply failure counter, and last-applied `file_name`/`extract_date`/record counts from `feed_receipt` |
| **[SCRUM-146](https://mazer92.atlassian.net/browse/SCRUM-146)** | Flatten `feed-recorder` CIF archive naming with UTC timestamp | Update `mirror.rs` (`mirror_dest_key` / `should_mirror_key`) for the two actual S3 objects (`timetable_full.zip` and `timetable_update.zip`), flattening the archive layout to include the UTC date and time from S3 `last_modified` (`feed-archive/cif/timetable_full-YYYYMMDD-HHMMSS.zip` and `feed-archive/cif/timetable_update-YYYYMMDD-HHMMSS.zip`) instead of nested `cif/YYYY/MM/DD/<basename>` folders; update unit tests and replay globbing accordingly |
| **[SCRUM-147](https://mazer92.atlassian.net/browse/SCRUM-147)** | Execute cut-over & verify production stability | Switch to `rust`, confirm RSS headroom on `t4g.micro`, Kafka/spool lag drains, MCA/CFA freshness & ingest alarms green, and live `/board` & `/service` healthy |
| **[SCRUM-148](https://mazer92.atlassian.net/browse/SCRUM-148)** | Port `metro_layout.py` to Rust (`good_lp` + `highs`) Lambda *(non-blocking follow-up PR)* | Separate PR after E5-S1..S6 stabilise (does not gate cut-over): add standalone `crates/metro-layout` crate using `good_lp` + `highs` with JSON input/output parity against `layout/metro_layout.py`, **configurable by TOC allow-list (`LM` initially, extensible to other TOCs later)** with per-TOC schematic JSON output; deploy as an arm64 AWS Lambda (`provided.al2023` or container image, keeping HiGHS C++ off `t4g.micro`) to produce the static schematic JSON consumed by `/network-map` (`state.network_schematic_path`) |

---

## Epic 6 — Continuous Verification Tooling

**Goal:** Ship automated accuracy detection, daily store auditing, weekly MCA drift reconciliation, and the side-by-side investigation web UI.  
**Exit criterion:** Rolling SLI-A/SLI-B dashboards live; daily audit runs after every nightly load; admins can triage weekly drift in the browser.

| Story | Summary | Acceptance criteria / Key notes |
|-------|---------|---------------------------------|
| **E6-S1** | Build live accuracy detector (`06-accuracy-detector.md`) | Compares `/board` & `/service` vs OpenLDBWS (`±1 min`, 30 s skew retry, `"No report"`/`"Starts here"` rules); reports unweighted + stratified SLI-A on configured TOC allow-list; exit precedence `3 > 2 > 1 > 0` |
| **E6-S2** | Build daily train-by-train store audit (`08-daily-store-audit.md`) | Event-driven after nightly CFA/MCA load (`03:30` London `late_dtd` fallback) + optional `13:00` check; checks `REF-*`, `CIF-*`, `TMP-*`, `LIV-*`, `VOL-*`, and upstream telemetry `UPS-01`..`09` |
| **E6-S3** | Build weekly MCA drift job & Cognito-protected admin page | Shadow-parses latest `.MCA` from S3 bucket **`raildata-ingest-0701`**; categorises diffs; admin web page gated by Cognito JWT `admin` group (localhost bypass in dev) with audited actions |
| **E6-S4** | Build side-by-side journey investigation web UI (`07-investigation-tooling.md`) | Inspects MCA, CFA, Darwin Kafka (7-day SQLite + S3 fallback), SQLite, local `/service`, and optional live LDBWS; supports reusable comparison definitions (default 0 min tolerance) and one-click scrubbed fixture export |

---

## Epic 7 — Completeness & > 99.9% SLA Hardening

**Goal:** Close remaining rail-domain edge cases surfaced by the detector and daily audit to hold **SLI-A ≥ 99.9%** and **SLI-B ≥ 99.9%** over a rolling 30-day window.  
**Exit criterion:** 30-day rolling SLI-A ≥ 99.9%, SLI-B ≥ 99.9%, zero open P0 defects.

| Story | Summary | Acceptance criteria / Key notes |
|-------|---------|---------------------------------|
| **E7-S1** | Triage & fix top detector discrepancies | Convert real-world P0/P1 hits from `06`/`07` into `contract/board/cases` and `kani`/kernel regression tests |
| **E7-S2** | Complete passenger `JJ`/`VV` association handling | Join/divide display correlation across CIF `AA` and Darwin `live_associations` |
| **E7-S3** | Complete Bank Holiday (`G`/Scotland) & `Activity` edge cases | Verify `X`/`E`/`G` on real bank holidays and `D`/`U`/`R`/portion-activity stops against LDBWS |
| **E7-S4** | Confirm 30-day rolling > 99.9% SLA & close Release 0.7.8 | Publish SLI-A, SLI-B, upstream lag (`UPS-02`/`03`), and anomaly telemetry summary to Confluence |
