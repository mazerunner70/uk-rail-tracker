# 04 — Specification: OpenLDBWS API & Cross-Source Field Mapping

**Source:** [`docs/data-sources.md`](../data-sources.md), Rail Data Marketplace OpenLDBWS `20220120` REST/JSON API (`GetArrDepBoardWithDetails`, `GetServiceDetails`).  
**Purpose:** Define every field returned by the authoritative live-board APIs so the accuracy detector (`06-accuracy-detector.md`) and forensics CLI (`07-investigation-tooling.md`) can compare local `/board` and `/service` output field by field.

---

## 1. Endpoints

| Operation | URL (host `https://api1.raildata.org.uk`) | Auth header | Key env var |
|-----------|-------------------------------------------|-------------|-------------|
| `GetArrDepBoardWithDetails` | `/1010-live-arrival-and-departure-boards-arr-and-dep1_1/LDBWS/api/20220120/GetArrDepBoardWithDetails/{crs}?numRows=…&filterCrs=…&filterType=…&timeOffset=…&timeWindow=…` | `x-apikey` | `DARWIN_LDB_API_KEY` |
| `GetServiceDetails` | `/1010-service-details1_2/LDBWS/api/20220120/GetServiceDetails/{serviceid}` | `x-apikey` | `DARWIN_LDB_SERVICE_DETAILS_API_KEY` |

---

## 2. `StationBoardWithDetails` (top-level response)

| Field | Type | Description | Detector use |
|-------|------|-------------|--------------|
| `generatedAt` | ISO datetime | Timestamp LDBWS generated the board | Reference clock for 30 s skew tolerance |
| `locationName` | string | Requested station name | Sanity check |
| `crs` | string(3) | Requested station CRS | Join key |
| `filterLocationName` / `filtercrs` / `filterType` | string / `"to"\|"from"` | Applied filter | Mirror in local `/board` query |
| `nrccMessages` | `NRCCMessage[]` | Station/route messages (`value` HTML) | Context for disruptions |
| `platformAvailable` | bool | Whether station publishes platforms | Gate platform mismatch checks |
| `areServicesAvailable` | bool | False during upstream outage | Skip run if `false` |
| `trainServices` | `ServiceItemWithCallingPoints[]` | Rail services | Primary comparison list |
| `busServices` / `ferryServices` | `ServiceItemWithCallingPoints[]` | Non-rail replacements | Separate bucket (exclude from rail-only SLI) |

---

## 3. `ServiceItemWithCallingPoints` (board row)

| Field | Type | Description | Special string values |
|-------|------|-------------|-----------------------|
| `serviceID` | string | Opaque token for `GetServiceDetails` | — |
| `rsid` | string? | Retail Service ID | Match against `BX`/Darwin `rsid` |
| `serviceType` | `"train" \| "bus" \| "ferry"` | Service mode | Filter `"train"` |
| `origin` / `destination` | `ServiceLocation[]` | `locationName`, `crs`, `via`, `futureChangeTo`, `assocIsCancelled` | Compare origin/dest CRS |
| `currentOrigins` / `currentDestinations` | `ServiceLocation[]` | Effective origin/dest after part-cancel/diversion | Compare when present |
| `sta` / `std` | `HH:MM`? | Scheduled arrival / departure at board CRS | Exact match vs `publicArr`/`publicDep` |
| `eta` / `etd` | `HH:MM` \| text? | Estimated arrival / departure | `"On time"`, `"Delayed"`, `"Cancelled"`, `"No report"` |
| `platform` | string? | Advertised platform (omitted when suppressed) | Compare vs `platform` when `!platformSuppressed` |
| `operator` / `operatorCode` | string / string(2) | TOC name & code (e.g. `LN` / `LM`) | Filter TOC scope |
| `isCancelled` | bool? | True if cancelled at this station | Match `cancelled` |
| `filterLocationCancelled` | bool? | True if cancelled at `filtercrs` | Part-cancel check |
| `detachFront` | bool? | Service divides ahead of board CRS | Association check |
| `isReverseFormation` | bool? | Formation reversed | P2 metadata |
| `cancelReason` / `delayReason` | string? | Human-readable reason | P2 metadata |
| `length` | int? | Coach count | P2 comparison |
| `formation` | `FormationData`? | `avgLoading`, `coaches[]` (`coachClass`, `loading`, `number`, `toilet`) | P2 metadata |
| `previousCallingPoints` | `CallingPointList[]` | Split/normal lists before board CRS | `callingPoint[]` |
| `subsequentCallingPoints` | `CallingPointList[]` | Split/normal lists after board CRS | `callingPoint[]` |
| `adhocAlerts` | string[]? | Free-text service alerts | Context |

---

## 4. `CallingPoint` (inside `previousCallingPoints` / `subsequentCallingPoints`)

