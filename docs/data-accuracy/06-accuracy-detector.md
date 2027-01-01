# 06 — Design: Live Accuracy Detector (Local `/board` vs OpenLDBWS)

**Purpose:** Continuously compare `uk-rail-tracker`'s generated station boards (`GET /board`, `GET /service`) against direct OpenLDBWS `GetArrDepBoardWithDetails` (and `GetServiceDetails`) calls, classify every discrepancy, and track rolling **SLI-A** accuracy against the **> 99.9%** target.

---

## 1. Architecture

```mermaid
flowchart LR
    Sched["Sampler (cron / timer)\nstation list + windows"] --> Local["Local Server\nGET /board & /service"]
    Sched --> LDB["OpenLDBWS\nGetArrDepBoardWithDetails\nGetServiceDetails"]
    Local --> Align["Aligner\n(origin, dest, std/sta, crs, callIndex)"]
    LDB --> Align
    Align --> Diff["Field Comparator\n+ 30 s skew retry"]
    Diff --> Report["JSON + MD Report\n& SLI metrics"]
```

- **Read-only consumer:** Never modifies SQLite or Kafka offsets.
- **Quota safety:** RDM free tier allows **5M requests / 4-week period**. Sampling 10 stations every 5 minutes = ~80k requests/period (< 2% of quota).
- **Credentials:** Reads `DARWIN_LDB_API_KEY` and `DARWIN_LDB_SERVICE_DETAILS_API_KEY` from environment only (never logged).

---

## 2. Sampling strategy

| Tier | Stations | Cadence | Window | Purpose |
|------|----------|---------|--------|---------|
| Core commute | `MKC`, `EUS`, `BHM`, `APS`, `BHI` | Every 5 min (05:00–00:30 London) | `timeOffset=0`, `timeWindow=120`, `numRows=10` | High-density regression catch |
| Rotating network | Random 5 LM-served stations | Every 15 min | Same | Catch non-commute quirks (single-track branches, circular calls) |
| Edge windows | `EUS`, `BHM`, `MKC` | 23:45–00:30 & 03:30–04:30 London | `timeWindow=60` | Midnight wrap, `BOARD_CUTOVER`, overnight reloads |
| Deep check | Top 3 discrepant rows + 1 random match | On demand / hourly | `GetServiceDetails` vs `GET /service` | Full previous/subsequent calling-point diff |

Filter LDBWS `trainServices` by `operatorCode` matching the server's TOC scope (currently `LM` / `LN` — verify RDM operator code mapping in config). Ignore `busServices` and `ferryServices` in rail-only SLI-A.

---

## 3. Service alignment (join strategy)

Public OpenLDBWS omits `train_uid` and `rid`. Align rows deterministically in three passes:

1. **Exact pass:** Match `originCrs`, `destCrs`, normalized `std` (or `sta` for arrivals), and `rsid` (when both present).
2. **Schedule pass:** Match `originCrs`, `destCrs`, normalized `std`/`sta`, and `callIndex`.
3. **Diversion/part-cancel pass:** Match `currentOrigins` / `currentDestinations` or longest shared calling-point suffix/prefix with same `std`/`sta` within ±0 min.

Unmatched LDBWS row → `MISSING_SERVICE`.  
Unmatched local row → `PHANTOM_SERVICE`.

---

## 4. Field comparison rules & tolerances

| Field pair (Local vs LDBWS) | Rule | Skew retry? | Severity if mismatch |
|-----------------------------|------|-------------|----------------------|
| Row presence | Must exist in both | Yes (30 s) | **P0** |
| `cancelled` vs `isCancelled` | Exact bool | Yes (30 s) | **P0** |
| `deactivated` vs dropped | Flag if deactivated locally while active on LDBWS | Yes (30 s) | **P0** |
| `publicDep`/`publicArr` vs `std`/`sta` | Exact `HHMM` | No | **P1** |
| `forecastDep`/`forecastArr` vs `etd`/`eta`/`at` | `±1 min`; `"On time"` = scheduled; `"Delayed"` = `delayed`/`etUnknown`; `"No report"` = `null`/unknown; `"Starts here"` = origin row; post-departure actuals `±1 min` | Yes (30 s) | **P1** |
| `platform` (when `platformAvailable=true`) | Exact string; suppressed = omitted/null | Yes (30 s) | **P1** |
| Calling points (`subsequentCallingPoints`) | Same ordered CRS list & stop-level `isCancelled` | Yes (30 s) | **P1** |
| `statusLabel` | Bucket match (`cancelled` / `delayed` / `on time`) | Yes (30 s) | **P1** |
| `trainLength` vs `length` | Exact int when both non-null | No | **P2** |
| `delayReason` / `cancelReason` | Code match (when reason lookup loaded) | No | **P2** |

**30-second skew retry:** Any P0/P1 mismatch triggers one re-fetch of both endpoints 30 s later. Only mismatches that **persist** after retry count against SLI-A and enter the report.

---

## 5. Discrepancy taxonomy & output format

Discrepancy codes:
`MISSING_SERVICE`, `PHANTOM_SERVICE`, `CANCEL_MISMATCH`, `DEACTIVATION_DIFF`, `TIME_DRIFT_SCHEDULED`, `TIME_DRIFT_FORECAST`, `PLATFORM_MISMATCH`, `PLATFORM_SUPPRESS_MISMATCH`, `STATUS_MISMATCH`, `CALLING_PATTERN_DIFF`, `LENGTH_MISMATCH`, `DELAY_REASON_DIFF`.

Each run writes:
1. `detector-YYYYMMDD-HHMM.json` — machine-readable summary (`totals`, `sli_a_pct` both **unweighted overall** and **stratified per tier**, `discrepancies[]` with raw local & LDBWS snapshots attached for forensics).
2. `detector-YYYYMMDD-HHMM.md` — concise human summary: rolling 24 h / 7 d SLI-A (official pass/fail uses unweighted overall SLI-A on the configured TOC allow-list), top discrepancy codes, and clickable links to the investigation web UI ([`07-investigation-tooling.md`](07-investigation-tooling.md)) for every P0/P1 hit.

Per-run exit codes (precedence **`3 > 2 > 1 > 0`**): `3` (upstream LDBWS unavailable / `areServicesAvailable=false`), `2` (any persistent P0), `1` (P1 breaches budget or SLI-A < 99.9%), `0` (SLI-A ≥ 99.9% and 0 P0).
