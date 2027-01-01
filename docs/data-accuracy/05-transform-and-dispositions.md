# 05 — Closed Transform Spec: `apply(store, update)`

**Status:** Approved human spec for Release 0.7.8 (decisions locked in [`10-impl-notes.md`](10-impl-notes.md); target DDL and record shapes in [`11-target-schema.md`](11-target-schema.md)).  
**Purpose:** Define the **pure** state transition `apply(store, update) -> (NextStore | Refuse, AuditEvents[])`. The implementation language is **Rust** (`no_std + alloc`, generic over a `Store` trait, `BTreeMap`/fixed-capacity collections in harnesses, no I/O, no floats, no `HashMap` randomness) on `t4g.micro` arm64. **Mandatory `kani` harnesses** + `proptest` prove every rule ID (`T-CIF-nn`, `T-DAR-nn`, `INV-nn`) and emit a CI compliance traceability matrix.

---

## 1. Abstract `Store` shape

Precise field definitions for every record live in [`11-target-schema.md`](11-target-schema.md). Summary shape:

```ts
type Store = {
  // Reference layer (.MSN primary, stations.xml fallback, TI/TA/TD incremental)
  tiplocCrs: Map<string, string | null>;

  // Plan layer (written by CIF MCA/CFA only — never mutated by Darwin TS)
  schedules: Map<CifIdentityKey, ScheduleRecord>;      // key: `${uid}_${dateRunsFrom}_${stp}`
  associations: Map<AssocIdentityKey, AssocRecord>;    // key: `${baseUid}_${assocUid}_${dateFrom}_${stp}_${tiploc}`
  serviceDays: Map<ServiceDayKey, ServiceDayRecord>;   // key: `${uid}_${calendarDate}`

  // Live layer (written by Darwin Push Port only — keyed by run date YYMMDD)
  ridAliases: Map<string, { serviceGuid: string; runDate: string }>;
  liveStops: Map<LiveStopKey, LiveStopState>;          // key: `${serviceGuid}|${runDate}|${stopKey}`
  // where stopKey = `${tiploc}|${locSuffix}|${wta|wtd|wtp}` (circular-times identity; seq is display order only)
  runOverrides: Map<RunOverrideKey, RunOverrideState>; // key: `${serviceGuid}|${runDate}` (cancel, deactivated, deleted, darwin stops, run-level lastTs)
  liveAssociations: Map<LiveAssocKey, LiveAssocRecord>;// Darwin JJ/VV overrides keyed by `${mainRid}|${assocRid}|${tiploc}|${runDate}`

  // Feed cursors (advanced on apply & ignore; unchanged on refuse)
  feedReceipt: {
    lastCfaRef: string | null;
    lastCfaSeq: string | null;
    lastMcaSeq: string | null;
  };
  kafkaOffsets: Map<PartitionKey, number>;             // key: `${topic}:${partition}`
};
```

> **Audit sink (outside `Store`):** Audit records and reason codes (e.g. `stale_ts`, `bind_miss_d0`, `missing_run_date_d4`, `missing_revise_target`, `missing_delete_target`, `ambiguous_stop`, `darwin_only_run`, `orphaned_live`) are emitted by `apply` as a separate append-only sink outside `Store`. They are **not** subject to frame / ignore-purity contracts; `kani` proves the kernel returns the right reason code, and the adapter persists it.

---

## 2. Dispositions & atomicity units

| Disposition | Schedule / live fields | Cursor (`feedReceipt` / `kafkaOffsets`) |
|-------------|------------------------|-----------------------------------------|
| `apply` | Updated exactly per rule table below; **frame fields strictly unchanged** | Advances |
| `ignore` | **All** schedule & live fields unchanged (`next === prev`); audit reason emitted outside `Store` | Advances |
| `refuse` | **Entire store unchanged** (`next === prev`) | CIF: rolls back whole file & cursor unchanged. Kafka: writes raw message to `dead_letter` + alarm & advances offset |

