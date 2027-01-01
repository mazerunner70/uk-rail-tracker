# 11 — Target SQLite Schema & `Store` Record Shapes (Rust Server)

**Status:** Pre-implementation spec (Release 0.7.8; decisions from [`10-impl-notes.md`](10-impl-notes.md)).  
**Purpose:** Define the **fresh** SQLite DDL for `apps/local-timetable/server-rs` (separate DB file from the frozen TS server; no in-place migration), the exact `Store` record shapes used by the `no_std + alloc` Rust kernel, disk sizing for `t4g.micro` (1 GB RAM, 30 GB gp3), and the `Store`↔SQLite projection for the always-on persist check (`INV-06`).

---

## 1. Key naming & identity rules

- **`date_runs_from`** (`YYMMDD`): Start of a CIF schedule validity window on `journeys` / `associations`. Never named `run_date`.
- **`run_date`** (`YYMMDD`): The specific calendar date a service run starts (KDD-008 Data rule 3). Live tables are strictly keyed by `run_date`.
- **`service_guid`**:
  - CIF-backed schedule: `${train_uid}_${date_runs_from}_${stp_indicator}`
  - Darwin-only schedule (bind miss per `T-DAR-06`): `D:${rid}`
- **`stop_key`** (Darwin circular-times identity, stable across stop insertions/removals/reordering):
  - `${tiploc}|${loc_suffix}|${wta ?? ''}|${wtd ?? ''}|${wtp ?? ''}` (`loc_suffix` = `' '` or `'2'`).
  - `seq` is a **display order** derived from the active pattern (CIF or Darwin override), never a live-state identity key.

---

## 2. Precise `Store` record shapes (Rust kernel)

