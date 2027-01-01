# 10 — Implementation Notes: Gaps, Ambiguities & Decisions (pre-rewrite)

**Status:** All decisions closed (2026-12-31). Ready to update `README.md`, `01`–`09`, and write `11-target-schema.md`.  
**Purpose:** List every gap, contradiction, and undefined behaviour found in `README.md` and `01`–`09` that has to be settled **before** the Rust ingest/kernel rewrite starts, and record each decision once it is made.

Status legend: 🔴 open · 🟡 recommendation proposed · 🟢 decided

---

## A. Cross-document contradictions

| ID | Gap | Where | Status |
|----|-----|-------|--------|
| A-01 | **Kernel language.** README, glossary ("Kernel = pure TypeScript"), `05` §6 ("LemmaScript `//@ ensures`") and the `01` §5 Phase D exit (`lsc check` green) all say TypeScript + LemmaScript. `01` §4 and the `05` header say Rust + `proptest`/`kani`. | README, 01, 05 | 🟢 |
| A-02 | **TOC scope.** `01` §4 sizes for an all-TOC Rust ingest (525k `BS`). `05` has a `schedule D0 (non-LM TOC) → ignore` row, `06` filters LDBWS to `LM`/`LN`, and SLI-B is sized on "~1,500 LM runs". | 01, 05, 06 | 🟢 |
| A-03 | **Investigation tool form.** README, `01` and `06` describe an `investigate-journey` **CLI** (Rust). `07` now describes a **local web UI + HTTP API**. | README, 01, 06, 07 | 🟢 |
| A-04 | **CIF identity vs schema key.** The spec uses `(train_uid, date_runs_from, stp_indicator)`, but the current `journeys` table is `UNIQUE (train_uid, run_date, stp_indicator)`. `run_date` here really means `date_runs_from`, and that clashes with the glossary meaning of "run date". `08` REF-04 repeats the clash. | 05, 08, `sqliteSchema.ts` | 🟢 |
| A-05 | **Unknown/stale message handling.** `09` says "buffer briefly or ignore". `05` says `ignore` only, and a pure kernel cannot buffer. | 05, 09 | 🟢 |
| A-06 | **Retention vs forensics.** `01` §4 keeps `applied_updates.payload_json` for 24–48 h. `07` (Darwin collector), `08` LIV-05/UPS-05/UPS-06 and weekly drift all need longer history, plus retained raw MCA/CFA files. | 01, 07, 08 | 🟢 |

## B. Undefined kernel semantics (`05`)

| ID | Gap | Status |
|----|-----|--------|
| B-01 | **Atomicity unit for CIF.** Is `apply` per record or per file? "Unknown record → refuse" and "CFA gap → refuse" only make sense per file, but the transform table is written per record. The ignore invariant `cursor === prev + 1` is undefined for CIF records. | 🟢 |
| B-02 | **Darwin atomicity unit.** A Kafka message (`Pport`) holds many `uR` children. Which is the unit: the offset or each child? What happens when one child is `apply` and another is `ignore`? | 🟢 |
| B-03 | **Darwin `refuse` is undefined.** There is no Darwin refuse row. If refuse means "offset does not advance", one bad message stalls the consumer for ever, so a poison-pill / dead-letter policy is needed. | 🟢 |
| B-04 | **Audit logging vs ignore purity.** `ignore` must leave the store unchanged, yet it also has to write audit reason codes. Is the audit log part of `Store`? | 🟢 |
| B-05 | **`liveStops` keyed by CIF `seq`.** A Darwin `schedule` override can add, remove or reorder stops, so CIF `seq` stops being a stable stop identity. A key based on Darwin circular times (`tpl` + `wta`/`wtd`/`wtp`) is needed. | 🟢 |
| B-06 | **Ambiguous `TS` match (`D5` fails).** There is no row for it. Is the whole `TS` dropped, or only the ambiguous location? | 🟢 |
| B-07 | **Stale guard granularity.** `TS` messages are partial (changed locations only). Should `lastMessageTs` be kept per stop, per field (arr/dep/pass/plat), or per run? How are equal timestamps and `sR` snapshot replays handled? | 🟢 |
| B-08 | **`schedule` bind miss for a non-VSTP in-scope train** (e.g. the CIF schedule is missing after a CFA gap). There is no row. Also undefined: how a VSTP override mints a `serviceGuid`. | 🟢 |
| B-09 | **MCA full replace and live state.** `serviceGuid` embeds `dateFrom` + `stp`. If a new MCA changes either value, the "still-matching `(uid, runDate)`" live state and `ridAliases` point at a guid that no longer exists. A re-bind rule is needed. | 🟢 |
| B-10 | **Record shapes are undefined.** `ScheduleRecord`, `ServiceDayRecord`, `LiveStopState`, `RunOverrideState` and `AssocRecord` have no fields, including `CR`, headcode, RSID, `wtt_*`, `delayed`, `etUnknown`, `etmin`, `wet` and `uncertainty`. | 🟢 |
| B-11 | **`TA` rename cascade.** Does re-keying old→new TIPLOC rewrite `calling_points.tiploc` / `associations`, or only the map? | 🟢 |
| B-12 | **Darwin associations have no Store slot.** `association JJ/VV → apply (Phase E)` but the Store has no live association map. | 🟢 |
| B-13 | **`BS R` / `BS D` with absent id → `ignore`.** This hides plan corruption. Should it be `refuse` (stop the chain) or `ignore` + an audit alarm? | 🟢 |