- **CIF atomicity:** One `.MCA`/`.CFA` file is **one transaction**. Any `refuse` rolls back the entire file; per-record dispositions govern changes inside the transaction.
- **Darwin atomicity:** One Kafka message (`Pport`) is **one transaction**. Each child gets its own disposition and children apply in order inside one SQLite transaction. Decode failures or kernel `refuse` send the raw message to `dead_letter` + raise an alarm, and the offset advances so the consumer never stalls.

---

## 3. Start-state class predicates

Instead of a cartesian explosion of rows, partition every update by these predicates:

### CIF predicates
- `C0`: `last_file_ref` matches `store.feedReceipt.lastCfaRef` (for `U` / CFA) or update is full extract (`F` / MCA).
- `C1`: `CifIdentity` absent from `store.schedules`.
- `C2`: `CifIdentity` present in `store.schedules` with no active `liveStops` for affected run dates.
- `C3`: `CifIdentity` present in `store.schedules` **and** active `liveStops` exist for an overlapping `runDate`.
- `C4`: `STP` is one of `P`, `O`, `C`, `N`.
- `C5`: Bank Holiday / overlap conflict detected on `serviceDays`.

### Darwin Push Port predicates
- `D0`: Bind **miss** (`rid` not in `ridAliases` AND `(uid, ssd)` not in `serviceDays`).
- `D1`: Bind **hit**; `liveStops` for `(serviceGuid, runDate)` absent (first update for this run date).
- `D2`: Bind **hit**; `liveStops` exist for the **same** `runDate`.
- `D3`: Bind **hit**; `liveStops` exist for a **different** `runDate` (must never bleed across dates — KDD-008 BR5.2!).
- `D4`: Update has `updateRunDate === null` (neither `ssd` nor `rid` gives a 6-digit date).
- `D5`: Target stop matches uniquely by `(tiploc, wta/wtd/wtp/pta/ptd)` vs ambiguous/double-call.

---

## 4. CIF transform table (`applyCif`)

Every row carries a stable rule ID (`T-CIF-nn`) mapped 1:1 to a `kani` harness in CI.

| Rule ID | Code / Update | Start class | Disposition | Next-state effect | Frame (MUST NOT change) |
|---------|---------------|-------------|-------------|-------------------|-------------------------|
| `T-CIF-01` | `MCA (F)` replace | Any | `apply` | Replace `schedules`, `associations`, rebuild `serviceDays`; **re-bind** live runs (`ridAliases`, `liveStops`, `runOverrides`) by `(uid, runDate)` to the new owning `serviceGuid` (stop keys carry over by tiploc + times; unowned live runs emitted to `orphaned_live` audit and dropped); record `lastMcaSeq` | `kafkaOffsets`, live runs with matching new `(uid, runDate)` owner |
| `T-CIF-02` | `CFA (U)` header, gap | `!C0` | `refuse` | None (whole file rolled back; store unchanged) | Entire `Store` |
| `T-CIF-03` | `CFA (U)` empty (`HD`+`ZZ`) | `C0` | `apply` (no-op) | Advance `feedReceipt` only | `tiplocCrs`, `schedules`, `associations`, `serviceDays`, all live state, `kafkaOffsets` |
| `T-CIF-04` | `TI` | `C0` | `apply` | Upsert `tiplocCrs[tiploc]` | `schedules`, `serviceDays`, all live state |
| `T-CIF-05` | `TA` | `C0` | `apply` | Update (or rename via `newTiploc`) `tiplocCrs` **only**; audit if active schedule references old TIPLOC | `schedules`, `associations`, `serviceDays`, all live state |
| `T-CIF-06` | `TD` | `C0` | `apply` | Delete `tiplocCrs[tiploc]` | Historical `schedules`, `serviceDays`, all live state |
| `T-CIF-07` | `AA` (`N`/`R`/`D`, `P`, `JJ`/`VV`) | `C0` | `apply` | Insert/replace/delete `associations` row | `tiplocCrs`, `schedules`, `serviceDays`, all live state |
| `T-CIF-08` | `AA` (`NP` or `O`/blank) | `C0` | `ignore` | None | Entire data store |
| `T-CIF-09` | `BS` (`N`) | `C0 && C1 && C4` | `apply` | Insert `schedules[id]`; recompute `serviceDays` for `uid` (re-binding any Darwin-only `D:{rid}` run for `(uid, runDate)`) | Other `uid`s, all `liveStops` for other `uid`s |
| `T-CIF-10` | `BS` (`R`) | `C0 && (C2 \|\| C3)` | `apply` | Replace `schedules[id]`; recompute `serviceDays` for `uid` | Other `uid`s, `public_*` on other `uid`s, **all `liveStops` for active `rid`s** |
| `T-CIF-11` | `BS` (`R`) absent id | `C0 && C1` | `ignore` | Emit `missing_revise_target` (P1 in daily audit); advance receipt | Entire data store |
| `T-CIF-12` | `BS` (`D`, standalone) | `C0 && (C2 \|\| C3)` | `apply` | Delete `schedules[id]`; recompute `serviceDays` for `uid` | Other `uid`s, `kafkaOffsets`, existing `applied_updates` |
| `T-CIF-13` | `BS` (`D`) absent id | `C0 && C1` | `ignore` | Emit `missing_delete_target` (P1 in daily audit); advance receipt | Entire data store |
| `T-CIF-14` | `TN` / `LN` | Any | `ignore` | None | Entire data store |
| `T-CIF-15` | Unknown record code | Any | `refuse` | None (whole file rolled back) | Entire `Store` |

