# 01 — Accuracy Analysis: Reaching > 99.9%

**Status:** Draft for human review (Release 0.7.8 Phase 1)  
**Target:** **> 99.9%** agreement between `uk-rail-tracker` (`/board`, `/service`) and National Rail OpenLDBWS (`GetArrDepBoardWithDetails`, `GetServiceDetails`).

---

## 1. Defining "> 99.9% accurate" (SLI & error budget)

"99.9% accurate" needs a measurable denominator and strict failure classes. Track **two complementary SLIs**:

| SLI | Unit | Exact pass condition | Error budget (`0.1%`) |
|-----|------|----------------------|-----------------------|
| **SLI-A (Primary — passenger-facing)** | One `(station_crs, service_instance, call_index)` row on a board snapshot | Present in both local `/board` and LDBWS; `cancelled` matches; `statusLabel` class matches; `public_arr`/`public_dep` exact; `forecast` within ±1 min (excluding in-flight 30 s race); `platform` & `platformSuppressed` exact | ≤ 1 bad row per 1,000 observed rows |
| **SLI-B (Structural — service-day)** | One `(train_uid, calendar_date)` run in configured TOC allow-list (LM first) | Exists iff LDBWS/Darwin activates or publishes it; complete ordered passenger calling pattern (no phantom/missing stops); correct origin/dest CRS; valid `rid` bind | ≤ 1 bad run per 1,000 runs (~1–2 bad runs per day across ~1,500 LM runs) |

### What counts as a failure vs expected tolerance

| Category | Counts against 99.9%? | Notes |
|----------|------------------------|-------|
| Phantom train (shown locally, not in LDBWS/Darwin) | **Yes (P0)** | Usually stale STP, missing CFA `D`, missing Bank Holiday rule, or uncancelled run |
| Missing train (in LDBWS/Darwin, missing locally) | **Yes (P0)** | Usually VSTP (`STP=N`), missing CFA `N`, Darwin `schedule` bind miss, or `AA` noise |
| Wrong cancellation / deactivation state | **Yes (P0)** | Part-cancellation vs full cancellation, `cancelReason`, `deactivated` |
| Wrong scheduled public time (`public_arr`/`public_dep`) | **Yes (P1)** | Usually missing CFA `R`, Darwin `schedule` re-time ignored, or `0000`/WTT fallback bug |
| Wrong platform or suppressed platform shown | **Yes (P1)** | `planned_platform` missing from CIF, `cisPlatsup`/`platsup` mismatch, double-call collision |
| Forecast drift > ±1 min after 30 s settle window | **Yes (P1)** | Missing `TS` update, `atRemoved` ignored, `wet` leaked as `et`, double-call overwrite |
| Calling pattern mismatch (missing/extra/re-ordered stop) | **Yes (P1)** | Activity code (`D`/`U`/`N`/`S`) ignored, Darwin `schedule` reroute ignored, `JJ`/`VV` split/join |
| Train length / delay reason mismatch | **No (P2 tracked)** | Track separately until core timing/existence >99.9% |
| In-flight propagation lag (< 30 s) | **No** | Kafka vs LDBWS snapshot timing skew; detector retries once after 30 s |

> **Reality check:** Today, a single missing `.CFA` day or a single unhandled Darwin `schedule` re-time/VSTP/part-cancellation can easily cause **0.5%–3%** discrepancy on a disrupted day. Reaching **>99.9%** requires eliminating systematic model gaps first — not tweaking heuristics.

> **Upstream SLA note:** None of the authoritative specs (`RSPS5046`, `P75301004 Issue 27`, `RSPS5053`) publish a formal uptime/latency SLA or accuracy percentage — `RSPS5046` §7.3.1 explicitly disclaims guaranteeing its 22:30–01:00 delivery window, and `P75301004` makes no guarantee that schedule locations form a valid physical route. The **> 99.9%** target here is therefore **our own fidelity target vs OpenLDBWS**. To avoid conflating upstream noise with our bugs, track three separate numbers (see [`08-daily-store-audit.md`](08-daily-store-audit.md) §2.6):
> 1. **Our ingest/model fidelity** — local `/board` & `/service` vs OpenLDBWS (**> 99.9%** target).
> 2. **Upstream latency** — p50/p95/p99 of `Pport/@ts − @at` vs `applied_at − Pport/@ts`.
> 3. **Upstream anomaly rate** — daily counts of `@atRemoved`, platform-after-departure, orphan `deactivated`, and `alarm` events.