## C. CIF rules (`02`)

| ID | Gap | Status |
|----|-----|--------|
| C-01 | **Bank-holiday calendar source** is unspecified (e.g. gov.uk `bank-holidays.json`, committed vs fetched). It is also unclear how `X` applies in Scotland and what defines the `G` "Glasgow" dates. | 🟢 |
| C-02 | **Passenger gating.** Gate on `Train Status` `P`/`1` only? What about `B`/`5` buses (LDBWS `busServices`), category (`EE`, `OO`, `XX`…) and Darwin `isPassengerSvc`? | 🟢 |
| C-03 | **Multiple overlapping `C` rows** are flagged as an anomaly in `02` §4 and `08` CIF-01, but they are harmless. Is `N` vs `P` on the same UID and date also a conflict? | 🟢 |
| C-04 | **MCA ↔ CFA sequence chaining.** After a full MCA reload, which `last_file_ref` must the next CFA chain to? How does the `999→001` rollover work? | 🟢 |
| C-05 | **`.MSN` vs `stations.xml` precedence** for TIPLOC→CRS. | 🟢 |
| C-06 | **Activity → public call mapping.** It is not written down which activity combinations yield arr-only / dep-only / hidden on `/board` (e.g. `D` → no departure, `U` → no arrival, `R` request). | 🟢 |

## D. Darwin rules (`03`)

| ID | Gap | Status |
|----|-----|--------|
| D-01 | **`wet` display.** It says "never display … unless explicitly flagged". What is the flag? | 🟢 |
| D-02 | **`etmin` / `uncertainty` / `detachFront` / `conf`** are marked `apply`, but no consumer or display rule is defined. | 🟢 |
| D-03 | **`platsup` vs `cisPlatsup`.** It says "separate or OR". Pick one. | 🟢 |

## E. Measurement (`01`, `06`, `08`)

| ID | Gap | Status |
|----|-----|--------|
| E-01 | **SLI denominator.** SLI-A is computed only over sampled stations and windows. Is that the official number? What weighting applies (core stations sampled 3× more)? | 🟢 |
| E-02 | **Forecast tolerance.** `06` uses ±1 min, while `07`'s example uses `timeMinutes: 0`. The handling of LDBWS `"No report"`, `"Starts here"` and post-departure actuals is undefined. | 🟢 |
| E-03 | **Detector exit codes.** For a long-running sampler, are exit codes per run? What is the precedence when both P0 and an LDBWS outage occur? | 🟢 |
| E-04 | **`08` admin page role.** No web auth or role system exists in the server today, and "Replace plan layer with MCA" is a mutating action. | 🟢 |
| E-05 | **Audit timing.** 03:00 runs before the `BOARD_CUTOVER` of 04:00, but the DTD window (22:30–01:00) is not guaranteed. What happens if the CFA has not arrived by 03:00? | 🟢 |
| E-06 | **Weekly drift needs a fresh MCA.** Is a full `RJTTF` downloaded weekly, and how is it fetched? | 🟢 |

