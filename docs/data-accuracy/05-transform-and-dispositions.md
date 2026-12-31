# 05 — Closed Transform Spec: `apply(store, update)`

**Status:** Draft human spec for Release 0.7.8 (review against RSPS5046 and Push Port Issue 27 before Phase 2 Rust kernel coding).  
**Purpose:** Define the **pure** state transition `apply(store, update) -> NextStore | Refuse`. The target implementation language is **Rust** (using exhaustive `enum`/`match` and newtypes on `t4g.micro` arm64; property-tested with `proptest` and optionally formally checked with `kani`). TypeScript snippets below remain normative pseudocode for the contract shape.

---

## 1. Abstract `Store` shape

```ts
type Store = {
  // Reference layer
  tiplocCrs: Map<string, string | null>;

  // Plan layer (written by CIF MCA/CFA only — never mutated by Darwin TS)
  schedules: Map<CifIdentityKey, ScheduleRecord>;      // key: `${uid}_${dateFrom}_${stp}`
  associations: Map<AssocIdentityKey, AssocRecord>;    // key: `${baseUid}_${assocUid}_${dateFrom}_${stp}_${tiploc}`
  serviceDays: Map<ServiceDayKey, ServiceDayRecord>;   // key: `${uid}_${calendarDate}`

  // Live layer (written by Darwin Push Port only — keyed by run date YYMMDD)
  ridAliases: Map<string, { serviceGuid: string; runDate: string }>;
  liveStops: Map<LiveStopKey, LiveStopState>;          // key: `${serviceGuid}|${runDate}|${seq}`
  runOverrides: Map<RunOverrideKey, RunOverrideState>; // key: `${serviceGuid}|${runDate}` (cancel, deactivated, deleted, darwin stops)

  // Feed cursors (advanced on apply & ignore; unchanged on refuse)
  feedReceipt: {
    lastCfaRef: string | null;
    lastCfaSeq: string | null;
    lastMcaSeq: string | null;
  };
  kafkaOffsets: Map<PartitionKey, number>;             // key: `${topic}:${partition}`
};
```

---

## 2. Dispositions

| Disposition | Schedule / live fields | Cursor (`feedReceipt` / `kafkaOffsets`) |
|-------------|------------------------|-----------------------------------------|
| `apply` | Updated exactly per rule table below; **frame fields strictly unchanged** | Advances |
| `ignore` | **All** schedule & live fields unchanged (`next === prev`) | Advances |
| `refuse` | **Entire store unchanged** (`next === prev`) | **Does not advance** |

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

| Code / Update | Start class | Disposition | Next-state effect | Frame (MUST NOT change) |
|---------------|-------------|-------------|-------------------|-------------------------|
| `MCA (F)` replace | Any | `apply` | Replace `schedules`, `associations`, rebuild `serviceDays`; record `lastMcaSeq` & `lastCfaRef` | Active `ridAliases`, `liveStops`, `runOverrides` for still-matching `(uid, runDate)`; `kafkaOffsets` |
| `CFA (U)` header, gap | `!C0` | `refuse` | None (store unchanged) | Entire `Store` |
| `CFA (U)` empty (`HD`+`ZZ`) | `C0` | `apply` (no-op) | Advance `feedReceipt` only | `tiplocCrs`, `schedules`, `associations`, `serviceDays`, all live state, `kafkaOffsets` |
| `TI` | `C0` | `apply` | Upsert `tiplocCrs[tiploc]` | `schedules`, `serviceDays`, all live state |
| `TA` | `C0` | `apply` | Update (or rename via `newTiploc`) `tiplocCrs` | `schedules`, `serviceDays`, all live state |
| `TD` | `C0` | `apply` | Delete `tiplocCrs[tiploc]` | Historical `schedules`, `serviceDays`, all live state |
| `AA` (`N`/`R`/`D`, `P`, `JJ`/`VV`) | `C0` | `apply` | Insert/replace/delete `associations` row | `tiplocCrs`, `schedules`, `serviceDays`, all live state |
| `AA` (`NP` or `O`/blank) | `C0` | `ignore` | None | Entire data store |
| `BS` (`N`) | `C0 && C1 && C4` | `apply` | Insert `schedules[id]`; recompute `serviceDays` for `uid` | Other `uid`s, all `liveStops` for other `uid`s |
| `BS` (`R`) | `C0 && (C2 \|\| C3)` | `apply` | Replace `schedules[id]`; recompute `serviceDays` for `uid` | Other `uid`s, `public_*` on other `uid`s, **all `liveStops` for active `rid`s** |
| `BS` (`D`, standalone) | `C0 && (C2 \|\| C3)` | `apply` | Delete `schedules[id]`; recompute `serviceDays` for `uid` | Other `uid`s, `kafkaOffsets`, existing `applied_updates` |
| `BS` (`D`) absent id | `C0 && C1` | `ignore` | Log missing delete target; advance receipt | Entire data store |
| `TN` / `LN` | Any | `ignore` | None | Entire data store |
| Unknown record code | Any | `refuse` | None | Entire `Store` |