---

## 2. Concrete defects & gaps in the current codebase

Every item below was verified directly in the current `apps/local-timetable/server/src/` code.

| ID | Severity | Location | What the code does today | Impact on accuracy |
|----|----------|----------|--------------------------|--------------------|
| **D-01** | **P0** | `mcaLoadSteps.ts`, `sqliteReplacer.ts` | No `.CFA` (`U`) incremental apply. Full `.MCA` replace unlinks and recreates SQLite, wiping `service_aliases`, `applied_updates`, and live forecasts. | Same-day and next-day timetable changes (`N`/`R`/`D`) never land until a full MCA reload; overnight reloads drop active `rid`s and live state. |
| **D-02** | **P0** | `overlayWriter.ts`, `pushPort.ts` | Darwin `schedule` only reads `can`. Re-times, added/removed/re-ordered stops (`OR`/`IP`/`DT`/`PP`), `isPassengerSvc`, `isActive`, `deleted`, `divertedVia`, `CancelReason`, and VSTP (`STP=N`) inserts are ignored or bind-miss. | Any short-notice timetable change, emergency termination, diversion, part-cancellation, or extra train diverges from LDBWS immediately. |
| **D-03** | **P0** | `overlayWriter.ts` (`applyTs`) | Updates `calling_points` matching `WHERE service_guid = ? AND tiploc = ?` only. | On circular routes or double calls (same TIPLOC twice), a `TS` update hits the wrong row or overwrites both with the same time/platform. |
| **D-04** | **P0** | `pushPort.ts`, `overlayWriter.ts` | `TS` ignores `atRemoved`, `etUnknown`, `delayed`, `etmin`, `src`/`srcInst`, `atClass`, `pass`, `LateReason`, `detachFront`, and `uncertainty`. | Retracted actuals stay stuck as "arrived"; delayed-indefinitely trains show stale forecasts or "on time"; pass-through times aren't tracked. |
| **D-05** | **P1** | `pushPort.ts` (`forecastFromNode`) | Forecast precedence is `at` → `et` → `wet`. | Operational working estimate (`wet`) leaks onto public boards when `at` and `et` are absent, diverging from LDBWS public `etd`/`eta`. |
| **D-06** | **P1** | `mcaLoadSteps.ts` line 15 | `TIPLOC_CODES = new Set(["TI", "TA", "AA"])` routes Association (`AA`) rows through `parseTiplocCrs(line)`. | On `AA` records, cols 54–56 are unused filler (or non-CRS bytes), polluting the `tipCrs` lookup map with garbage entries. |
| **D-07** | **P1** | `cif.ts` | `BS` `Transaction Type`, `Bank Holiday Running` (`X`/`E`/`G`), `Train Status`, `Train Category`, `Train Identity` (headcode) are dropped. `CR` (Changes En Route) is skipped. | Bank Holiday trains run when they shouldn't (or vanish when they should); non-passenger statuses aren't gated; headcode/category changes mid-route are lost. |
| **D-08** | **P1** | `cif.ts`, `sqliteReplacer.ts` | `LO`/`LI`/`LT` `Platform` (cols 20–22 / 34–36 / 20–22) is never parsed; `calling_points.planned_platform` stays `NULL`. | Scheduled platform is missing whenever Darwin `TS` hasn't sent a platform update yet (future trains & quiet stations). |
| **D-09** | **P1** | `cif.ts` (`appendIntermediate`) | `Activity` codes (e.g. `D ` set-down only, `U ` pick-up only, `N `/`S ` non-passenger, `R ` request stop, `-D`/`-U`/`-T` attach/detach) are ignored. `publicTime` falls back to WTT when public time is blank. | Non-passenger stops or operational dwell times can leak as public calls; pick-up/set-down semantics don't match LDBWS boards (e.g. `D` stops shouldn't show as departures). |
| **D-10** | **P1** | `serviceDays.ts` (`pickWinner`) | Bank Holiday masks aren't checked. Overlapping `O` or overlapping `P` rows silently pick lexicographically smallest `serviceGuid` with no conflict flag. | Silent nondeterministic schedule selection on malformed/ambiguous STP windows and bank holidays. |
| **D-11** | **P1** | `mcaLoadSteps.ts`, `pushPort.ts`, `overlayWriter.ts` | CIF `AA` and Push Port `association` (`JJ` join, `VV` divide, `NP`/`LK`) are completely ignored. | Split/join portions appear disconnected or show wrong destination/calling points compared to LDBWS `detachFront` / combined calling points. |
| **D-12** | **P2** | `overlayWriter.ts` (`applySchedule`) | `service_day.cancelled` is a single boolean for the whole run — no per-location `can` (part-cancellation). | Part-cancelled trains show either fully running or fully cancelled instead of cancelled at specific stops (unlike LDBWS `isCancelled` per calling point). |
| **D-13** | **P2** | `pushPort.ts` | `scheduleFormations`, `formationLoading`, `serviceLoading`, `OW`, `stationInformation`, `trainAlert`, `trainOrder`, `trackingID`, `alarm` are ignored (offset advances). | No coach formation/loading, station messages, or alarm visibility (needed for full spec coverage even if disposition is `ignore` for v1). |
| **D-14** | **P2** | `sqliteSchema.ts`, `boardPipeline.ts` | No `feed_receipt` table enforcing CFA `last_file_reference` chaining or sequence-gap detection. | A missed CFA or out-of-order replay silently corrupts the plan layer. |