## F. Delivery / migration

| ID | Gap | Status |
|----|-----|--------|
| F-01 | **Process topology.** Does the Rust binary own all SQLite writes while the TS HTTP server stays a reader? Single-writer or not? | 🟢 |
| F-02 | **Phase C (TS defect fixes)** comes before the Rust kernel in the roadmap. Fix the TS code first, or skip straight to Rust? | 🟢 |
| F-03 | **Target SQLite schema is not specified.** The current schema stores live forecasts on shared `calling_points` with a single `live_run_date`, which cannot represent `liveStops` per run date. New DDL is needed (live stops, run overrides, associations, `tiploc_map`, `feed_receipt`, headcode/RSID/WTT columns, audit log). | 🟢 |
| F-04 | **Cut-over plan.** Shadow-run Rust alongside TS (dual-write to a separate DB + compare) vs a big-bang switch. Is there a rollback path? | 🟢 |
| F-05 | **Persist-check cost.** Projecting the DB after every micro-batch on a `t4g.micro`: always on, sampled, or debug-only? | 🟢 |

---

## Decision log

### Round 1 (2026-12-31)

| Gap | Decision |
|-----|----------|
| A-01 🟢 | **Rust** kernel + `proptest`. **`kani` is mandatory**, not optional. Remove LemmaScript / `lsc check` from the README glossary, `05` §6 and the `01` Phase D exit. |
| A-02 🟢 | **Ingest all TOCs.** SLIs are measured on a configurable TOC allow-list (LM first). Delete the `05` row `schedule D0 (non-LM TOC) → ignore`. |
| A-03 🟢 | **Web UI only** (as `07` describes). Remove `investigate-journey` CLI references from the README, `01` and `06` (the detector report links to web-UI URLs instead). |
| F-01 🟢 | **Rust replaces the whole server**, including HTTP `/board` and `/service`. |
| F-02 🟢 | **Skip Phase C entirely.** No TS defect fixes; go straight to Rust. |
| B-01 🟢 | **Per-file transaction.** One `.MCA`/`.CFA` is one transaction, and any refuse rolls back the whole file. Per-record dispositions only decide what happens inside it. |
| B-02/B-03 🟢 | **Unit = one Kafka message.** Each child gets its own disposition and children apply in order in one SQLite transaction. A decode failure or kernel refuse sends the raw message to a `dead_letter` table and raises an alarm, and the offset still advances. |

### Round 2 (2026-12-31)

| Gap | Decision |
|-----|----------|
| Server scope 🟢 | **Port every route to Rust**: `/board`, `/service`, `/service/alternatives`, `/network`, `/network-map`, `/load`, `/pair`, `/sim/*`. The TS server is deleted at cut-over. |
| Wire contract 🟢 | **Wire-compatible with KDD-008.** `contract/board/cases` runs against the Rust server and gates cut-over. Accuracy fixes that change output update the cases, with a KDD note. |
| F-04 🟢 | **Big-bang switch** once the contract tests pass. |
| kani 🟢 | **kani proves all business logic** for how every message type from the source feeds interacts with the store. The kani assertions must be **auditable for compliance**. |
| Ordering 🟢 | **Build the Rust server first, then measure.** The detector (`06`) comes after the server. |
| B-05 🟢 | **Stable stop key = `(tiploc, occurrence/loc_suffix, wta\|wtd\|wtp)`**, i.e. Darwin's circular-times identity. The `liveStops` key becomes `guid\|runDate\|stopKey`, and `seq` is only a display order taken from the active pattern (CIF or Darwin override). |
| B-07 🟢 | **Stale guard per stop and field group** (`arr`, `dep`, `pass`, `plat`, `length`), each with its own `lastTs`. Apply when the incoming `@ts` ≥ the stored one; an equal timestamp re-applies idempotently. Run-level fields (cancel, deactivated, override pattern) have a separate run-level `lastTs`. |