```rust
// Newtypes (no_std + alloc, Ord/Eq/Clone/Debug, no HashMap randomness)
pub struct TrainUid(pub [u8; 6]);
pub struct Rid(pub heapless_or_small_str);     // up to 16 ASCII bytes
pub struct Tiploc(pub [u8; 7]);               // right-trimmed/padded uppercase
pub struct Crs(pub [u8; 3]);
pub struct DateYyMmDd(pub u32);               // validated YYMMDD integer
pub struct PublicHhmm(pub u16);               // 0..=2359
pub struct WttTime(pub u32);                  // seconds since midnight (0..=86399)
pub struct EpochMs(pub i64);                  // parsed Pport/@ts UTC epoch millis

pub struct ScheduleRecord {
    pub service_guid: ServiceGuid,
    pub train_uid: TrainUid,
    pub date_runs_from: DateYyMmDd,
    pub date_runs_to: DateYyMmDd,
    pub days_run: u8,                         // 7-bit Mon=bit6 .. Sun=bit0
    pub bank_holiday_running: Option<BankHolidayCode>, // X | E | G
    pub train_status: TrainStatus,            // P | B | F | T | 1..5
    pub train_cat: Option<[u8; 2]>,
    pub headcode: Option<[u8; 4]>,            // BS 33-36 (may change via CR)
    pub rsid: Option<Rsid>,                   // BX 15-22 (may change via CR)
    pub toc: [u8; 2],                         // BX 12-13
    pub stp_indicator: StpIndicator,          // P | O | C | N
    pub origin_crs: Option<Crs>,
    pub dest_crs: Option<Crs>,
    pub origin_std: Option<PublicHhmm>,
    pub is_passenger: bool,                   // true for P/1 (B/5 -> bus bucket)
    pub stops: Vec<ScheduleStop>,             // ordered by seq
}

pub struct ScheduleStop {
    pub seq: u16,
    pub stop_key: StopKey,
    pub tiploc: Tiploc,
    pub loc_suffix: char,                     // ' ' | '2'
    pub crs: Option<Crs>,
    pub public_arr: Option<PublicHhmm>,
    pub public_dep: Option<PublicHhmm>,
    pub wtt_arr: Option<WttTime>,
    pub wtt_dep: Option<WttTime>,
    pub wtt_pass: Option<WttTime>,
    pub planned_platform: Option<Platform>,
    pub activity_raw: [u8; 12],               // raw 6x2 CIF activity codes
    pub call_kind: CallKind,                  // Origin | Call | SetDownOnly | PickUpOnly | Request | Destination | NonPassenger
    pub cr_headcode: Option<[u8; 4]>,         // from preceding CR if present
    pub cr_train_cat: Option<[u8; 2]>,
    pub cr_rsid: Option<Rsid>,
}

pub struct AssocRecord {
    pub base_uid: TrainUid,
    pub assoc_uid: TrainUid,
    pub date_runs_from: DateYyMmDd,
    pub date_runs_to: DateYyMmDd,
    pub days_run: u8,
    pub category: AssocCategory,              // JJ | VV (NP ignored)
    pub date_ind: AssocDateInd,               // S | N | P
    pub tiploc: Tiploc,
    pub base_suffix: char,
    pub assoc_suffix: char,
    pub assoc_type: AssocType,                // P (O/blank ignored)
    pub stp_indicator: StpIndicator,
}

pub struct ServiceDayRecord {
    pub train_uid: TrainUid,
    pub calendar_date: DateYyMmDd,
    pub service_guid: ServiceGuid,            // winning schedule after C > O > P (N standalone)
    pub cancelled_by_stp: bool,               // true iff winner is STP=C
    pub conflict_flag: bool,                  // true iff >1 P or >1 O (multiple C is harmless)
}

pub struct TimeFieldState {
    pub at: Option<PublicHhmm>,               // actual (cleared on atRemoved=true)
    pub et: Option<PublicHhmm>,               // public estimate
    pub wet: Option<PublicHhmm>,              // working estimate (NEVER shown on /board in v1)
    pub et_min: Option<PublicHhmm>,           // lower bound (forensics/future UI)
    pub et_unknown: bool,
    pub delayed: bool,
    pub last_ts: Option<EpochMs>,
}

pub struct LiveStopState {
    pub service_guid: ServiceGuid,
    pub run_date: DateYyMmDd,
    pub stop_key: StopKey,
    pub arr: TimeFieldState,
    pub dep: TimeFieldState,
    pub pass: TimeFieldState,
    pub platform: Option<Platform>,
    pub platsup: bool,
    pub cis_platsup: bool,                    // public board ORs: platsup || cis_platsup
    pub plat_conf: bool,
    pub plat_last_ts: Option<EpochMs>,
    pub train_length: Option<u8>,
    pub length_last_ts: Option<EpochMs>,
    pub detach_front: bool,
    pub suppr: bool,
    pub uncertainty: Option<Uncertainty>,     // Delay | Cancellation | Other
    pub late_reason_code: Option<u16>,
}

pub struct RunOverrideState {
    pub service_guid: ServiceGuid,            // CIF guid or `D:{rid}`
    pub run_date: DateYyMmDd,
    pub rid: Option<Rid>,
    pub is_darwin_only: bool,
    pub is_passenger_svc: Option<bool>,
    pub cancelled: bool,
    pub deactivated: bool,
    pub deleted: bool,
    pub diverted_via: Option<Tiploc>,
    pub cancel_reason_code: Option<u16>,
    pub diversion_reason_code: Option<u16>,
    pub late_reason_code: Option<u16>,
    pub override_stops: Option<Vec<OverrideStop>>, // full Darwin schedule pattern when sent
    pub last_ts: Option<EpochMs>,             // run-level stale guard
}

pub struct OverrideStop {
    pub seq: u16,
    pub stop_key: StopKey,
    pub tiploc: Tiploc,
    pub public_arr: Option<PublicHhmm>,
    pub public_dep: Option<PublicHhmm>,
    pub wtt_arr: Option<WttTime>,
    pub wtt_dep: Option<WttTime>,
    pub wtt_pass: Option<WttTime>,
    pub activity_raw: [u8; 12],
    pub cancelled: bool,                      // per-stop @can
    pub false_dest: Option<Tiploc>,           // @fd
    pub affected_by_diversion: bool,
    pub rdelay_mins: Option<i16>,
    pub cancel_reason_code: Option<u16>,
}

pub struct LiveAssocRecord {
    pub main_rid: Rid,
    pub assoc_rid: Rid,
    pub tiploc: Tiploc,
    pub run_date: DateYyMmDd,
    pub category: AssocCategory,              // JJ | VV
    pub is_cancelled: bool,
    pub is_deleted: bool,
    pub last_ts: Option<EpochMs>,
}
```