| Field | Type | Description |
|-------|------|-------------|
| `locationName` | string | Stop name |
| `crs` | string(3) | Stop CRS |
| `st` | `HH:MM` | Scheduled time |
| `et` | `HH:MM` \| text | Estimated time (`"On time"`, `"Delayed"`, `"Cancelled"`) |
| `at` | `HH:MM` \| text | Actual time (`"On time"`, `"Delayed"`, `"Cancelled"`) |
| `isCancelled` | bool? | Stop-level cancellation (part-cancel) |
| `length` | int? | Coach count at stop |
| `detachFront` | bool? | Divides here |
| `formation` | `FormationData`? | Coach formation |
| `adhocAlerts` | string[]? | Alerts |

`CallingPointList` also carries: `serviceType`, `serviceChangeRequired`, `assocIsCancelled`.

---

## 5. `GetServiceDetails` (single-service deep view)

Same fields as `ServiceItemWithCallingPoints` plus:
- `ata` / `atd`: actual arrival / departure at the queried station.
- `overdueMessage`: string shown when train report is overdue.
- `isCancelled` at queried location alongside `previousCallingPoints` / `subsequentCallingPoints`.

---

## 6. Canonical cross-source mapping table

| Concept | CIF (RSPS5046) | Push Port (v19) | OpenLDBWS (`20220120`) | Local SQLite | Local `/board` or `/service` | Normalization rule |
|---------|----------------|-----------------|------------------------|--------------|------------------------------|--------------------|
| Train UID | `BS` 4–9 | `@uid` | *(not exposed in public LDBWS)* | `journeys.train_uid` | `trainUid` | 6-char uppercase |
| Running ID | *(absent)* | `@rid` | *(opaque `serviceID`)* | `service_aliases` (`rid`) | — | Bind key; not public LDBWS key |
| Run date | `BS` 10–15 + `days_run` | `@ssd` (`YYYYMMDD` / `YYMMDD`) | `generatedAt` + `std` window | `service_day.calendar_date` *(plan key uses `date_runs_from`)* | `runDate` | Always `YYMMDD` |
| RSID | `BX` 15–22 | `@rsid` | `rsid` | *(missing → add)* | — | Trim; optional join aid |
| Headcode | `BS` 33–36 | `@trainId` | *(absent)* | *(missing → add)* | — | 4-char `[0-9][A-Z][0-9][0-9]` |
| TOC | `BX` 12–13 | `@toc` | `operatorCode` | `journeys.toc` | — | 2-char uppercase |
| Origin / Dest CRS | `LO`/`LT` → `TI`/`MSN` | `OR`/`DT` `@tpl` → map | `origin[].crs` / `destination[].crs` | `journeys.origin_crs` / `dest_crs` | `originCrs` / `destCrs` | 3-char uppercase |
| Sched arr / dep | `LO`/`LI`/`LT` public (`HHMM`) | `@pta` / `@ptd` (`HH:MM`) | `sta` / `std` (`HH:MM`) | `calling_points.public_arr` / `public_dep` | `board.publicArr` / `publicDep` | Strip `:` → `HHMM` |
| Working arr/dep/pass | `LO`/`LI`/`LT` WTT (`HHMM[H]`) | `@wta`/`@wtd`/`@wtp` | *(hidden)* | *(missing → add)* | — | Internal only; **never** public display |
| Forecast / actual arr | *(absent)* | `arr/@at`, `arr/@et` | `eta` / `ata` / `at` / `et` | `calling_points.forecast_arr` | `board.forecastArr` / `arr` | `"On time"` → equal to `sta` |
| Forecast / actual dep | *(absent)* | `dep/@at`, `dep/@et` | `etd` / `atd` / `at` / `et` | `calling_points.forecast_dep` | `board.forecastDep` / `dep` | `"On time"` → equal to `std` |
| Delayed (no time) | *(absent)* | `@etUnknown` / `@delayed` | `"Delayed"` | *(missing → add)* | `statusLabel = "delayed"` | Do not fabricate stale time |
| Platform | `LO`/`LI`/`LT` plat | `plat` text | `platform` | `calling_points.platform` / `planned_platform` | `board.platform` | Suppressed → `null` |
| Platform suppressed | *(absent)* | `@platsup` / `@cisPlatsup` | `platform` omitted | `calling_points.platform_suppressed` | `board.platformSuppressed` | `true` → hide platform |
| Cancelled (full/stop) | `BS` `STP=C` | `schedule/@can` / stop `@can` | `isCancelled` | `service_day.cancelled` | `statusLabel = "cancelled"` | Extend to per-stop flag |
| Train length | *(absent)* | `TSLocation/length` | `length` | `calling_points.train_length` | `board.trainLength` | Positive int or `null` |
| Deactivated | *(absent)* | `deactivated/@rid` | Service drops off board | `applied_updates` (`deactivated`) | `statusLabel = "deactivated"` | Per `run_date` only |

> **Important LDBWS caveat:** Public OpenLDBWS does **not** return `train_uid` or `rid` directly. The accuracy detector aligns services via `(origin_crs, dest_crs, std/sta, crs, callIndex)` with `rsid` as a tie-breaker when present (see `06-accuracy-detector.md`).