---

## 5. Darwin Push Port transform table (`applyDarwin`)

> **Out-of-order guard (RDM Kafka multi-partition delivery):** Store `lastTs` **per stop and field group** (`arr`, `dep`, `pass`, `plat`, `length`), plus a separate run-level `lastTs` on `runOverrides` (for cancel, deactivated, override pattern). Apply when incoming `Pport/@ts >= stored lastTs` (equal = idempotent re-apply). If incoming `Pport/@ts < stored lastTs`, **`ignore` (stale)** that field group/update and emit `stale_ts` to the audit sink.
>
> **Unused / skipped message audit:** Never buffer or speculate on unseen/out-of-order updates — emit an audit record (`stale_ts`, `bind_miss_d0`, `missing_run_date_d4`, `ambiguous_stop`, `darwin_only_run`, `orphaned_live`) outside `Store` so real-world frequencies stay visible.

Every row carries a stable rule ID (`T-DAR-nn`) mapped 1:1 to a `kani` harness in CI.

| Rule ID | Message | Start class | Disposition | Next-state effect | Frame (MUST NOT change) |
|---------|---------|-------------|-------------|-------------------|-------------------------|
| `T-DAR-01` | Empty `uR` / control msg | Any | `ignore` | Advance `kafkaOffsets` | All plan & live tables |
| `T-DAR-02` | `TS` | `D0` | `ignore` | Advance `kafkaOffsets`; emit `bind_miss_d0` | All plan & live tables |
| `T-DAR-03` | `TS` | `D1` / `D2` / `D3` + `D5` unique | `apply` | Upsert `ridAliases`; write `forecastArr`/`forecastDep`/`platform`/`platsup`/`cisPlatsup`/`trainLength`/`delayed`/`etUnknown`/`etmin`/`uncertainty`/`detachFront`/`conf`/`lateReason` onto `liveStops[guid\|runDate\|stopKey]` per field-group `lastTs`; if `atRemoved=true`, clear actual time; `wet` stored separately, never overwriting `et` | **`schedules` (`public_arr`/`public_dep` booked times), `serviceDays`, `liveStops` of every OTHER `runDate`, other `serviceGuid`s** |
| `T-DAR-04` | `TS` (partial ambiguous) | `D1` / `D2` / `D3` + `!D5` on ≥1 location | `apply` | Apply unambiguous locations; skip ambiguous locations and emit `ambiguous_stop` | Ambiguous stop, **`schedules`, `serviceDays`, other `runDate`s** |
| `T-DAR-05` | `TS` | `D4` (`runDate === null`) | `ignore` | Emit `missing_run_date_d4`; do not overwrite dated `liveStops` | `liveStops`, `schedules`, `serviceDays` |
| `T-DAR-06` | `schedule` | `D0` (any in-scope train, VSTP or not) | `apply` | Create Darwin-only run (`guid = D:{rid}`) in `runOverrides` with full pattern + `ridAliases`; emit `darwin_only_run`. Re-bind if CIF schedule later arrives for `(uid, runDate)` | Base CIF `schedules` |
| `T-DAR-07` | `schedule` | `D1`/`D2`/`D3` | `apply` | Upsert `ridAliases`; update `runOverrides[guid\|runDate]` (`cancelled`, per-stop `can`, `isPassengerSvc`, `deleted`, `divertedVia`, `cancelReason`, calling-pattern override) | **Base CIF `schedules` (`public_*`), `runOverrides` and `liveStops` for every OTHER `runDate`** |
| `T-DAR-08` | `deactivated` | `D0` | `ignore` | Advance `kafkaOffsets`; emit `bind_miss_d0` | All plan & live tables |
| `T-DAR-09` | `deactivated` | `D1`/`D2`/`D3` | `apply` | Set `runOverrides[guid\|runDate].deactivated = true` | **`journeys.status` (never mutated across dates), `schedules`, `serviceDays`, other `runDate`s** |
| `T-DAR-10` | `association` (`JJ`/`VV`) | Bound | `apply` | Update `liveAssociations` override for `runDate` | Base CIF `schedules`, other `runDate`s |
| `T-DAR-11` | `association` (`NP`/`LK`) | Any | `ignore` | Advance `kafkaOffsets` | All plan & live tables |
| `T-DAR-12` | `scheduleFormations`, `serviceLoading`, `formationLoading`, `OW`, `stationInformation`, `trainAlert`, `trainOrder`, `trackingID`, `alarm` | Any | `ignore` (v1) | Advance `kafkaOffsets` | All plan & live tables |
| `T-DAR-13` | Unknown `DataResponse` child | Any | `ignore` | Log unknown type; advance `kafkaOffsets` | All plan & live tables |
| `T-DAR-14` | Decode error / kernel `refuse` | Any | `refuse` (dead-letter) | Write raw message to `dead_letter` + raise alarm; advance `kafkaOffsets` | All plan & live tables |

