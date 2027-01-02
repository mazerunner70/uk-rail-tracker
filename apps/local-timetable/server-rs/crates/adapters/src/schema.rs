//! Target SQLite DDL and retention pruning (`docs/data-accuracy/11-target-schema.md`).

use anyhow::{Context, Result};
use chrono::{DateTime, Duration, Utc};
use rusqlite::{params, Connection};

/// Default DB size threshold (18 GB) where `applied_updates` retention shrinks
/// from 7 days to 3 days to keep headroom on a 30 GB gp3 volume.
pub const APPLIED_UPDATES_SHRINK_THRESHOLD_BYTES: u64 = 18 * 1024 * 1024 * 1024;
pub const DEFAULT_APPLIED_UPDATES_RETENTION_DAYS: i64 = 7;
pub const SHRUNK_APPLIED_UPDATES_RETENTION_DAYS: i64 = 3;
pub const DEFAULT_LIVE_RETENTION_DAYS: i64 = 7;
pub const DEFAULT_AUDIT_RETENTION_DAYS: i64 = 30;

/// Fresh target SQLite schema DDL from `docs/data-accuracy/11-target-schema.md`.
pub const TARGET_SCHEMA_DDL: &str = r#"
PRAGMA journal_mode = WAL;
PRAGMA synchronous = NORMAL;
PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS tiploc_map (
    tiploc TEXT PRIMARY KEY,
    crs TEXT,
    station_name TEXT,
    stanox TEXT,
    source TEXT NOT NULL,
    updated_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS journeys (
    service_guid TEXT PRIMARY KEY,
    train_uid TEXT NOT NULL,
    date_runs_from TEXT NOT NULL,
    date_runs_to TEXT NOT NULL,
    days_run TEXT NOT NULL,
    bank_holiday_running TEXT,
    train_status TEXT NOT NULL,
    train_cat TEXT,
    headcode TEXT,
    rsid TEXT,
    toc TEXT NOT NULL,
    stp_indicator TEXT NOT NULL,
    origin_crs TEXT,
    dest_crs TEXT,
    origin_std TEXT,
    is_passenger INTEGER NOT NULL,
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
    call_kind TEXT NOT NULL,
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
    category TEXT NOT NULL,
    date_ind TEXT NOT NULL,
    tiploc TEXT NOT NULL,
    base_suffix TEXT NOT NULL DEFAULT ' ',
    assoc_suffix TEXT NOT NULL DEFAULT ' ',
    assoc_type TEXT NOT NULL,
    stp_indicator TEXT NOT NULL,
    PRIMARY KEY (base_uid, assoc_uid, date_runs_from, stp_indicator, tiploc, base_suffix, assoc_suffix)
);

CREATE TABLE IF NOT EXISTS service_day (
    train_uid TEXT NOT NULL,
    calendar_date TEXT NOT NULL,
    service_guid TEXT NOT NULL REFERENCES journeys(service_guid) ON DELETE CASCADE,
    cancelled_by_stp INTEGER NOT NULL DEFAULT 0,
    conflict_flag INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (train_uid, calendar_date)
);

CREATE TABLE IF NOT EXISTS service_aliases (
    rid TEXT PRIMARY KEY,
    service_guid TEXT NOT NULL,
    run_date TEXT NOT NULL,
    train_uid TEXT,
    updated_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS live_stops (
    service_guid TEXT NOT NULL,
    run_date TEXT NOT NULL,
    stop_key TEXT NOT NULL,
    arr_at TEXT, arr_et TEXT, arr_wet TEXT, arr_et_min TEXT,
    arr_et_unknown INTEGER NOT NULL DEFAULT 0, arr_delayed INTEGER NOT NULL DEFAULT 0,
    arr_last_ts INTEGER,
    dep_at TEXT, dep_et TEXT, dep_wet TEXT, dep_et_min TEXT,
    dep_et_unknown INTEGER NOT NULL DEFAULT 0, dep_delayed INTEGER NOT NULL DEFAULT 0,
    dep_last_ts INTEGER,
    pass_at TEXT, pass_et TEXT, pass_wet TEXT, pass_et_min TEXT,
    pass_et_unknown INTEGER NOT NULL DEFAULT 0, pass_delayed INTEGER NOT NULL DEFAULT 0,
    pass_last_ts INTEGER,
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
    override_stops_json TEXT,
    last_ts INTEGER,
    PRIMARY KEY (service_guid, run_date)
);

CREATE TABLE IF NOT EXISTS live_associations (
    main_rid TEXT NOT NULL,
    assoc_rid TEXT NOT NULL,
    tiploc TEXT NOT NULL,
    run_date TEXT NOT NULL,
    category TEXT NOT NULL,
    is_cancelled INTEGER NOT NULL DEFAULT 0,
    is_deleted INTEGER NOT NULL DEFAULT 0,
    last_ts INTEGER,
    PRIMARY KEY (main_rid, assoc_rid, tiploc, run_date)
);

CREATE TABLE IF NOT EXISTS feed_receipt (
    feed_type TEXT PRIMARY KEY,
    file_name TEXT NOT NULL,
    file_seq TEXT,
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
    reason_code TEXT NOT NULL,
    severity TEXT NOT NULL,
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
"#;

/// Initializes WAL mode, foreign keys, and the complete target SQLite DDL.
pub fn init_db(conn: &Connection) -> Result<()> {
    conn.execute_batch(TARGET_SCHEMA_DDL)
        .context("failed applying target SQLite schema DDL")
}

/// Returns the approximate allocated size of the SQLite database in bytes
/// (`page_count * page_size`).
pub fn db_size_bytes(conn: &Connection) -> Result<u64> {
    let page_count: u64 = conn.query_row("PRAGMA page_count;", [], |r| r.get(0))?;
    let page_size: u64 = conn.query_row("PRAGMA page_size;", [], |r| r.get(0))?;
    Ok(page_count.saturating_mul(page_size))
}

/// Summary of rows removed during retention pruning.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct PruneReport {
    pub applied_updates_retention_days: i64,
    pub applied_updates_deleted: usize,
    pub live_stops_deleted: usize,
    pub run_overrides_deleted: usize,
    pub service_aliases_deleted: usize,
    pub live_associations_deleted: usize,
    pub audit_events_deleted: usize,
    pub dead_letter_deleted: usize,
}

/// Prunes aged rows according to `11-target-schema.md` §4:
/// - `applied_updates`: 7 days (shrinks to 3 days when `db_bytes >= shrink_threshold_bytes`)
/// - `live_stops`, `run_overrides`, `service_aliases`, `live_associations`: 7 days
/// - `audit_events`, `dead_letter`: 30 days
pub fn prune_retention(
    conn: &Connection,
    now: DateTime<Utc>,
    shrink_threshold_bytes: u64,
) -> Result<PruneReport> {
    let db_bytes = db_size_bytes(conn)?;
    let applied_days = if db_bytes >= shrink_threshold_bytes {
        SHRUNK_APPLIED_UPDATES_RETENTION_DAYS
    } else {
        DEFAULT_APPLIED_UPDATES_RETENTION_DAYS
    };

    let applied_cutoff = (now - Duration::days(applied_days)).to_rfc3339();
    let live_cutoff_yymmdd = (now - Duration::days(DEFAULT_LIVE_RETENTION_DAYS))
        .format("%y%m%d")
        .to_string();
    let audit_cutoff = (now - Duration::days(DEFAULT_AUDIT_RETENTION_DAYS)).to_rfc3339();

    let applied_updates_deleted = conn.execute(
        "DELETE FROM applied_updates WHERE applied_at < ?1",
        params![applied_cutoff],
    )?;
    let live_stops_deleted = conn.execute(
        "DELETE FROM live_stops WHERE run_date < ?1",
        params![live_cutoff_yymmdd],
    )?;
    let run_overrides_deleted = conn.execute(
        "DELETE FROM run_overrides WHERE run_date < ?1",
        params![live_cutoff_yymmdd],
    )?;
    let service_aliases_deleted = conn.execute(
        "DELETE FROM service_aliases WHERE run_date < ?1",
        params![live_cutoff_yymmdd],
    )?;
    let live_associations_deleted = conn.execute(
        "DELETE FROM live_associations WHERE run_date < ?1",
        params![live_cutoff_yymmdd],
    )?;
    let audit_events_deleted = conn.execute(
        "DELETE FROM audit_events WHERE created_at < ?1",
        params![audit_cutoff],
    )?;
    let dead_letter_deleted = conn.execute(
        "DELETE FROM dead_letter WHERE created_at < ?1",
        params![audit_cutoff],
    )?;

    Ok(PruneReport {
        applied_updates_retention_days: applied_days,
        applied_updates_deleted,
        live_stops_deleted,
        run_overrides_deleted,
        service_aliases_deleted,
        live_associations_deleted,
        audit_events_deleted,
        dead_letter_deleted,
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use chrono::TimeZone;

    #[test]
    fn init_db_creates_all_target_tables_and_indexes() {
        let conn = Connection::open_in_memory().unwrap();
        init_db(&conn).unwrap();

        let expected_tables = [
            "tiploc_map",
            "journeys",
            "calling_points",
            "associations",
            "service_day",
            "service_aliases",
            "live_stops",
            "run_overrides",
            "live_associations",
            "feed_receipt",
            "kafka_offsets",
            "dead_letter",
            "applied_updates",
            "audit_events",
        ];

        for table in expected_tables {
            let count: i64 = conn
                .query_row(
                    "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name=?1",
                    params![table],
                    |r| r.get(0),
                )
                .unwrap();
            assert_eq!(count, 1, "missing table {table}");
        }

        // Verify journeys uses date_runs_from and NOT run_date
        let has_date_runs_from: i64 = conn
            .query_row(
                "SELECT COUNT(*) FROM pragma_table_info('journeys') WHERE name='date_runs_from'",
                [],
                |r| r.get(0),
            )
            .unwrap();
        let has_run_date: i64 = conn
            .query_row(
                "SELECT COUNT(*) FROM pragma_table_info('journeys') WHERE name='run_date'",
                [],
                |r| r.get(0),
            )
            .unwrap();
        assert_eq!(has_date_runs_from, 1);
        assert_eq!(has_run_date, 0);
    }

    #[test]
    fn prune_retention_respects_normal_and_shrunk_thresholds() {
        let conn = Connection::open_in_memory().unwrap();
        init_db(&conn).unwrap();

        let now = Utc.with_ymd_and_hms(2027, 1, 15, 12, 0, 0).unwrap();
        let old_5d = (now - Duration::days(5)).to_rfc3339();
        let old_10d = (now - Duration::days(10)).to_rfc3339();
        let old_40d = (now - Duration::days(40)).to_rfc3339();

        conn.execute(
            "INSERT INTO applied_updates (update_type, payload_json, applied_at) VALUES ('TS', '{}', ?1)",
            params![old_5d],
        )
        .unwrap();
        conn.execute(
            "INSERT INTO applied_updates (update_type, payload_json, applied_at) VALUES ('TS', '{}', ?1)",
            params![old_10d],
        )
        .unwrap();
        conn.execute(
            "INSERT INTO live_stops (service_guid, run_date, stop_key) VALUES ('G1', '270101', 'EUSTON| | | |')",
            [],
        )
        .unwrap();
        conn.execute(
            "INSERT INTO audit_events (reason_code, severity, created_at) VALUES ('stale_ts', 'info', ?1)",
            params![old_40d],
        )
        .unwrap();
        conn.execute(
            "INSERT INTO dead_letter (topic, partition, kafka_offset, reason, raw_payload, created_at) VALUES ('t', 0, 1, 'err', 'raw', ?1)",
            params![old_40d],
        )
        .unwrap();

        // High threshold -> 7-day retention keeps the 5-day row
        let report = prune_retention(&conn, now, u64::MAX).unwrap();
        assert_eq!(report.applied_updates_retention_days, 7);
        assert_eq!(report.applied_updates_deleted, 1);
        assert_eq!(report.live_stops_deleted, 1);
        assert_eq!(report.audit_events_deleted, 1);
        assert_eq!(report.dead_letter_deleted, 1);

        // Low threshold (0) -> shrinks to 3-day retention and removes the 5-day row
        let report2 = prune_retention(&conn, now, 0).unwrap();
        assert_eq!(report2.applied_updates_retention_days, 3);
        assert_eq!(report2.applied_updates_deleted, 1);
    }
}
