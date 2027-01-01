# 08 — Design: Daily Train-by-Train Data Store Audit

**Purpose:** Run systematic, deterministic checks across **every train, calling point, service day, and applied update** in `timetable.sqlite` once per day (after the nightly MCA/CFA load, plus an optional mid-day check) to catch silent corruption before passengers or LDBWS spot it.

---

## 1. Execution & safety

- Opens SQLite **read-only** (or against a WAL-safe snapshot copy) so it never blocks the HTTP server or Kafka overlay worker.
- Runs **right after the nightly CFA/MCA load succeeds** (with a **03:30 London** fallback deadline that logs `late_dtd` if the CFA hasn't arrived yet) and optionally **13:00 London time** (peak-day live check). Live state keyed by `runDate` is re-bound by `(uid, runDate)`, so the current service day running up to `04:00` London keeps its active forecasts intact across the rebuild.
- Emits `audit-YYYYMMDD.json` and `audit-YYYYMMDD.md` with per-check pass/fail counts, sample offending `service_guid` / `train_uid` keys (capped at 25 per check), and day-over-day trend deltas.

---

## 2. Systematic check catalogue

### 2.1 Referential & schema integrity

| ID | Check | Severity | Fails when |
|----|-------|----------|------------|
| `REF-01` | Orphan `calling_points` | **P0** | Any `calling_points.service_guid` missing from `journeys` |
| `REF-02` | Orphan `service_day` | **P0** | Non-null `service_day.service_guid` missing from `journeys` |
| `REF-03` | Orphan `service_aliases` | **P0** | Any `service_aliases.service_guid` missing from `journeys` |
| `REF-04` | Duplicate `service_guid` / CIF identity | **P0** | Violates unique `(train_uid, date_runs_from, stp_indicator)` |
| `REF-05` | Missing CRS on passenger call | **P1** | `activity IN ('origin','call','destination')` and `crs IS NULL` |
| `REF-06` | `planned_platform` coverage | **P2** | Percentage of calls with `planned_platform` drops sharply day-over-day |

### 2.2 CIF & plan-layer invariants

| ID | Check | Severity | Fails when |
|----|-------|----------|------------|
| `CIF-01` | STP overlap conflict | **P0** | More than one `P` or more than one `O` covers the same `(train_uid, calendar_date)` *(multiple overlapping `C` rows are harmless; `N` stands alone)* |
| `CIF-02` | `AA`-polluted TIPLOC map | **P0** | Any `tiploc` or `crs` value inserted from an `AA` record (until bug D-06 is fixed) |
| `CIF-03` | Valid `days_run` mask | **P1** | `days_run` does not match `/^[01]{7}$/` or is `0000000` |
| `CIF-04` | Date range sanity | **P1** | `run_date > date_runs_to` or malformed `YYMMDD` |
| `CIF-05` | Monotonic stop `seq` | **P0** | Duplicate or non-increasing `seq` within a `service_guid` |
| `CIF-06` | Valid `HHMM` times | **P1** | Any non-null `public_*` or `forecast_*` outside `0000`–`2359` |
| `CIF-07` | Bank Holiday mismatch | **P1** | On a UK bank holiday, a schedule flagged `X` is active or `E` is missing |
| `CIF-08` | `feed_receipt` chain | **P0** | CFA `last_file_ref` ≠ prior applied `current_file_ref` or sequence gap |

### 2.3 Temporal & calling-pattern invariants

| ID | Check | Severity | Fails when |
|----|-------|----------|------------|
| `TMP-01` | Origin / destination shape | **P0** | `seq = 0` has `public_arr` or lacks `public_dep`; final stop has `public_dep` or lacks `public_arr` |
| `TMP-02` | Intermediate `0000` leak | **P1** | Intermediate stop has raw `0000` (should be `NULL` per KDD-008 BR1.1/1.2) |
| `TMP-03` | Physical time monotonicity | **P1** | `withPhysicalTimes()` detects > 1 midnight wrap (likely bad stop order or bogus time) |
| `TMP-04` | Dwell sanity | **P2** | `public_dep < public_arr` by > 0 min without crossing midnight (or dwell > 90 min) |
| `TMP-05` | Duplicate TIPLOC calls | **P2** | Lists all journeys calling at the same TIPLOC ≥ 2 times (regression watch for D-03 double-call matching!) |
| `TMP-06` | Single-stop or empty journey | **P0** | Fewer than 2 passenger stops on a journey |

### 2.4 Live overlay & run-date invariants

| ID | Check | Severity | Fails when |
|----|-------|----------|------------|
| `LIV-01` | Null `update_run_date` | **P1** | Any `applied_updates` row with `update_run_date IS NULL` (counts & samples) |
| `LIV-02` | Cross-run-date bleed | **P0** | `calling_points.live_run_date` points to a date with no `service_day` row for that `service_guid` |
| `LIV-03` | Shared `journeys.status` mutation | **P0** | Any `journeys.status = 'deactivated'` (must live per run date, never on shared `journeys`) |
| `LIV-04` | Booked-time immutability | **P0** | Hash of `(service_guid, seq, public_arr, public_dep)` changed since last MCA/CFA plan snapshot without a plan update |
| `LIV-05` | Stale `atRemoved` / stuck actual | **P1** | `applied_updates` shows `atRemoved=true` for a stop whose stored `forecast_*` still holds the retracted time |
| `LIV-06` | `rid` multi-binding | **P1** | One `rid` aliased to > 1 `service_guid` or one `(service_guid, run_date)` mapped to > 1 active `rid` unexpectedly |
| `LIV-07` | Kafka offset monotonicity | **P0** | `kafka_offsets.next_offset` regressed vs prior day's audit |
| `LIV-08` | Unhandled Push Port types | **P2** | Count of unknown / ignored message types logged in last 24 h |

### 2.5 Volume & anomaly checks

| ID | Check | Severity | Fails when |
|----|-------|----------|------------|
| `VOL-01` | Active trains today | **P1** | Today's `service_day` count differs by > ±10% vs same weekday last week |
| `VOL-02` | Calling points total | **P1** | Differs by > ±10% vs prior full MCA load |
| `VOL-03` | Live coverage % | **P2** | % of activated today-runs receiving ≥ 1 `TS` update drops below expected threshold (e.g. < 90%) |

### 2.6 Upstream feed quality & anomaly telemetry

Because RSPS5046, Push Port Issue 27, and RSPS5053 publish **no formal SLAs or accuracy guarantees** (only best-effort delivery windows and explicit disclaimers), track upstream timing and consistency separately from our own ingest defects. These checks emit **telemetry warnings** (never falsely failing P0/P1 model correctness).

| ID | Metric / Signal | Source fields | What it detects |
|----|-----------------|---------------|-----------------|
| `UPS-01` | Platform set/changed after departure | `plat`, `platsrc`, `conf`, `dep/@at` | Late CIS/platform feed or post-hoc correction after the train already departed |
| `UPS-02` | Actual reporting lag (p50/p95/p99) | `Pport/@ts − (arr/dep/pass @at)` + `@src`/`@atClass` | Separates real-time TD reports from delayed manual/TRUST backfills |
| `UPS-03` | Ingest processing lag (p50/p95/p99) | `applied_updates.applied_at − Pport/@ts` | Separates **our** consumer/SQLite lag from upstream Darwin lag |
| `UPS-04` | Retroactive actual retractions | `arr/dep/pass @atRemoved="true"` | Rate of upstream misreports later withdrawn |
| `UPS-05` | Orphan `deactivated` | `deactivated/@rid` with no prior `schedule`/`TS` or unscheduled `(uid, ssd)` | Upstream cleanup of an unseen service (or a missed VSTP/CFA `N` — cross-check!) |
| `UPS-06` | Post-deactivation updates | Any `TS` or `schedule` arriving after `deactivated` for the same `rid` | Violates expected `rid` lifecycle termination |
| `UPS-07` | Impossible stop progression | Actual at stop `i+1` earlier than stop `i`, or `dep/@at < arr/@at` (excluding midnight wrap / `rdelay`) | Out-of-order TD berth stepping or erroneous manual report |
| `UPS-08` | Tracking & feed-health events | `trackingID`, `alarm/set` (`tdAreaFail`, `tdFeedFail`, `tyrellFeedFail`) | TD berth headcode mismatch rate and feed outage windows |
| `UPS-09` | DTD delivery adherence | `HD` `extract_date`/`extract_time` vs receipt time; empty `HD`+`ZZ` CFAs | Empirically measures DTD's adherence to its 22:30–01:00 / 16:00 window |

---

## 3. Output & triage runbook

Each run produces a summary table:

```text
Audit Date: 2026-12-30  |  Store: timetable.sqlite  |  Journeys: 14,820  |  Service Days (today): 1,512
P0 failures: 0  |  P1 failures: 2 (CIF-01: 1, LIV-01: 1)  |  P2 warnings: 3
```

- **Exit `0`:** zero P0 and zero P1 failures.
- **Exit `1`:** one or more P1 failures (triage within 24 h; capture with `investigate-journey`).
- **Exit `2`:** one or more P0 failures (blocks release / triggers reload or hotfix).

---

## 4. Weekly MCA drift detection

Because a base `.MCA` plus a chain of daily `.CFA` updates is **logically equivalent** to the next day's `.MCA`, run a weekly reconciliation job to catch silent `.CFA` / parser drift before it compounds.

### 4.1 Execution & comparison rules

- **Cadence:** Weekly (off the hot path, e.g. Sunday after the nightly load and daily audit).
- **Source:** Reads fresh `.MCA` files arriving in the dedicated S3 bucket **`raildata-ingest-0701`**.
- **Method:** Shadow-parse the latest `.MCA` and diff its **logical state** against the current SQLite plan layer (do **not** compare raw line order or header bytes).
- **Keys compared:**
  - Schedules: CIF identity `(train_uid, date_runs_from, stp_indicator)` plus calling-point sequence.
  - Reference map: `tiploc` in `tiploc_map`.
  - Associations: `AA` key (base UID, assoc UID, dates, days, location, suffix, STP).
- **Ignore expected diffs:** `HD` metadata / file references, `.REJ` pre-validation rejects, and expired schedules outside the active extract window.
- **Categorised report:** Emit `drift-YYYYMMDD.json` grouping differences into `missing_in_store`, `extra_in_store`, `field_mismatch`, `tiploc_diff`, and `assoc_diff` with totals and sample records (capped per category).
- **No silent auto-heal:** Drift **raises an alert for inspection** rather than automatically overwriting the store. Keep the `.CFA` sequence-gap **`refuse`** gate in place as the primary defence.

---

## 5. Admin web page (drift inspection & actions)

To make deciding **"our bug vs. poor source data"** fast and auditable, expose a dedicated admin-only page.

- **Access control:** Protected by the existing **Cognito JWT** (`apps/local-timetable/fe/src/cognitoAuth.ts`) requiring a dedicated `admin` group/role claim (local-only dev mode bypasses auth behind `localhost`). Read-only views for auditors can be separated from mutating actions.
- **Top summary strip:**
  - Report date, store snapshot vs. MCA `current_file_ref`, last applied `.CFA` `current_file_ref`, overall status (`Clean` / `Drift detected` / `Acknowledged`).
  - Category counts (`missing_in_store`, `extra_in_store`, `field_mismatch`, `tiploc_diff`, `assoc_diff`) and delta vs. the prior week's report.
- **Fast triage view:**
  - Filter by category, `train_uid`, `TIPLOC`/`CRS`, `toc`, or `stp_indicator`.
  - Click any row for a **side-by-side diff** (Store value vs. MCA value) with changed fields highlighted and a link to `investigate-journey` / recent `feed_receipt` history.
- **Decision & action bar (all actions audited: actor, timestamp, report ID, note):**
  - **Replace plan layer with MCA:** Confirmed action that loads the inspected `.MCA` into the **plan layer only** while preserving active `rid` / live overlay state.
  - **Acknowledge as source quirk:** Marks the specific diff/category as a known upstream quirk so it doesn't re-alert unchanged next week (re-opens automatically if counts grow or new keys appear).
  - **Flag as ingest bug:** Tags the report with a note/issue link and keeps the alert open for engineering follow-up without wiping evidence.
  - **Download raw report:** Exports `drift-YYYYMMDD.json` for offline debugging or regression tests.