### Round 3 (2026-12-31)

| Gap | Decision |
|-----|----------|
| kani sources 🟢 | kani contracts cover **MCA, CFA and Darwin Push Port**. LDBWS never writes the store, so it has no contract to prove. |
| Compliance 🟢 | Every row in the `05` transform and invariant tables gets a **stable rule ID** (`T-CIF-nn`, `T-DAR-nn`, `INV-nn`). Each kani harness is named after its ID, with a doc-comment that quotes the rule and states its bounds. CI emits a **traceability matrix** (rule ID → harness → pass/fail → bounds), committed per release, and **fails if any rule ID has no harness**. |
| Kernel design 🟢 | The kernel is **kani-friendly by design**: generic over a `Store` trait, `BTreeMap`/fixed-capacity collections in harnesses, no I/O, no floats, no `HashMap` randomness. The kernel crate is `no_std` + `alloc`. |
| F-04 / rollback 🟢 | **This supersedes Round 2's "TS server deleted at cut-over".** The Rust backend is built **alongside** the existing TS backend, and TS stays deployable in case the rewrite is abandoned. Cut-over and rollback are a **switch in the GHA deploy workflows**. |
| Replay gate 🟢 | Record **≥ 7 days** of raw CFA + Kafka messages now. Replay them offline through the Rust kernel; cut-over requires zero dead letters, zero panics and passing persist checks, in addition to the contract tests. |
| B-09 🟢 | **Re-bind by `(uid, runDate)`.** After an MCA replace, recompute `serviceDays`, then move each live run (`ridAliases`, `liveStops`, `runOverrides`) to the new guid that now owns `(uid, runDate)`. Stop keys carry over by tiploc + times. Live runs with no new owner go to an `orphaned_live` audit record and are dropped. |
| B-06 🟢 | Apply the locations that match uniquely and skip the ambiguous ones with audit reason `ambiguous_stop`. The message disposition stays `apply`. |
| B-04 🟢 | The **audit log is a separate append-only sink outside `Store`**, not covered by the frame / ignore-purity contracts. kani proves that the kernel *returns* the right reason code; the adapter persists it. |

### Round 4 (2026-12-31)

| Gap | Decision |
|-----|----------|
| Coexistence layout 🟢 | Rust lives in `apps/local-timetable/server-rs` (Cargo workspace: `kernel`, `adapters`, `server`, `detector`, `investigate-ui`, `feed-recorder`). `aws-deploy.yml` gets a `backend: ts\|rust` input. Only **one** backend runs on the box at a time (1 GB RAM), each with its own SQLite file and Kafka consumer group. Switching stops one and starts the other; the incoming one catches up from its own offsets + latest MCA/CFA. |
| Feed recording 🟢 | Tiny standalone Rust **`feed-recorder`** binary is the **first deliverable**, and runs **permanently** (not just for cut-over) to assist future investigations. Own Kafka consumer group; writes raw messages gzipped hourly to S3 plus copies of every CFA/MCA it sees. Does not touch the frozen TS server. Replay gate uses whatever recording has accumulated by cut-over time (no arbitrary 7-day wait). |
| A-06 🟢 | Raw Kafka + CFA/MCA archive in S3 (gzipped, 90-day lifecycle → Glacier/delete). SQLite `applied_updates` keeps 7 days **provided disk space on the 30 GB volume allows** (size/check during schema design; fall back to shorter window if needed); `07` Darwin collector falls back to S3 for older runs. |
| F-03 🟢 | **Fresh schema** designed from `Store` (no migration; separate DB file). Document it in a new **`11-target-schema.md`** (DDL + `Store`↔table projection for the persist check) before kernel coding starts. |
| B-13 🟢 | `BS R` / `BS D` with absent id → **`ignore` + audit** (`missing_revise_target` / `missing_delete_target`), counted as **P1** in the daily audit. Chain keeps flowing. |
| B-08 🟢 | Darwin `schedule` is **self-describing**: on bind miss for any in-scope train (VSTP or not), create a Darwin-only run (`guid = D:{rid}`) in `runOverrides` with full pattern + `ridAliases`, audit reason `darwin_only_run`. If a CIF schedule later appears for `(uid, runDate)`, re-bind live state to it. |