---

## 3. Root-cause Pareto (where the >99.9% gap actually lives)

Estimated share of real-world discrepancies against LDBWS on a typical UK operating week (prioritized by **impact per unit of engineering effort**):

```mermaid
flowchart LR
    A["1. CFA + Darwin schedule\n(D-01, D-02, D-12)\n~40-50% of errors"] --> B["2. TS semantics & disambig\n(D-03, D-04, D-05)\n~25-30% of errors"]
    B --> C["3. CIF parsing fidelity\n(D-06, D-07, D-08, D-09, D-10)\n~15-20% of errors"]
    C --> D["4. Associations & audit\n(D-11, D-14)\n~5% of errors"]
```

1. **Plan freshness & Darwin schedule mutations (~40–50%)**: Without `.CFA` incremental apply and Darwin `schedule` updates (re-times, VSTP, part-cancellations, diversions, deletions), disrupted days blow past the `0.1%` budget instantly.
2. **`TS` forecast & stop-matching semantics (~25–30%)**: Fixing `wet` leakage, handling `atRemoved`/`etUnknown`/`delayed`, and matching `(service_guid, tiploc, wta/wtd/wtp/pta/ptd)` instead of bare `tiploc`.
3. **CIF fidelity (~15–20%)**: Fixing the `AA` bug, reading `planned_platform`, handling `Activity` codes (`D`, `U`, `N`, `S`, `R`), and enforcing Bank Holiday masks + STP conflict checks.
4. **Associations (`JJ`/`VV`) & sequence integrity (~5%)**: Handling joins/divides and enforcing `feed_receipt` chain integrity.

---

## 4. Target architecture (aligned with Release 0.7.8)

**Implementation decision:** Commit to **Rust** in `apps/local-timetable/server-rs` (Cargo workspace: `kernel`, `adapters`, `server`, `detector`, `investigate-ui`, `feed-recorder`) for the Release 0.7.8 data-accuracy kernel, **all-TOC** MCA/CFA ingest, full HTTP server port (`/board`, `/service`, `/service/alternatives`, `/network`, `/network-map`, `/load`, `/pair`, `/sim/*` — wire-compatible with KDD-008), daily store audit, and web-UI investigation backend. Keep the EC2 instance constant at **`t4g.micro` (1 GB RAM, arm64)** while expanding `root_volume_gb` to **`30 GB`** (`apps/local-timetable/deploy/aws/terraform/variables.tf`). The existing TypeScript server stays deployable alongside Rust; `aws-deploy.yml` switches via `backend: ts|rust` (only one backend runs at a time).