---

## 3. Target SQLite DDL

```sql
PRAGMA journal_mode = WAL;
PRAGMA synchronous = NORMAL;
PRAGMA foreign_keys = ON;

-- Reference layer (.MSN primary, stations.xml fallback, TI/TA/TD incremental)
CREATE TABLE IF NOT EXISTS tiploc_map (
    tiploc TEXT PRIMARY KEY,
    crs TEXT,
    station_name TEXT,
    stanox TEXT,
    source TEXT NOT NULL,                     -- 'msn' | 'stations_xml' | 'cif_ti' | 'cif_ta'
    updated_at TEXT NOT NULL
);

-- Plan layer (CIF MCA/CFA only — never mutated by Darwin TS)
CREATE TABLE IF NOT EXISTS journeys (
    service_guid TEXT PRIMARY KEY,
    train_uid TEXT NOT NULL,
    date_runs_from TEXT NOT NULL,             -- YYMMDD (NOT overloaded as run_date)
    date_runs_to TEXT NOT NULL,               -- YYMMDD
    days_run TEXT NOT NULL,                   -- 7-char MTWTFSS bitmask
    bank_holiday_running TEXT,                -- NULL | 'X' | 'E' | 'G'
    train_status TEXT NOT NULL,               -- P | B | F | T | 1..5
    train_cat TEXT,
    headcode TEXT,
    rsid TEXT,
    toc TEXT NOT NULL,
    stp_indicator TEXT NOT NULL,              -- P | O | C | N
    origin_crs TEXT,
    dest_crs TEXT,
    origin_std TEXT,                          -- HHMM
    is_passenger INTEGER NOT NULL,            -- 1 = P/1, 0 = non-passenger/bus
    UNIQUE (train_uid, date_runs_from, stp_indicator)
);

CREATE TABLE IF NOT EXISTS calling_points (
    service_guid TEXT NOT NULL REFERENCES journeys(service_guid) ON DELETE CASCADE,
    seq INTEGER NOT NULL,
    stop_key TEXT NOT NULL,
    tiploc TEXT NOT NULL,
    loc_suffix TEXT NOT NULL DEFAULT ' ',
    crs TEXT,
    public_arr TEXT,
    public_dep TEXT,
    wtt_arr_sec INTEGER,
    wtt_dep_sec INTEGER,
    wtt_pass_sec INTEGER,
    planned_platform TEXT,
    activity_raw TEXT NOT NULL DEFAULT '            ',
    call_kind TEXT NOT NULL,                  -- origin|call|set_down_only|pick_up_only|request|destination|non_passenger
    cr_headcode TEXT,
    cr_train_cat TEXT,
    cr_rsid TEXT,
    PRIMARY KEY (service_guid, seq)
);

CREATE TABLE IF NOT EXISTS associations (
    base_uid TEXT NOT NULL,
    assoc_uid TEXT NOT NULL,
    date_runs_from TEXT NOT NULL,
    date_runs_to TEXT NOT NULL,
    days_run TEXT NOT NULL,
    category TEXT NOT NULL,                   -- 'JJ' | 'VV'
    date_ind TEXT NOT NULL,                   -- 'S' | 'N' | 'P'
    tiploc TEXT NOT NULL,
    base_suffix TEXT NOT NULL DEFAULT ' ',
    assoc_suffix TEXT NOT NULL DEFAULT ' ',
    assoc_type TEXT NOT NULL,                 -- 'P'
    stp_indicator TEXT NOT NULL,              -- P | O | C | N
    PRIMARY KEY (base_uid, assoc_uid, date_runs_from, stp_indicator, tiploc, base_suffix, assoc_suffix)
);

CREATE TABLE IF NOT EXISTS service_day (
    train_uid TEXT NOT NULL,
    calendar_date TEXT NOT NULL,              -- YYMMDD
    service_guid TEXT NOT NULL REFERENCES journeys(service_guid) ON DELETE CASCADE,
    cancelled_by_stp INTEGER NOT NULL DEFAULT 0,
    conflict_flag INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (train_uid, calendar_date)
);

-- Live layer (Darwin Push Port only — keyed by run_date YYMMDD)
CREATE TABLE IF NOT EXISTS service_aliases (
    rid TEXT PRIMARY KEY,
    service_guid TEXT NOT NULL,               -- CIF guid or 'D:{rid}' (no FK to allow Darwin-only runs)
    run_date TEXT NOT NULL,
    updated_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS live_stops (
    service_guid TEXT NOT NULL,
    run_date TEXT NOT NULL,
    stop_key TEXT NOT NULL,
    -- arr
    arr_at TEXT, arr_et TEXT, arr_wet TEXT, arr_et_min TEXT,
    arr_et_unknown INTEGER NOT NULL DEFAULT 0, arr_delayed INTEGER NOT NULL DEFAULT 0,
    arr_last_ts INTEGER,
    -- dep
    dep_at TEXT, dep_et TEXT, dep_wet TEXT, dep_et_min TEXT,
    dep_et_unknown INTEGER NOT NULL DEFAULT 0, dep_delayed INTEGER NOT NULL DEFAULT 0,
    dep_last_ts INTEGER,
    -- pass
    pass_at TEXT, pass_et TEXT, pass_wet TEXT, pass_et_min TEXT,
    pass_et_unknown INTEGER NOT NULL DEFAULT 0, pass_delayed INTEGER NOT NULL DEFAULT 0,
    pass_last_ts INTEGER,
    -- platform & train metadata
    platform TEXT,
    platsup INTEGER NOT NULL DEFAULT 0,
    cis_platsup INTEGER NOT NULL DEFAULT 0,
    plat_conf INTEGER NOT NULL DEFAULT 0,
    plat_last_ts INTEGER,
    train_length INTEGER,
    length_last_ts INTEGER,
    detach_front INTEGER NOT NULL DEFAULT 0,
    suppr INTEGER NOT NULL DEFAULT 0,
    uncertainty TEXT,
    late_reason_code INTEGER,
    PRIMARY KEY (service_guid, run_date, stop_key)
);

CREATE TABLE IF NOT EXISTS run_overrides (
    service_guid TEXT NOT NULL,
    run_date TEXT NOT NULL,
    rid TEXT,
    is_darwin_only INTEGER NOT NULL DEFAULT 0,
    is_passenger_svc INTEGER,
    cancelled INTEGER NOT NULL DEFAULT 0,
    deactivated INTEGER NOT NULL DEFAULT 0,
    deleted INTEGER NOT NULL DEFAULT 0,
    diverted_via TEXT,
    cancel_reason_code INTEGER,
    diversion_reason_code INTEGER,
    late_reason_code INTEGER,
    override_stops_json TEXT,                 -- compact JSON array of OverrideStop when Darwin sends schedule
    last_ts INTEGER,
    PRIMARY KEY (service_guid, run_date)
);

CREATE TABLE IF NOT EXISTS live_associations (
    main_rid TEXT NOT NULL,
    assoc_rid TEXT NOT NULL,
    tiploc TEXT NOT NULL,
    run_date TEXT NOT NULL,
    category TEXT NOT NULL,                   -- 'JJ' | 'VV'
    is_cancelled INTEGER NOT NULL DEFAULT 0,
    is_deleted INTEGER NOT NULL DEFAULT 0,
    last_ts INTEGER,
    PRIMARY KEY (main_rid, assoc_rid, tiploc, run_date)
);

-- Feed cursors, audit sink & dead letter
CREATE TABLE IF NOT EXISTS feed_receipt (
    feed_type TEXT PRIMARY KEY,               -- 'mca' | 'cfa'
    file_name TEXT NOT NULL,
    file_seq TEXT,                            -- validated per file type (CFA +1, 999->001)
    current_file_ref TEXT,
    last_file_ref TEXT,
    extract_date TEXT,
    extract_time TEXT,
    applied_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS kafka_offsets (
    topic TEXT NOT NULL,
    partition INTEGER NOT NULL,
    next_offset INTEGER NOT NULL,
    updated_at TEXT NOT NULL,
    PRIMARY KEY (topic, partition)
);

CREATE TABLE IF NOT EXISTS dead_letter (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    topic TEXT NOT NULL,
    partition INTEGER NOT NULL,
    kafka_offset INTEGER NOT NULL,
    message_ts INTEGER,
    reason TEXT NOT NULL,
    raw_payload TEXT NOT NULL,
    created_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS applied_updates (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    service_guid TEXT,
    run_date TEXT,
    update_type TEXT NOT NULL,
    rid TEXT,
    message_ts INTEGER,
    source_offset INTEGER,
    payload_json TEXT NOT NULL,
    applied_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS audit_events (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    reason_code TEXT NOT NULL,                -- stale_ts|bind_miss_d0|missing_run_date_d4|ambiguous_stop|missing_revise_target|missing_delete_target|darwin_only_run|orphaned_live|late_dtd
    severity TEXT NOT NULL,                   -- P0|P1|P2|info
    service_guid TEXT,
    run_date TEXT,
    rid TEXT,
    detail_json TEXT,
    created_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_journeys_uid_dates ON journeys(train_uid, date_runs_from, date_runs_to);
CREATE INDEX IF NOT EXISTS idx_calling_crs ON calling_points(crs);
CREATE INDEX IF NOT EXISTS idx_service_day_guid ON service_day(service_guid);
CREATE INDEX IF NOT EXISTS idx_aliases_guid_date ON service_aliases(service_guid, run_date);
CREATE INDEX IF NOT EXISTS idx_live_stops_run_date ON live_stops(run_date);
CREATE INDEX IF NOT EXISTS idx_applied_updates_guid_run ON applied_updates(service_guid, run_date);
CREATE INDEX IF NOT EXISTS idx_applied_updates_applied_at ON applied_updates(applied_at);
CREATE INDEX IF NOT EXISTS idx_audit_events_reason ON audit_events(reason_code, created_at);
```