### Round 5 (2026-12-31)

| Gap | Decision |
|-----|----------|
| A-05 🟢 | **Ignore only** — no buffering in the pure kernel; align `09` wording with `05`. Out-of-order creates are logged as `UPS-05` telemetry. |
| B-11 🟢 | `TA` rename re-keys `tiploc_map` **only**; historical `calling_points`/`associations` stay untouched, with an audit note if any active schedule references the old TIPLOC. |
| C-01 🟢 | **Committed static JSON** built from gov.uk `bank-holidays.json` (refreshed annually by script/PR). `X` excludes on E&W bank holidays (Scotland handled by regional flag), `E` includes only E&W BH, `G` includes only Glasgow BH dates list. |
| C-02 🟢 | Gate passenger rail on Train Status `P`/`1` (keep `B`/`5` bus replacements in a separate bucket); Darwin `isPassengerSvc=false` hides the run from passenger boards; store non-passenger records as hidden/ignored rather than dropping silently. |
| C-05 🟢 | **`.MSN` is primary** for TIPLOC↔CRS and station names; `stations.xml` is fallback for missing TIPLOCs; CIF `TI`/`TA`/`TD` updates `tiploc_map` incrementally. |
| D-03 🟢 | Store `platsup` and `cisPlatsup` as **separate booleans**; on passenger `/board` and `/service`, OR them (`platformSuppressed = platsup \|\| cisPlatsup`). |
| D-01 🟢 | **Never display `wet`** on passenger `/board` or `/service` in v1; store in its own column for forensics (`07`) and future operational views only. |

### Round 6 (2026-12-31)