Why Rust fits this box and the all-TOC jump (**~28×–34×** over LM: 525k `BS` schedules, 7.9M stops, 10–13M `service_day` rows measured in `RJTTF021MCA-20261115.txt`):
- **Fits `t4g.micro` (1 GB RAM):** ~30–100 MB RSS with zero GC pauses leaves the rest of RAM for SQLite's page cache.
- **Closed alphabets & newtypes:** Exhaustive `enum`/`match` for CIF codes, STP indicators, Push Port v19 message types, and `apply | ignore | refuse` dispositions; distinct newtypes (`TrainUid`, `Rid`, `Tiploc`, `Crs`, `RunDate`, `PublicHhmm`, `WttTime`).
- **Formal verification:** Pure `no_std + alloc` kernel generic over `Store`, verified with **mandatory `kani` harnesses** (auditable CI traceability matrix) and `proptest`.
- **All-TOC disk hygiene:** Raw Darwin Kafka + MCA/CFA archived permanently in S3 (gzipped, 90-day lifecycle → Glacier/delete) by `feed-recorder`. SQLite `applied_updates.payload_json` retains 7 days where space allows on the 30 GB volume (sized in [`11-target-schema.md`](11-target-schema.md)).

The core shift in Release 0.7.8 is turning ad-hoc SQLite writer logic into a **closed, formally verified, pure transform kernel**:

```text
  Feed Adapter (CIF line / Push Port JSON)
        │  decodes bytes → typed Update union (outside proof)
        │  decode error / refuse on Kafka → dead_letter table + alarm
        ▼
  ┌─────────────────────────────────────────┐
  │  Pure Rust Kernel: apply(store, update) │  ← mandatory kani harnesses
  │    - no_std + alloc, Store trait        │     + proptest + rule-ID matrix
  │    - closed alphabet & rule IDs         │
  │    - apply | ignore | refuse            │
  └─────────────────────────────────────────┘
        │  returns (NextStore | Refuse, audit_reasons)
        ▼
  SQLite Persist Adapter + Affected-Key Persist Check (always on)
        │  asserts DB projection === NextStore slice (O(batch size))
        ▼
  Continuous Verification
    ├── Daily train-by-train audit + weekly drift (08-daily-store-audit.md)
    ├── Live accuracy detector vs LDBWS (06-accuracy-detector.md)
    └── Side-by-side investigation web UI (07-investigation-tooling.md)
```

---

## 5. Phased roadmap to > 99.9%

*(Decision: skip TS defect fixes in old Phase C and go straight to Rust; build and deploy `feed-recorder` first.)*

| Phase | Deliverable | Exit criterion |
|-------|-------------|----------------|
| **A — Human spec & schema** | `docs/data-accuracy/README.md`, `01`–`11` | Decisions closed in [`10-impl-notes.md`](10-impl-notes.md); DDL locked in [`11-target-schema.md`](11-target-schema.md) |
| **B — Feed recorder (first)** | Standalone Rust `feed-recorder` binary (permanent) | Streaming raw Kafka + MCA/CFA copies gzipped hourly to S3 |
| **C — Rust kernel & full server** | `server-rs` workspace (`kernel`, `adapters`, `server`) + GHA `backend: ts\|rust` switch | All `kani` harnesses + traceability matrix green; `proptest` green; `contract/board/cases` green; offline replay gate over accumulated `feed-recorder` archive shows 0 dead letters, 0 panics, and passing persist checks |
| **D — Measure & verify** | Live accuracy detector (`06`), daily store audit + weekly drift admin UI (`08`), investigation web UI (`07`) | Baseline accuracy measured across configured TOC allow-list (LM first); top discrepancies triaged into regression fixtures |
| **E — Completeness & SLA** | Bank Holidays (`D-07`, `D-10`), `Activity` codes (`D-09`), `JJ`/`VV` associations (`D-11`) | 30-day rolling **SLI-A ≥ 99.9%** and **SLI-B ≥ 99.9%**, zero open P0 defects |