---

## 4. Disk sizing budget (all-TOC on 30 GB gp3)

| Component | Est. size (all-TOC) | Retention |
|-----------|---------------------|-----------|
| `journeys` (~525k rows) + `calling_points` (~7.9M rows) + indexes | ~1.5–2.2 GB | Active extract |
| `service_day` (~10–13M rows) + `associations` + `tiploc_map` | ~0.8–1.2 GB | Active extract |
| `live_stops` + `run_overrides` + `service_aliases` + `live_associations` | ~0.5–1.5 GB | Pruned > 7 days |
| `applied_updates` (payload_json) | ~2–8 GB (varies by disruption volume) | **7 days if disk headroom allows**; shrink to 2–3 days if DB approaches 18 GB (full archive always in S3 via `feed-recorder`) |
| `audit_events` + `dead_letter` | < 0.2 GB | 30 days |
| OS + WAL headroom + Docker/binaries | ~6–8 GB | — |
| **Total peak** | **~11–21 GB / 30 GB** | Safe margin; monitor via daily audit |

---

## 5. Persist-check projection (`INV-06`)

After every micro-batch SQLite commit, the adapter reads back **only the affected keys** written by that batch (`O(batch size)`) and projects them back into the `Store` structs above:

- `tiploc_map` → `store.tiploc_crs`
- `journeys` + `calling_points` → `store.schedules`
- `associations` → `store.associations`
- `service_day` → `store.service_days`
- `service_aliases` → `store.rid_aliases`
- `live_stops` → `store.live_stops`
- `run_overrides` → `store.run_overrides`
- `live_associations` → `store.live_associations`
- `feed_receipt` + `kafka_offsets` → cursors

**Assertion:** `project_db(tx, affected_keys) == next_store_slice`. A full-table persist check runs in CI/replay tests and weekly audit.
