//! SQLite read views for `/board`, `/service`, `/service/alternatives`,
//! `/network`, `/network-map`, and `/pair`.
//!
//! Supports both the fresh target schema (`docs/data-accuracy/11-target-schema.md`)
//! and the KDD-008 legacy contract fixture schema. On the target schema:
//! - `wet` (working estimated times) are never exposed on the wire
//! - `platform_suppressed` is `platsup || cis_platsup`
//! - `planned_platform`, `call_kind`, `cancelled`, `deactivated`, `delayed`, and
//!   per-stop `can` are surfaced faithfully.

use crate::board_logic::{
    build_board_rows, checked_public_stops, classify_disruption_issue, event_tags_for,
    parse_event_tags, reached_and_next_crs, run_dates_of, scheduled_hhmm, select_board_calls,
    select_legacy_calls, service_date_of, service_delay_minutes, service_status, window_keys,
    AffectedServiceRef, AlternativeTrain, BoardMode, BoardRow, CheckedStop, DayRecordRow,
    DisruptionAlternativesAnswer, StoredStopRow, UpdateRow,
};
use crate::clock::LondonClock;
use crate::state::KnownStationRegistry;
use rusqlite::{params, Connection, OpenFlags};
use serde::Serialize;
use std::collections::{BTreeMap, HashMap, HashSet};
use std::fs;
use std::path::Path;

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct FailureBody {
    pub reason: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ServiceDetailStop {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub crs: Option<String>,
    pub public_arr: Option<String>,
    pub public_dep: Option<String>,
    pub forecast_arr: Option<String>,
    pub forecast_dep: Option<String>,
    pub platform: Option<String>,
    pub platform_suppressed: bool,
    pub train_length: Option<i64>,
    #[serde(skip_serializing_if = "std::ops::Not::not")]
    pub can: bool,
    #[serde(skip_serializing_if = "std::ops::Not::not")]
    pub delayed: bool,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ServiceUpdateRow {
    pub id: i64,
    pub update_type: String,
    pub event_tags: Vec<String>,
    pub applied_at: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ServiceDetailAnswer {
    pub service_guid: String,
    pub origin_crs: String,
    pub dest_crs: String,
    pub reached_crs: Option<String>,
    pub next_crs: Option<String>,
    pub scheduled_time: Option<String>,
    pub problem: bool,
    pub status_label: String,
    pub delay_minutes: Option<i32>,
    pub train_length: Option<i64>,
    pub stops: Vec<ServiceDetailStop>,
    pub updates: Vec<ServiceUpdateRow>,
    pub event_tags: Vec<String>,
    pub last_updated_at: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LegacyBoardAnswer {
    pub calendar_date: String,
    pub service_date: String,
    pub cutover: String,
    pub crs: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub to_crs: Option<String>,
    pub trains: Vec<BoardRow>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ServiceDayBoardAnswer {
    pub calendar_date: String,
    pub service_date: String,
    pub cutover: String,
    pub crs: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub to_crs: Option<String>,
    pub has_more_before: bool,
    pub has_more_after: bool,
    pub earlier_count: usize,
    pub applied_limit: usize,
    pub ceiling_cut: bool,
    pub trains: Vec<BoardRow>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct NetworkStop {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub crs: Option<String>,
    pub arr: Option<String>,
    pub dep: Option<String>,
    pub platform: Option<String>,
    pub platform_suppressed: bool,
    pub train_length: Option<i64>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct NetworkTrainRow {
    pub service_guid: String,
    pub origin_crs: String,
    pub dest_crs: String,
    pub reached_crs: Option<String>,
    pub next_crs: Option<String>,
    pub scheduled_time: Option<String>,
    pub problem: bool,
    pub status_label: String,
    pub delay_minutes: Option<i32>,
    pub stops: Vec<NetworkStop>,
    pub event_tags: Vec<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct RemovedTrain {
    pub service_guid: String,
    pub train_uid: String,
    pub event_tags: Vec<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct NetworkAnswer {
    pub calendar_date: String,
    pub trains: Vec<NetworkTrainRow>,
    pub generation: String,
    pub revision: i64,
    pub full: bool,
    pub removed: Vec<RemovedTrain>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PairTrainRow {
    pub service_guid: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub train_uid: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub cancellation_label: Option<String>,
    pub status: String,
    pub reached_crs: Option<String>,
    pub next_crs: Option<String>,
    pub issue: bool,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct StationPairAnswer {
    pub calendar_date: String,
    pub earlier_crs: String,
    pub later_crs: String,
    pub trains: Vec<PairTrainRow>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum SchemaKind {
    Target,
    Legacy,
}

#[derive(Debug, Clone)]
pub struct SchemaFlags {
    pub kind: SchemaKind,
    pub has_run_date_columns: bool,
    pub has_event_tags: bool,
    pub has_platform_suppressed: bool,
    pub has_train_length: bool,
    pub has_planned_platform: bool,
}

fn table_exists(conn: &Connection, name: &str) -> bool {
    conn.query_row(
        "SELECT 1 FROM sqlite_master WHERE type='table' AND name=?1",
        params![name],
        |_| Ok(()),
    )
    .is_ok()
}

fn table_columns(conn: &Connection, table: &str) -> HashSet<String> {
    let mut set = HashSet::new();
    let sql = format!("PRAGMA table_info({table})");
    if let Ok(mut stmt) = conn.prepare(&sql) {
        if let Ok(rows) = stmt.query_map([], |r| r.get::<_, String>(1)) {
            for col in rows.flatten() {
                set.insert(col);
            }
        }
    }
    set
}

pub fn open_reader(
    sqlite_path: &Path,
    forced_failure: Option<&str>,
) -> Result<(Connection, SchemaFlags), FailureBody> {
    if let Some(reason) = forced_failure {
        return Err(FailureBody {
            reason: reason.to_string(),
        });
    }
    if !sqlite_path.exists() {
        return Err(FailureBody {
            reason: "missing".to_string(),
        });
    }
    let conn = Connection::open_with_flags(
        sqlite_path,
        OpenFlags::SQLITE_OPEN_READ_ONLY | OpenFlags::SQLITE_OPEN_NO_MUTEX,
    )
    .map_err(|err| {
        let msg = err.to_string().to_lowercase();
        let reason = if msg.contains("locked") || msg.contains("busy") {
            "locked"
        } else if msg.contains("no such file") || msg.contains("unable to open") {
            "missing"
        } else {
            "locked"
        };
        FailureBody {
            reason: reason.to_string(),
        }
    })?;
    let _ = conn.busy_timeout(std::time::Duration::from_millis(5000));

    let flags = detect_schema(&conn).ok_or_else(|| FailureBody {
        reason: "older-schema".to_string(),
    })?;
    Ok((conn, flags))
}

fn detect_schema(conn: &Connection) -> Option<SchemaFlags> {
    for t in ["journeys", "calling_points", "service_day"] {
        if !table_exists(conn, t) {
            return None;
        }
    }
    let j_cols = table_columns(conn, "journeys");
    let cp_cols = table_columns(conn, "calling_points");
    let sd_cols = table_columns(conn, "service_day");
    let au_cols = table_columns(conn, "applied_updates");

    // Target schema (`11-target-schema.md`)
    if table_exists(conn, "live_stops")
        && table_exists(conn, "run_overrides")
        && sd_cols.contains("cancelled_by_stp")
    {
        return Some(SchemaFlags {
            kind: SchemaKind::Target,
            has_run_date_columns: true,
            has_event_tags: false,
            has_platform_suppressed: true,
            has_train_length: true,
            has_planned_platform: cp_cols.contains("planned_platform"),
        });
    }

    // Legacy contract schema (`KDD-008`)
    for col in ["service_guid", "train_uid", "toc", "status"] {
        if !j_cols.contains(col) {
            return None;
        }
    }
    for col in [
        "service_guid",
        "seq",
        "crs",
        "public_arr",
        "public_dep",
        "forecast_arr",
        "forecast_dep",
    ] {
        if !cp_cols.contains(col) {
            return None;
        }
    }
    for col in ["train_uid", "calendar_date", "service_guid", "cancelled"] {
        if !sd_cols.contains(col) {
            return None;
        }
    }
    if !table_exists(conn, "applied_updates") {
        return None;
    }

    let has_run_date_columns =
        cp_cols.contains("live_run_date") && au_cols.contains("update_run_date");
    Some(SchemaFlags {
        kind: SchemaKind::Legacy,
        has_run_date_columns,
        has_event_tags: au_cols.contains("event_tags"),
        has_platform_suppressed: cp_cols.contains("platform_suppressed"),
        has_train_length: cp_cols.contains("train_length"),
        has_planned_platform: cp_cols.contains("planned_platform"),
    })
}

fn read_day_records(
    conn: &Connection,
    flags: &SchemaFlags,
    crs: &str,
    run_dates: &[String],
) -> Vec<DayRecordRow> {
    if run_dates.is_empty() {
        return Vec::new();
    }
    let placeholders = run_dates
        .iter()
        .enumerate()
        .map(|(i, _)| format!("?{}", i + 2))
        .collect::<Vec<_>>()
        .join(", ");

    let sql = match flags.kind {
        SchemaKind::Target => format!(
            r#"SELECT sd.service_guid, sd.train_uid, sd.calendar_date,
                      CASE WHEN sd.cancelled_by_stp = 1 OR COALESCE(ro.cancelled, 0) = 1 THEN 1 ELSE 0 END,
                      COALESCE(j.origin_crs, ''), COALESCE(j.dest_crs, '')
               FROM service_day sd
               JOIN journeys j ON j.service_guid = sd.service_guid
               LEFT JOIN run_overrides ro
                 ON ro.service_guid = sd.service_guid AND ro.run_date = sd.calendar_date
               WHERE sd.calendar_date IN ({placeholders})
                 AND EXISTS (
                   SELECT 1 FROM calling_points cp
                   WHERE cp.service_guid = sd.service_guid AND cp.crs = ?1
                 )"#
        ),
        SchemaKind::Legacy => format!(
            r#"SELECT sd.service_guid, sd.train_uid, sd.calendar_date, sd.cancelled,
                      COALESCE(j.origin_crs, ''), COALESCE(j.dest_crs, '')
               FROM service_day sd
               JOIN journeys j ON j.service_guid = sd.service_guid
               WHERE sd.calendar_date IN ({placeholders})
                 AND EXISTS (
                   SELECT 1 FROM calling_points cp
                   WHERE cp.service_guid = sd.service_guid AND cp.crs = ?1
                 )"#
        ),
    };

    let mut params_vec: Vec<&dyn rusqlite::ToSql> = Vec::with_capacity(run_dates.len() + 1);
    params_vec.push(&crs);
    for rd in run_dates {
        params_vec.push(rd);
    }

    let mut out = Vec::new();
    if let Ok(mut stmt) = conn.prepare(&sql) {
        if let Ok(rows) = stmt.query_map(params_vec.as_slice(), |r| {
            Ok(DayRecordRow {
                service_guid: r.get(0)?,
                train_uid: r.get(1)?,
                run_date: r.get(2)?,
                cancelled: r.get::<_, i64>(3)? == 1,
                origin_crs: r.get(4)?,
                dest_crs: r.get(5)?,
            })
        }) {
            for row in rows.flatten() {
                out.push(row);
            }
        }
    }
    out
}

fn read_stops_for_guids(
    conn: &Connection,
    flags: &SchemaFlags,
    guids: &[String],
    run_date_filter: Option<&str>,
) -> Vec<StoredStopRow> {
    if guids.is_empty() {
        return Vec::new();
    }
    let unique: Vec<&str> = {
        let mut seen = HashSet::new();
        guids
            .iter()
            .map(String::as_str)
            .filter(|g| seen.insert(*g))
            .collect()
    };
    let placeholders = unique
        .iter()
        .enumerate()
        .map(|(i, _)| format!("?{}", i + 1))
        .collect::<Vec<_>>()
        .join(", ");

    let mut out = Vec::new();
    match flags.kind {
        SchemaKind::Target => {
            // Note: intentionally NEVER selects `arr_wet`/`dep_wet`/`pass_wet`!
            let rd_expr = if run_date_filter.is_some() {
                format!("AND ls.run_date = ?{}", unique.len() + 1)
            } else {
                String::new()
            };
            let planned_col = if flags.has_planned_platform {
                "cp.planned_platform"
            } else {
                "NULL"
            };
            let sql = format!(
                r#"SELECT cp.service_guid, cp.seq, cp.crs, cp.public_arr, cp.public_dep,
                          COALESCE(ls.arr_at, ls.arr_et),
                          COALESCE(ls.dep_at, ls.dep_et),
                          COALESCE(ls.platform, {planned_col}),
                          {planned_col},
                          CASE WHEN COALESCE(ls.platsup, 0) = 1 OR COALESCE(ls.cis_platsup, 0) = 1 THEN 1 ELSE 0 END,
                          ls.train_length,
                          ls.run_date,
                          COALESCE(ls.suppr, 0),
                          CASE WHEN COALESCE(ls.arr_delayed, 0) = 1 OR COALESCE(ls.dep_delayed, 0) = 1 THEN 1 ELSE 0 END
                   FROM calling_points cp
                   LEFT JOIN live_stops ls
                     ON ls.service_guid = cp.service_guid
                    AND ls.stop_key = cp.stop_key
                    {rd_expr}
                   WHERE cp.service_guid IN ({placeholders})
                   ORDER BY cp.service_guid, cp.seq"#
            );
            let mut params_vec: Vec<&dyn rusqlite::ToSql> = Vec::with_capacity(unique.len() + 1);
            for g in &unique {
                params_vec.push(g);
            }
            if let Some(ref rd) = run_date_filter {
                params_vec.push(rd);
            }
            if let Ok(mut stmt) = conn.prepare(&sql) {
                if let Ok(rows) = stmt.query_map(params_vec.as_slice(), |r| {
                    Ok(StoredStopRow {
                        service_guid: r.get(0)?,
                        seq: r.get(1)?,
                        crs: r.get(2)?,
                        public_arr: r.get(3)?,
                        public_dep: r.get(4)?,
                        forecast_arr: r.get(5)?,
                        forecast_dep: r.get(6)?,
                        platform: r.get(7)?,
                        planned_platform: r.get(8)?,
                        platform_suppressed: r.get::<_, i64>(9)? == 1,
                        train_length: r.get(10)?,
                        live_run_date: r.get(11)?,
                        can: r.get::<_, i64>(12)? == 1,
                        delayed: r.get::<_, i64>(13)? == 1,
                    })
                }) {
                    for row in rows.flatten() {
                        out.push(row);
                    }
                }
            }
        }
        SchemaKind::Legacy => {
            let live_rd_col = if flags.has_run_date_columns {
                "live_run_date"
            } else {
                "NULL"
            };
            let plat_sup_col = if flags.has_platform_suppressed {
                "COALESCE(platform_suppressed, 0)"
            } else {
                "0"
            };
            let len_col = if flags.has_train_length {
                "train_length"
            } else {
                "NULL"
            };
            let planned_col = if flags.has_planned_platform {
                "planned_platform"
            } else {
                "NULL"
            };
            let sql = format!(
                r#"SELECT service_guid, seq, crs, public_arr, public_dep,
                          forecast_arr, forecast_dep, platform, {planned_col},
                          {plat_sup_col}, {len_col}, {live_rd_col}
                   FROM calling_points
                   WHERE service_guid IN ({placeholders})
                   ORDER BY service_guid, seq"#
            );
            let params_vec: Vec<&dyn rusqlite::ToSql> =
                unique.iter().map(|g| g as &dyn rusqlite::ToSql).collect();
            if let Ok(mut stmt) = conn.prepare(&sql) {
                if let Ok(rows) = stmt.query_map(params_vec.as_slice(), |r| {
                    Ok(StoredStopRow {
                        service_guid: r.get(0)?,
                        seq: r.get(1)?,
                        crs: r.get(2)?,
                        public_arr: r.get(3)?,
                        public_dep: r.get(4)?,
                        forecast_arr: r.get(5)?,
                        forecast_dep: r.get(6)?,
                        platform: r.get(7)?,
                        planned_platform: r.get(8)?,
                        platform_suppressed: r.get::<_, i64>(9)? == 1,
                        train_length: r.get(10)?,
                        live_run_date: r.get(11)?,
                        can: false,
                        delayed: false,
                    })
                }) {
                    for row in rows.flatten() {
                        out.push(row);
                    }
                }
            }
        }
    }
    out
}

fn read_updates_for_guids(
    conn: &Connection,
    flags: &SchemaFlags,
    guids: &[String],
) -> Vec<UpdateRow> {
    if guids.is_empty() {
        return Vec::new();
    }
    let unique: Vec<&str> = {
        let mut seen = HashSet::new();
        guids
            .iter()
            .map(String::as_str)
            .filter(|g| seen.insert(*g))
            .collect()
    };
    let placeholders = unique
        .iter()
        .enumerate()
        .map(|(i, _)| format!("?{}", i + 1))
        .collect::<Vec<_>>()
        .join(", ");

    let (run_date_col, tags_col) = match flags.kind {
        SchemaKind::Target => ("run_date", "NULL"),
        SchemaKind::Legacy => (
            if flags.has_run_date_columns {
                "update_run_date"
            } else {
                "NULL"
            },
            if flags.has_event_tags {
                "event_tags"
            } else {
                "NULL"
            },
        ),
    };

    let sql = format!(
        r#"SELECT id, service_guid, update_type, {run_date_col}, {tags_col}, applied_at
           FROM applied_updates
           WHERE service_guid IN ({placeholders})
           ORDER BY id ASC"#
    );
    let params_vec: Vec<&dyn rusqlite::ToSql> =
        unique.iter().map(|g| g as &dyn rusqlite::ToSql).collect();

    let mut out = Vec::new();
    if let Ok(mut stmt) = conn.prepare(&sql) {
        if let Ok(rows) = stmt.query_map(params_vec.as_slice(), |r| {
            Ok(UpdateRow {
                id: r.get(0)?,
                service_guid: r.get(1)?,
                update_type: r.get(2)?,
                update_run_date: r.get(3)?,
                event_tags: r.get(4)?,
                applied_at: r.get(5)?,
            })
        }) {
            for row in rows.flatten() {
                out.push(row);
            }
        }
    }

    // Target schema also encodes deactivation on `run_overrides`.
    if flags.kind == SchemaKind::Target {
        let ov_sql = format!(
            r#"SELECT service_guid, run_date, deactivated FROM run_overrides
               WHERE service_guid IN ({placeholders}) AND deactivated = 1"#
        );
        if let Ok(mut stmt) = conn.prepare(&ov_sql) {
            if let Ok(rows) = stmt.query_map(params_vec.as_slice(), |r| {
                Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?))
            }) {
                for (guid, rd) in rows.flatten() {
                    out.push(UpdateRow {
                        id: 0,
                        service_guid: guid,
                        update_type: "deactivated".to_string(),
                        update_run_date: Some(rd),
                        event_tags: None,
                        applied_at: String::new(),
                    });
                }
            }
        }
    }

    out
}

pub enum BoardOutcome {
    Legacy(LegacyBoardAnswer),
    ServiceDay(ServiceDayBoardAnswer),
    UnknownCrs,
    UnknownToCrs,
    Failure(FailureBody),
}

#[allow(clippy::too_many_arguments)]
pub fn build_board_answer(
    sqlite_path: &Path,
    forced_failure: Option<&str>,
    clock: &dyn LondonClock,
    known_stations: &KnownStationRegistry,
    cutover: &str,
    crs: &str,
    to_crs: Option<&str>,
    service_day: Option<(Option<BoardMode>, Option<&str>, Option<&str>, Option<usize>)>,
) -> BoardOutcome {
    let (conn, flags) = match open_reader(sqlite_path, forced_failure) {
        Ok(pair) => pair,
        Err(body) => return BoardOutcome::Failure(body),
    };
    let calendar_date = clock.calendar_yymmdd();
    let now_hhmm = clock.now_hhmm();

    if service_day.is_none() {
        let day_records =
            read_day_records(&conn, &flags, crs, std::slice::from_ref(&calendar_date));
        let guids: Vec<String> = day_records.iter().map(|r| r.service_guid.clone()).collect();
        let stops = read_stops_for_guids(&conn, &flags, &guids, Some(&calendar_date));
        let calls = select_legacy_calls(
            &day_records,
            &stops,
            crs,
            to_crs,
            &calendar_date,
            cutover,
            flags.has_run_date_columns,
        );
        let selected_guids: Vec<String> = calls.iter().map(|c| c.service_guid.clone()).collect();
        let updates = read_updates_for_guids(&conn, &flags, &selected_guids);
        let trains = build_board_rows(
            &calls,
            &stops,
            &updates,
            &now_hhmm,
            flags.has_run_date_columns,
            false,
            None,
        );
        return BoardOutcome::Legacy(LegacyBoardAnswer {
            calendar_date: calendar_date.clone(),
            service_date: calendar_date,
            cutover: cutover.to_string(),
            crs: crs.to_string(),
            to_crs: to_crs.map(str::to_string),
            trains,
        });
    }

    let (mode, after, before, limit) = service_day.unwrap();
    let path_str = sqlite_path.to_string_lossy();
    if !known_stations.is_known(&conn, &path_str, crs) {
        return BoardOutcome::UnknownCrs;
    }
    if to_crs
        .map(|tc| !known_stations.is_known(&conn, &path_str, tc))
        .unwrap_or(false)
    {
        return BoardOutcome::UnknownToCrs;
    }

    let service_date = service_date_of(&calendar_date, &now_hhmm, cutover);
    let run_dates = run_dates_of(&service_date);
    let day_records = read_day_records(&conn, &flags, crs, &run_dates);
    let guids: Vec<String> = day_records.iter().map(|r| r.service_guid.clone()).collect();
    let stops = read_stops_for_guids(&conn, &flags, &guids, None);
    let window = window_keys(after, before, cutover);
    let selection = select_board_calls(
        &day_records,
        &stops,
        crs,
        to_crs,
        mode,
        window,
        limit,
        &service_date,
        cutover,
        flags.has_run_date_columns,
    );
    let selected_guids: Vec<String> = selection
        .rows
        .iter()
        .map(|c| c.service_guid.clone())
        .collect();
    let updates = read_updates_for_guids(&conn, &flags, &selected_guids);
    let trains = build_board_rows(
        &selection.rows,
        &stops,
        &updates,
        &now_hhmm,
        flags.has_run_date_columns,
        true,
        mode,
    );

    BoardOutcome::ServiceDay(ServiceDayBoardAnswer {
        calendar_date,
        service_date,
        cutover: cutover.to_string(),
        crs: crs.to_string(),
        to_crs: to_crs.map(str::to_string),
        has_more_before: selection.has_more_before,
        has_more_after: selection.has_more_after,
        earlier_count: selection.earlier_count,
        applied_limit: selection.applied_limit,
        ceiling_cut: selection.ceiling_cut,
        trains,
    })
}

pub enum ServiceOutcome {
    Ok(ServiceDetailAnswer),
    NotFound,
    Failure(FailureBody),
}

pub fn build_service_detail_answer(
    sqlite_path: &Path,
    forced_failure: Option<&str>,
    clock: &dyn LondonClock,
    service_guid: &str,
    run_date: Option<&str>,
) -> ServiceOutcome {
    let (conn, flags) = match open_reader(sqlite_path, forced_failure) {
        Ok(pair) => pair,
        Err(body) => return ServiceOutcome::Failure(body),
    };

    let journey: Option<(String, String, String, String)> = match flags.kind {
        SchemaKind::Target => conn
            .query_row(
                "SELECT service_guid, COALESCE(train_status,''), COALESCE(origin_crs,''), COALESCE(dest_crs,'') \
                 FROM journeys WHERE service_guid = ?1",
                params![service_guid],
                |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?, r.get(3)?)),
            )
            .ok(),
        SchemaKind::Legacy => conn
            .query_row(
                "SELECT service_guid, COALESCE(status,''), COALESCE(origin_crs,''), COALESCE(dest_crs,'') \
                 FROM journeys WHERE service_guid = ?1",
                params![service_guid],
                |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?, r.get(3)?)),
            )
            .ok(),
    };
    let Some((guid, status, origin_crs, dest_crs)) = journey else {
        return ServiceOutcome::NotFound;
    };

    let stored = read_stops_for_guids(&conn, &flags, &[guid.clone()], run_date);
    let all_updates = read_updates_for_guids(&conn, &flags, &[guid.clone()]);
    let updates: Vec<UpdateRow> = all_updates
        .into_iter()
        .filter(|u| run_date.is_none() || u.update_run_date.as_deref() == run_date)
        .collect();

    let (cancelled, deactivated_override) = match (flags.kind, run_date) {
        (SchemaKind::Target, Some(rd)) => {
            let can_stp: i64 = conn
                .query_row(
                    "SELECT cancelled_by_stp FROM service_day WHERE service_guid = ?1 AND calendar_date = ?2 LIMIT 1",
                    params![guid, rd],
                    |r| r.get(0),
                )
                .unwrap_or(0);
            let ov: (i64, i64) = conn
                .query_row(
                    "SELECT cancelled, deactivated FROM run_overrides WHERE service_guid = ?1 AND run_date = ?2 LIMIT 1",
                    params![guid, rd],
                    |r| Ok((r.get(0)?, r.get(1)?)),
                )
                .unwrap_or((0, 0));
            (can_stp == 1 || ov.0 == 1, ov.1 == 1)
        }
        (SchemaKind::Legacy, Some(rd)) => {
            let can: i64 = conn
                .query_row(
                    "SELECT cancelled FROM service_day WHERE service_guid = ?1 AND calendar_date = ?2 LIMIT 1",
                    params![guid, rd],
                    |r| r.get(0),
                )
                .unwrap_or(0);
            (can == 1, false)
        }
        _ => (false, false),
    };

    let now_hhmm = clock.now_hhmm();
    let stops: Vec<CheckedStop> =
        checked_public_stops(&stored, run_date, flags.has_run_date_columns);
    let (reached_crs, next_crs) = reached_and_next_crs(&stops, &now_hhmm);
    let deactivated = match run_date {
        None => status == "deactivated" || deactivated_override,
        Some(rd) => deactivated_override || crate::board_logic::deactivated_on(&updates, rd),
    };
    let delay_minutes = service_delay_minutes(&stops);
    let any_delayed = stops.iter().any(|s| s.delayed);
    let (status_label, problem) =
        service_status(cancelled, deactivated, delay_minutes, any_delayed);
    let train_length = stops.iter().rev().find_map(|s| s.train_length);
    let last_updated_at = updates
        .iter()
        .filter(|u| !u.applied_at.is_empty())
        .map(|u| u.applied_at.as_str())
        .max()
        .map(str::to_string);

    let detail_updates: Vec<ServiceUpdateRow> = updates
        .iter()
        .filter(|u| u.id != 0)
        .map(|u| ServiceUpdateRow {
            id: u.id,
            update_type: u.update_type.clone(),
            event_tags: parse_event_tags(u.event_tags.as_deref()),
            applied_at: u.applied_at.clone(),
        })
        .collect();

    ServiceOutcome::Ok(ServiceDetailAnswer {
        service_guid: guid,
        origin_crs,
        dest_crs,
        reached_crs,
        next_crs,
        scheduled_time: scheduled_hhmm(&stops, &now_hhmm),
        problem,
        status_label: status_label.to_string(),
        delay_minutes,
        train_length,
        stops: stops
            .into_iter()
            .map(|s| ServiceDetailStop {
                crs: s.crs,
                public_arr: s.public_arr,
                public_dep: s.public_dep,
                forecast_arr: s.forecast_arr,
                forecast_dep: s.forecast_dep,
                platform: s.platform,
                platform_suppressed: s.platform_suppressed,
                train_length: s.train_length,
                can: s.can,
                delayed: s.delayed,
            })
            .collect(),
        updates: detail_updates,
        event_tags: event_tags_for(&updates, run_date),
        last_updated_at,
    })
}

pub fn build_service_alternatives_answer(
    sqlite_path: &Path,
    forced_failure: Option<&str>,
    clock: &dyn LondonClock,
    known_stations: &KnownStationRegistry,
    cutover: &str,
    guid: &str,
    run_date: Option<&str>,
    origin_override: Option<&str>,
    dest_override: Option<&str>,
) -> Result<Option<DisruptionAlternativesAnswer>, FailureBody> {
    let detail = match build_service_detail_answer(sqlite_path, forced_failure, clock, guid, run_date)
    {
        ServiceOutcome::Ok(d) => d,
        ServiceOutcome::NotFound => return Ok(None),
        ServiceOutcome::Failure(f) => return Err(f),
    };
    let effective_origin = origin_override.unwrap_or(&detail.origin_crs);
    let effective_dest = dest_override.unwrap_or(&detail.dest_crs);
    let rd = run_date.unwrap_or("").to_string();
    let affected = AffectedServiceRef {
        guid: guid.to_string(),
        run_date: rd.clone(),
    };
    let issue = classify_disruption_issue(
        detail.status_label == "cancelled",
        false,
        detail.delay_minutes.unwrap_or(0),
    );
    let Some(issue) = issue else {
        return Ok(Some(DisruptionAlternativesAnswer {
            issue: None,
            affected_service: affected,
            alternatives: Vec::new(),
        }));
    };

    let board = build_board_answer(
        sqlite_path,
        forced_failure,
        clock,
        known_stations,
        cutover,
        effective_origin,
        Some(effective_dest),
        None,
    );
    let mut alternatives: Vec<AlternativeTrain> = match board {
        BoardOutcome::Legacy(ans) => ans
            .trains
            .into_iter()
            .filter(|t| {
                let g = t.service_guid.as_deref().unwrap_or("");
                !(g == guid && t.run_date == rd) && t.status_label != "cancelled"
            })
            .map(|t| AlternativeTrain {
                guid: t.service_guid.unwrap_or_default(),
                run_date: t.run_date,
                origin_crs: effective_origin.to_string(),
                destination_crs: effective_dest.to_string(),
                scheduled_departure: t.board.public_dep.unwrap_or_default(),
                expected_departure: t.board.forecast_dep,
                platform: t.board.platform,
                delay_minutes: t.delay_minutes.unwrap_or(0),
            })
            .collect(),
        _ => Vec::new(),
    };
    alternatives.sort_by(|a, b| {
        let ta = a
            .expected_departure
            .as_deref()
            .unwrap_or(&a.scheduled_departure);
        let tb = b
            .expected_departure
            .as_deref()
            .unwrap_or(&b.scheduled_departure);
        ta.cmp(tb)
    });
    alternatives.truncate(5);

    Ok(Some(DisruptionAlternativesAnswer {
        issue: Some(issue),
        affected_service: affected,
        alternatives,
    }))
}

pub fn build_network_answer(
    sqlite_path: &Path,
    forced_failure: Option<&str>,
    clock: &dyn LondonClock,
    since: Option<i64>,
    generation_req: Option<&str>,
) -> Result<NetworkAnswer, FailureBody> {
    let (conn, flags) = open_reader(sqlite_path, forced_failure)?;
    let calendar_date = clock.calendar_yymmdd();
    let now_hhmm = clock.now_hhmm();
    let generation = format!("{calendar_date}-rs");
    let full = since.is_none() || generation_req.map(|g| g != generation).unwrap_or(false);

    let mut journeys: Vec<(String, String, String, String, String)> = Vec::new();
    let j_sql = match flags.kind {
        SchemaKind::Target => {
            "SELECT service_guid, train_uid, COALESCE(train_status,''), COALESCE(origin_crs,''), COALESCE(dest_crs,'') \
             FROM journeys WHERE toc = 'LM'"
        }
        SchemaKind::Legacy => {
            "SELECT service_guid, train_uid, COALESCE(status,''), COALESCE(origin_crs,''), COALESCE(dest_crs,'') \
             FROM journeys WHERE toc = 'LM'"
        }
    };
    if let Ok(mut stmt) = conn.prepare(j_sql) {
        if let Ok(rows) = stmt.query_map([], |r| {
            Ok((r.get(0)?, r.get(1)?, r.get(2)?, r.get(3)?, r.get(4)?))
        }) {
            for row in rows.flatten() {
                journeys.push(row);
            }
        }
    }
    let guids: Vec<String> = journeys.iter().map(|j| j.0.clone()).collect();
    let stops = read_stops_for_guids(&conn, &flags, &guids, Some(&calendar_date));
    let mut stops_by_guid: HashMap<String, Vec<StoredStopRow>> = HashMap::new();
    for s in stops {
        stops_by_guid
            .entry(s.service_guid.clone())
            .or_default()
            .push(s);
    }
    let updates = read_updates_for_guids(&conn, &flags, &guids);
    let mut updates_by_guid: HashMap<String, Vec<UpdateRow>> = HashMap::new();
    for u in updates {
        updates_by_guid
            .entry(u.service_guid.clone())
            .or_default()
            .push(u);
    }

    let mut trains = Vec::new();
    let mut removed = Vec::new();
    for (guid, uid, status, origin_crs, dest_crs) in journeys {
        let day_can: Option<i64> = match flags.kind {
            SchemaKind::Target => conn
                .query_row(
                    "SELECT cancelled_by_stp FROM service_day WHERE train_uid = ?1 AND calendar_date = ?2 AND service_guid = ?3",
                    params![uid, calendar_date, guid],
                    |r| r.get(0),
                )
                .ok(),
            SchemaKind::Legacy => conn
                .query_row(
                    "SELECT cancelled FROM service_day WHERE train_uid = ?1 AND calendar_date = ?2 AND service_guid = ?3",
                    params![uid, calendar_date, guid],
                    |r| r.get(0),
                )
                .ok(),
        };
        let Some(cancelled_flag) = day_can else {
            continue;
        };
        let row_updates = updates_by_guid
            .get(guid.as_str())
            .map(Vec::as_slice)
            .unwrap_or(&[]);
        if cancelled_flag == 1 {
            removed.push(RemovedTrain {
                service_guid: guid,
                train_uid: uid,
                event_tags: event_tags_for(row_updates, Some(&calendar_date)),
            });
            continue;
        }
        let raw_stops = stops_by_guid
            .get(guid.as_str())
            .map(Vec::as_slice)
            .unwrap_or(&[]);
        let checked = checked_public_stops(raw_stops, Some(&calendar_date), flags.has_run_date_columns);
        let (reached_crs, next_crs) = reached_and_next_crs(&checked, &now_hhmm);
        let delay_minutes = service_delay_minutes(&checked);
        let any_delayed = checked.iter().any(|s| s.delayed);
        let deactivated = status == "deactivated"
            || crate::board_logic::deactivated_on(row_updates, &calendar_date);
        let (status_label, problem) = service_status(false, deactivated, delay_minutes, any_delayed);
        let net_stops = checked
            .iter()
            .map(|s| NetworkStop {
                crs: s.crs.clone(),
                arr: s.forecast_arr.clone().or_else(|| s.public_arr.clone()),
                dep: s.forecast_dep.clone().or_else(|| s.public_dep.clone()),
                platform: s.platform.clone(),
                platform_suppressed: s.platform_suppressed,
                train_length: s.train_length,
            })
            .collect();

        trains.push(NetworkTrainRow {
            service_guid: guid,
            origin_crs,
            dest_crs,
            reached_crs,
            next_crs,
            scheduled_time: scheduled_hhmm(&checked, &now_hhmm),
            problem,
            status_label: status_label.to_string(),
            delay_minutes,
            stops: net_stops,
            event_tags: event_tags_for(row_updates, Some(&calendar_date)),
        });
    }

    Ok(NetworkAnswer {
        calendar_date,
        trains,
        generation,
        revision: since.unwrap_or(0),
        full,
        removed,
    })
}

pub fn build_station_pair_answer(
    sqlite_path: &Path,
    forced_failure: Option<&str>,
    clock: &dyn LondonClock,
    earlier_crs: &str,
    later_crs: &str,
) -> Result<StationPairAnswer, FailureBody> {
    let (conn, flags) = open_reader(sqlite_path, forced_failure)?;
    let calendar_date = clock.calendar_yymmdd();
    let now_hhmm = clock.now_hhmm();

    let mut journeys: Vec<(String, String, String)> = Vec::new();
    let j_sql = match flags.kind {
        SchemaKind::Target => {
            "SELECT service_guid, train_uid, COALESCE(train_status,'') FROM journeys WHERE toc = 'LM'"
        }
        SchemaKind::Legacy => {
            "SELECT service_guid, train_uid, COALESCE(status,'') FROM journeys WHERE toc = 'LM'"
        }
    };
    if let Ok(mut stmt) = conn.prepare(j_sql) {
        if let Ok(rows) = stmt.query_map([], |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?))) {
            for row in rows.flatten() {
                journeys.push(row);
            }
        }
    }

    let guids: Vec<String> = journeys.iter().map(|j| j.0.clone()).collect();
    let stops = read_stops_for_guids(&conn, &flags, &guids, Some(&calendar_date));
    let mut stops_by_guid: BTreeMap<String, Vec<StoredStopRow>> = BTreeMap::new();
    for s in stops {
        stops_by_guid
            .entry(s.service_guid.clone())
            .or_default()
            .push(s);
    }

    let mut trains = Vec::new();
    for (guid, uid, status) in journeys {
        let raw_stops = stops_by_guid
            .get(guid.as_str())
            .map(Vec::as_slice)
            .unwrap_or(&[]);
        let earlier_pos = raw_stops
            .iter()
            .position(|s| s.crs.as_deref() == Some(earlier_crs));
        let later_pos = raw_stops
            .iter()
            .position(|s| s.crs.as_deref() == Some(later_crs));
        let (Some(e), Some(l)) = (earlier_pos, later_pos) else {
            continue;
        };
        if e >= l {
            continue;
        }
        let day_can: Option<i64> = match flags.kind {
            SchemaKind::Target => conn
                .query_row(
                    "SELECT cancelled_by_stp FROM service_day WHERE train_uid = ?1 AND calendar_date = ?2 AND service_guid = ?3",
                    params![uid, calendar_date, guid],
                    |r| r.get(0),
                )
                .ok(),
            SchemaKind::Legacy => conn
                .query_row(
                    "SELECT cancelled FROM service_day WHERE train_uid = ?1 AND calendar_date = ?2 AND service_guid = ?3",
                    params![uid, calendar_date, guid],
                    |r| r.get(0),
                )
                .ok(),
        };
        match day_can {
            Some(0) => {
                let checked = checked_public_stops(
                    raw_stops,
                    Some(&calendar_date),
                    flags.has_run_date_columns,
                );
                let (reached_crs, next_crs) = reached_and_next_crs(&checked, &now_hhmm);
                let delay = service_delay_minutes(&checked);
                let any_delayed = checked.iter().any(|s| s.delayed);
                let (label, problem) =
                    service_status(false, status == "deactivated", delay, any_delayed);
                trains.push(PairTrainRow {
                    service_guid: Some(guid),
                    train_uid: None,
                    cancellation_label: None,
                    status: label.to_string(),
                    reached_crs,
                    next_crs,
                    issue: problem,
                });
            }
            Some(1) => {
                trains.push(PairTrainRow {
                    service_guid: None,
                    train_uid: Some(uid),
                    cancellation_label: Some("cancelled".to_string()),
                    status: "cancelled".to_string(),
                    reached_crs: None,
                    next_crs: None,
                    issue: true,
                });
            }
            _ => {}
        }
    }

    Ok(StationPairAnswer {
        calendar_date,
        earlier_crs: earlier_crs.to_string(),
        later_crs: later_crs.to_string(),
        trains,
    })
}

pub fn read_network_map(
    sqlite_path: &Path,
    override_path: Option<&Path>,
) -> Result<serde_json::Value, FailureBody> {
    let candidate = match override_path {
        Some(p) => p.to_path_buf(),
        None => sqlite_path
            .parent()
            .unwrap_or_else(|| Path::new("."))
            .join("network-schematic.json"),
    };
    if !candidate.exists() {
        return Err(FailureBody {
            reason: "missing".to_string(),
        });
    }
    let text = fs::read_to_string(&candidate).map_err(|_| FailureBody {
        reason: "locked".to_string(),
    })?;
    serde_json::from_str(&text).map_err(|_| FailureBody {
        reason: "older-schema".to_string(),
    })
}
