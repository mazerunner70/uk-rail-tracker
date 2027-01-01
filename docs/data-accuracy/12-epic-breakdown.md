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
| **E1-S1** | Scaffold `apps/local-timetable/server-rs` Cargo workspace | Workspace crates: `feed-recorder`, `kernel`, `adapters`, `server`, `detector`, `investigate-ui`; arm64 release build verified |
| **E1-S2** | Implement `feed-recorder` single-consumer ingress, local spool & hourly gzip S3 writer | Uses the **sole permitted `KAFKA_GROUP_ID`** (no broker offset commits; persists local cursor); streams raw UTF-8 JSON untouched to `/data/spool/kafka/*.jsonl` (24–48 h rolling) and hourly `.jsonl.gz` objects in S3 |
| **E1-S3** | Mirror MCA/CFA feed files & configure S3 lifecycle policy | Copies every incoming `.MCA`/`.CFA` from `raildata-ingest-0701` (no Kafka contention; safe to enable immediately while TS is live); Terraform lifecycle rule moves/expires archive objects after 90 days |
| **E1-S4** | Deploy `feed-recorder` & switch off frozen TS server | Once `feed-recorder` is deployed, **switch off the TS server completely** so `feed-recorder` immediately owns the single `KAFKA_GROUP_ID` and begins accumulating the archive. TS stays deployable via GHA `backend: ts` only as rollback if the Rust rewrite is abandoned. Health alert on stalled writes or spool > 4 GB |
| **E1-S5** | Add CloudWatch health metrics, SNS alerting & host watchdog for `feed-recorder` | 5-min `systemd` timer polls `127.0.0.1:8085/health`, publishes custom CloudWatch metrics (`urt-lt/feed-recorder`), and fires Terraform SNS alarms (optional `alert_email`) on stall, missing heartbeat, spool ≥ 4 GiB, or persistent S3 upload/mirror errors |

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
| **E3-S1** | Implement fresh SQLite DDL & retention pruning (`11-target-schema.md`) | `journeys` uses `date_runs_from` (never `run_date`); `live_stops`, `run_overrides`, `live_associations`, `dead_letter`, `feed_receipt`, `audit_events`, `applied_updates` (7-day retention pruned if DB > 18 GB) |
| **E3-S2** | Build `.MSN` / `stations.xml` / bank-holiday reference loaders | `.MSN` primary for TIPLOC↔CRS/names, `stations.xml` fallback; committed static JSON from gov.uk `bank-holidays.json` (`X`/`E`/`G` rules) |
| **E3-S3** | Build 80-byte zero-copy CIF (`.MCA`/`.CFA`) adapter | Parses `HD`, `TI`, `TA`, `TD`, `AA`, `BS`, `BX`, `LO`, `CR`, `LI`, `LT`, `ZZ`; fixes `AA` routing (`D-06`); extracts `planned_platform`, `Activity` → `call_kind` (`02` §4.2), `headcode`, `rsid`, `wtt_*`; one SQLite transaction per file |
| **E3-S4** | Build Push Port v19 local-spool adapter & `dead_letter` handling | **Tails `feed-recorder`'s local spool** (no direct RDM Kafka connection in `server-rs`; S3 fallback on gap); decodes `Pport`/`uR`/`sR` into typed kernel updates; one transaction per message; decode errors/kernel `refuse` write raw payload to `dead_letter` + alarm and advance SQLite `kafka_offsets` |
| **E3-S5** | Implement always-on affected-key persist check (`INV-06`) | Projects only modified keys back from SQLite after each micro-batch (`O(batch size)`) and asserts equality with kernel `NextStore` slice |

---

## Epic 4 — Rust HTTP Server (KDD-008 Wire Parity)

**Goal:** Port all HTTP routes to Rust so a single Rust process owns both ingest and reads with wire compatibility matching KDD-008.  
**Exit criterion:** Existing `contract/board/cases` suite passes against the Rust server.

| Story | Summary | Acceptance criteria / Key notes |
|-------|---------|---------------------------------|
| **E4-S1** | Port `/board` and `/service` | Wire-compatible with KDD-008; hides `wet`; ORs `platsup \|\| cis_platsup`; surfaces `cancelled`, `deactivated`, `delayed`, per-stop `can`, `planned_platform`, and `Activity` rules |
| **E4-S2** | Port `/service/alternatives`, `/network`, `/network-map`, `/load`, `/pair` | Full feature parity with the existing TS HTTP endpoints |
| **E4-S3** | Port `/sim/*` routes | Matches existing simulator endpoints (`/sim`, `/sim/state`, `/sim/load`, `/sim/start`, `/sim/pause`, `/sim/reset`, `/sim/stop`, `/sim/jump-next-stop`, `/sim/rate`) |
| **E4-S4** | Run `contract/board/cases` against Rust server | All cases pass; any intentional accuracy-fix output diffs updated with a KDD note |

---

## Epic 5 — Coexistence, Offline Replay Gate & GHA Cut-Over Switch

**Goal:** Validate the Rust backend on real archived feeds and enable zero-friction cut-over and rollback between TS and Rust via GitHub Actions.  
**Exit criterion:** Offline replay gate passes (0 dead letters, 0 panics, passing persist checks); `backend: ts|rust` switch tested for both forward cut-over and rollback.

| Story | Summary | Acceptance criteria / Key notes |
|-------|---------|---------------------------------|
| **E5-S1** | Expand EC2 volume to 30 GB & configure separate Rust DB | Terraform `root_volume_gb = 30`; Rust uses its own SQLite path and reads `feed-recorder`'s local spool; only one RDM Kafka consumer ever runs at a time |
| **E5-S2** | Build offline replay runner over `feed-recorder` S3 archive | Replays accumulated MCA/CFA + Kafka archive through Rust kernel & SQLite adapter; asserts 0 dead letters, 0 panics, and full-table persist check |
| **E5-S3** | Add `backend: ts\|rust` switch to `.github/workflows/aws-deploy.yml` | `rust` stops TS, starts `feed-recorder` + `server-rs`; `ts` stops `feed-recorder` + `server-rs`, starts TS (respects single `KAFKA_GROUP_ID`). TS image remains deployable for rollback |
| **E5-S4** | Execute cut-over & verify production stability | Switch to `rust`, confirm RSS headroom on `t4g.micro`, Kafka lag drains, and live `/board` & `/service` healthy |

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