| Gap | Decision |
|-----|----------|
| D-02 🟢 | Store `etmin`, `uncertainty`, `detachFront`, and `conf` in SQLite/`Store` for forensics (`07`) and future UI; no new passenger `/board` wire changes in v1 beyond `delayed`/`etUnknown` → `statusLabel = "delayed"` and `detachFront` if already in KDD-008. |
| E-01 🟢 | Report both **unweighted** (overall across all sampled rows) and **stratified** (per tier: core, rotating, edge windows) SLI-A; official pass/fail uses overall SLI-A on the configured TOC allow-list. |
| E-02 🟢 | Official SLI-A detector tolerance is **±1 min** (`06`). `07`'s comparison preset defaults to **0 min** for strict forensics (user-configurable). `"No report"` maps to `null`/unknown forecast, `"Starts here"` to origin row, post-departure actuals compare at exact ±1 min. |
| E-03 🟢 | Per-run exit codes with precedence: **`3`** (upstream LDBWS outage / `areServicesAvailable=false`) > **`2`** (persistent P0) > **`1`** (P1/SLI breach) > **`0`** (pass). |
| E-04 🟢 | Protect admin endpoints (`08` drift triage + mutating MCA replace) using the existing **Cognito JWT** (`apps/local-timetable/fe/src/cognitoAuth.ts`) with a dedicated `admin` group/role claim; local-only dev mode bypasses auth behind `localhost`. |
| E-05 🟢 | Trigger the daily audit **right after the nightly CFA/MCA load succeeds** (with a `03:30` London fallback deadline marking `late_dtd` if the CFA hasn't arrived yet), plus optional `13:00` peak check. *(Note: a `.CFA` can carry updates for today, tomorrow, or future dates, but live state is keyed by `runDate` and re-bound per B-09, so the current service day running up to `04:00` keeps its live forecasts intact across the rebuild.)* |
| F-05 🟢 | **Always-on persist check** for the affected keys written by each micro-batch (`O(batch size)`). Full-table persist check runs only in CI/replay tests and weekly audit. |

### Round 7 — Final items (2026-12-31)

| Gap | Decision |
|-----|----------|
| A-04 🟢 | Use **`date_runs_from`** (not `run_date`) in `journeys` and CIF identity keys in `11-target-schema.md`; reserve `run_date` strictly for a specific service run's start date. |
| B-10 🟢 | Define `ScheduleRecord`, `ServiceDayRecord`, `LiveStopState`, `RunOverrideState`, and `AssocRecord` precisely (including `CR`, headcode, RSID, `wtt_*`, `delayed`, `etUnknown`, `etmin`, `wet`, and `uncertainty`) in `11-target-schema.md`. |
| B-12 🟢 | Add a dedicated live Darwin association map/slot (`liveAssociations`) to `Store` and `11-target-schema.md`. |
| C-03 🟢 | Multiple overlapping `C` (cancel) rows are **harmless** (not a `CIF-01` conflict); `N` (new STP) stands alone alongside `P`. |
| C-04 🟢 | Validate sequence consistency **per file type** for now (e.g., CFA number increments by 1 each day, with `999→001` rollover) rather than enforcing cross-file-type number sync between MCA and CFA. |
| C-06 🟢 | Add an explicit `Activity` → public call display mapping table to `02-spec-cif-mca-cfa.md` (e.g., `D` set-down only / no dep, `U` pick-up only / no arr, `R` request stop, `N`/`S`/`A`/`X` non-passenger). |
| E-06 🟢 | Weekly drift reads the fresh `.MCA` files arriving in the dedicated S3 bucket **`raildata-ingest-0701`**. |

---

## Next steps before starting the Rust rewrite

1. Update `README.md` and `01`–`09` to reflect all decisions above (Rust + mandatory `kani` traceability matrix, all-TOC ingest, web-UI-only forensics, `feed-recorder` first, GHA `backend: ts|rust` switch, ignore-only stale handling, `wet`/`platsup`/`cisPlatsup`, detector rules, `CIF-01` and per-file-type sequence rules, `Activity` mapping table, `raildata-ingest-0701`).
2. Write **`11-target-schema.md`**: fresh SQLite DDL using `date_runs_from`, precise `Store` record shapes, `liveAssociations`, `dead_letter`, `feed_receipt`, `applied_updates` 7-day disk sizing for the 30 GB volume, and the `Store`↔table projection for the persist check.
3. Build and deploy **`feed-recorder`** first so raw Kafka + MCA/CFA archives start accumulating immediately.

### Amendment — Single RDM `KAFKA_GROUP_ID` (2026-12-31)

Confirmed from `apps/local-timetable/docs/kafka-updates.md` and `docs/kdd/007-aws-deployment.md`: **RDM allows only one `KAFKA_GROUP_ID` per subscription** and rejects any other group ID. This supersedes the Round 4 assumption of separate consumer groups for `feed-recorder`, TS, and Rust.

- **`feed-recorder`** is the sole process connecting to RDM Kafka (never commits offsets to the broker; persists its own local cursor). It tees raw messages to a local rolling spool (`/data/spool/kafka/*.jsonl`, 24–48 h) and hourly `.jsonl.gz` objects in S3.
- **`server-rs`** never connects to RDM Kafka directly — it tails the local spool (with S3 fallback on gaps) and tracks its cursor in SQLite `kafka_offsets`.
- **Coexistence / rollback:** `feed-recorder` and the frozen TS server cannot consume RDM simultaneously. To keep cut-over simple, **switch off the TS server completely once `feed-recorder` is deployed** so recording starts immediately. The TS server remains deployable via the GHA `backend: ts|rust` switch only to restart it if the Rust rewrite is abandoned (stopping `feed-recorder` + `server-rs` first). See [`13-server-architecture.md`](13-server-architecture.md).