---

## 5. Darwin Push Port transform table (`applyDarwin`)

> **Out-of-order guard (RDM Kafka multi-partition delivery):** Because updates for the same `rid` can arrive out of order across Kafka partitions (see [`09-external-update-challenges.md`](09-external-update-challenges.md)), store `lastMessageTs` (`Pport/@ts`) on each `liveStops` and `runOverrides` entry. If an incoming Darwin message has `Pport/@ts < lastMessageTs` for that target, treat it as **`ignore` (stale)** — advance `kafkaOffsets`, leave schedule and live state unchanged.

| Message | Start class | Disposition | Next-state effect | Frame (MUST NOT change) |
|---------|-------------|-------------|-------------------|-------------------------|
| Empty `uR` / control msg | Any | `ignore` | Advance `kafkaOffsets` | All plan & live tables |
| `TS` | `D0` | `ignore` | Advance `kafkaOffsets` | All plan & live tables |
| `TS` | `D1` / `D2` / `D3` + `D5` unique | `apply` | Upsert `ridAliases`; write `forecastArr`/`forecastDep`/`platform`/`platformSuppressed`/`trainLength`/`delayed`/`etUnknown`/`lateReason` onto `liveStops[guid\|runDate\|seq]`; if `atRemoved=true`, clear actual time; `wet` stored separately, never overwriting `et` | **`schedules` (`public_arr`/`public_dep` booked times), `serviceDays`, `liveStops` of every OTHER `runDate`, other `serviceGuid`s** |
| `TS` | `D4` (`runDate === null`) | `ignore` (audit only) | Record audit warning; do not overwrite dated `liveStops` | `liveStops`, `schedules`, `serviceDays` |
| `schedule` | `D0` & `isVstp`/`STP=N` | `apply` (Phase D) | Create run-date-scoped override in `runOverrides` + `ridAliases` | Base CIF `schedules` |
| `schedule` | `D0` (non-LM TOC) | `ignore` | Advance `kafkaOffsets` | All plan & live tables |
| `schedule` | `D1`/`D2`/`D3` | `apply` | Upsert `ridAliases`; update `runOverrides[guid\|runDate]` (`cancelled`, per-stop `can`, `isPassengerSvc`, `deleted`, `divertedVia`, `cancelReason`, calling-pattern override) | **Base CIF `schedules` (`public_*`), `runOverrides` and `liveStops` for every OTHER `runDate`** |
| `deactivated` | `D0` | `ignore` | Advance `kafkaOffsets` | All plan & live tables |
| `deactivated` | `D1`/`D2`/`D3` | `apply` | Set `runOverrides[guid\|runDate].deactivated = true` | **`journeys.status` (never mutated across dates), `schedules`, `serviceDays`, other `runDate`s** |
| `association` (`JJ`/`VV`) | Bound | `apply` (Phase E) | Update live association override for `runDate` | Base CIF `schedules`, other `runDate`s |
| `association` (`NP`/`LK`) | Any | `ignore` | Advance `kafkaOffsets` | All plan & live tables |
| `scheduleFormations`, `serviceLoading`, `formationLoading`, `OW`, `stationInformation`, `trainAlert`, `trainOrder`, `trackingID`, `alarm` | Any | `ignore` (v1) | Advance `kafkaOffsets` | All plan & live tables |
| Unknown `DataResponse` child | Any | `ignore` | Log unknown type; advance `kafkaOffsets` | All plan & live tables |

---

## 6. Key invariants for LemmaScript `//@ ensures` contracts

When recast into a pure TypeScript kernel in Phase 2, every `apply` function must satisfy:

1. **Plan immutability under Darwin:** `forall msg in Darwin: next.schedules === prev.schedules`.
2. **Run-date isolation:** `forall (g, d1 != d2): applyDarwin(store, msgFor(g, d1)).liveStops[g|d2] === prev.liveStops[g|d2]` (same for `runOverrides`).
3. **Cross-service isolation:** `forall g1 != g2: applyDarwin(store, msgFor(g1)).liveStops[g2] === prev.liveStops[g2]`.
4. **Refuse atomicity:** `result.kind === "refuse" => result.store === prev && cursor unchanged`.
5. **Ignore purity:** `result.kind === "ignore" => data fields equal prev && cursor === prev + 1`.
6. **Persist check (outside proof):** After SQLite commit, `projectDb(db, affectedKeys) === nextStoreSlice`.