---

## 6. Mandatory `kani` contract invariants (`INV-nn`)

Every rule ID (`T-CIF-01`..`T-CIF-15`, `T-DAR-01`..`T-DAR-14`, `INV-01`..`INV-06`) has a matching `kani` harness named after the ID, with doc-comments quoting the rule and stating its bounds. CI emits a **traceability matrix** (rule ID → harness → pass/fail → bounds) committed per release, and **fails if any rule ID lacks a harness**.

| Rule ID | Invariant |
|---------|-----------|
| `INV-01` | **Plan immutability under Darwin:** `forall msg in Darwin: next.schedules === prev.schedules`. |
| `INV-02` | **Run-date isolation:** `forall (g, d1 != d2): applyDarwin(store, msgFor(g, d1)).liveStops[g\|d2] === prev.liveStops[g\|d2]` (same for `runOverrides` and `liveAssociations`). |
| `INV-03` | **Cross-service isolation:** `forall g1 != g2: applyDarwin(store, msgFor(g1)).liveStops[g2] === prev.liveStops[g2]`. |
| `INV-04` | **Refuse atomicity:** `result.kind === "refuse" => result.store === prev` (and CIF cursor unchanged; Kafka routes to `dead_letter` and advances offset). |
| `INV-05` | **Ignore purity:** `result.kind === "ignore" => data fields equal prev` (audit emitted outside `Store`, cursor advances). |
| `INV-06` | **Persist check (outside proof, always on for affected keys):** After SQLite commit, `projectDb(db, affectedKeys) === nextStoreSlice` (`O(batch size)`). Full-table check runs in CI/replay and weekly audit. |
