//! Pure domain logic for `/board`, `/service`, and `/service/alternatives`.
//!
//! Ported from the KDD-008 TypeScript implementation (`publicCall.ts`, `serviceDay.ts`,
//! `validators.ts`, `stopTime.ts`, `liveOverlay.ts`, `boardPipeline.ts`,
//! `disruptionAlternatives.ts`) with Release 0.7.8 accuracy rules:
//! - hides `wet` (working estimated times never exposed on the wire)
//! - ORs `platsup || cis_platsup`
//! - surfaces `cancelled`, `deactivated`, `delayed`, per-stop `can`, `planned_platform`

use chrono::NaiveDate;
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, HashMap, HashSet};

pub const DEFAULT_CUTOVER: &str = "0400";
pub const DAY_MINUTES: i32 = 1440;
pub const ROW_CEILING: usize = 200;
pub const NEXT_CALLS_MAX: usize = 3;
pub const HEAVILY_DELAYED_THRESHOLD_MINUTES: i32 = 10;

// ---------------------------------------------------------------------------
// Time & service-day helpers
// ---------------------------------------------------------------------------

pub fn is_hhmm(value: &str) -> bool {
    let b = value.as_bytes();
    if b.len() != 4 || !b.iter().all(|c| c.is_ascii_digit()) {
        return false;
    }
    let hh = (b[0] - b'0') * 10 + (b[1] - b'0');
    let mm = (b[2] - b'0') * 10 + (b[3] - b'0');
    hh <= 23 && mm <= 59
}

pub fn minutes_of(hhmm: &str) -> i32 {
    let hh: i32 = hhmm.get(0..2).and_then(|s| s.parse().ok()).unwrap_or(0);
    let mm: i32 = hhmm.get(2..4).and_then(|s| s.parse().ok()).unwrap_or(0);
    hh * 60 + mm
}

pub fn parse_cutover(raw: Option<&str>, mut warn: impl FnMut(&str)) -> String {
    let Some(raw) = raw else {
        return DEFAULT_CUTOVER.to_string();
    };
    if raw.len() == 5 && raw.as_bytes()[2] == b':' {
        let joined = format!("{}{}", &raw[0..2], &raw[3..5]);
        if is_hhmm(&joined) {
            return joined;
        }
    }
    if is_hhmm(raw) {
        return raw.to_string();
    }
    warn("BOARD_CUTOVER is not HH:MM or HHMM; using 0400");
    DEFAULT_CUTOVER.to_string()
}

pub fn parse_yymmdd(yymmdd: &str) -> Option<NaiveDate> {
    if yymmdd.len() != 6 || !yymmdd.bytes().all(|b| b.is_ascii_digit()) {
        return None;
    }
    let yy: i32 = yymmdd[0..2].parse().ok()?;
    let mm: u32 = yymmdd[2..4].parse().ok()?;
    let dd: u32 = yymmdd[4..6].parse().ok()?;
    NaiveDate::from_ymd_opt(2000 + yy, mm, dd)
}

pub fn format_yymmdd(date: NaiveDate) -> String {
    date.format("%y%m%d").to_string()
}

pub fn add_days(yymmdd: &str, days: i64) -> String {
    let Some(d) = parse_yymmdd(yymmdd) else {
        return yymmdd.to_string();
    };
    let next = d + chrono::Duration::days(days);
    format_yymmdd(next)
}

fn day_number(yymmdd: &str) -> i64 {
    let epoch = NaiveDate::from_ymd_opt(1970, 1, 1).unwrap();
    parse_yymmdd(yymmdd)
        .map(|d| (d - epoch).num_days())
        .unwrap_or(0)
}

pub fn service_date_of(calendar_date: &str, now_hhmm: &str, cutover: &str) -> String {
    if minutes_of(now_hhmm) < minutes_of(cutover) {
        add_days(calendar_date, -1)
    } else {
        calendar_date.to_string()
    }
}

pub fn run_dates_of(service_date: &str) -> [String; 3] {
    [
        add_days(service_date, -1),
        service_date.to_string(),
        add_days(service_date, 1),
    ]
}

pub fn service_day_key(hhmm: &str, cutover: &str) -> i32 {
    (minutes_of(hhmm) - minutes_of(cutover) + DAY_MINUTES) % DAY_MINUTES
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct KeyWindow {
    pub start: i32,
    pub end: Option<i32>,
}

pub fn window_keys(after: Option<&str>, before: Option<&str>, cutover: &str) -> KeyWindow {
    let start = after.map(|a| service_day_key(a, cutover)).unwrap_or(0);
    let end = before.map(|b| {
        if b == cutover {
            DAY_MINUTES
        } else {
            service_day_key(b, cutover)
        }
    });
    KeyWindow { start, end }
}

pub fn in_window(effective_key: i32, window: KeyWindow) -> bool {
    effective_key >= window.start && window.end.map(|e| effective_key < e).unwrap_or(true)
}

pub fn in_service_day(run_date: &str, physical_minutes: i32, service_date: &str, cutover: &str) -> bool {
    let absolute = day_number(run_date) * (DAY_MINUTES as i64) + (physical_minutes as i64);
    let start = day_number(service_date) * (DAY_MINUTES as i64) + (minutes_of(cutover) as i64);
    absolute >= start && absolute < start + (DAY_MINUTES as i64)
}

pub fn delay_at_call(scheduled_hhmm: &str, expected_hhmm: Option<&str>, cancelled: bool) -> i32 {
    if cancelled {
        return 0;
    }
    let Some(expected) = expected_hhmm else {
        return 0;
    };
    let mut delta = minutes_of(expected) - minutes_of(scheduled_hhmm);
    if delta > DAY_MINUTES / 2 {
        delta -= DAY_MINUTES;
    }
    if delta < -DAY_MINUTES / 2 {
        delta += DAY_MINUTES;
    }
    delta.max(0)
}

pub fn effective_key(scheduled_hhmm: &str, delay: i32, cutover: &str) -> i32 {
    service_day_key(scheduled_hhmm, cutover) + delay
}

// ---------------------------------------------------------------------------
// Validators (`BR2.1` to `BR2.6`, `BR7.1`)
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum BoardMode {
    Departures,
    Arrivals,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum BoardParams {
    Legacy {
        crs: String,
        to_crs: Option<String>,
    },
    ServiceDay {
        crs: String,
        to_crs: Option<String>,
        mode: Option<BoardMode>,
        after: Option<String>,
        before: Option<String>,
        limit: Option<usize>,
    },
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ServiceParams {
    pub guid: String,
    pub run_date: Option<String>,
}

fn is_crs(value: &str) -> bool {
    value.len() == 3 && value.bytes().all(|b| b.is_ascii_uppercase())
}

fn is_limit(value: &str) -> bool {
    let b = value.as_bytes();
    !b.is_empty()
        && b.len() <= 9
        && (b'1'..=b'9').contains(&b[0])
        && b[1..].iter().all(|c| c.is_ascii_digit())
}

fn is_run_date(value: &str) -> bool {
    value.len() == 6 && value.bytes().all(|b| b.is_ascii_digit())
}

pub fn validate_board_params(
    params: &HashMap<String, String>,
    cutover: &str,
) -> Result<BoardParams, &'static str> {
    let crs = params
        .get("crs")
        .map(|s| s.trim())
        .unwrap_or("")
        .to_string();
    let to_crs = params
        .get("toCrs")
        .map(|s| s.trim())
        .filter(|s| !s.is_empty())
        .map(str::to_string);

    let service_day = ["mode", "after", "before", "limit"]
        .iter()
        .any(|k| params.contains_key(*k));

    if !service_day {
        if crs.is_empty() {
            return Err("crs required");
        }
        return Ok(BoardParams::Legacy { crs, to_crs });
    }

    if crs.is_empty() {
        return Err("crs required");
    }
    if !is_crs(&crs) {
        return Err("crs must be three upper-case letters");
    }
    if let Some(ref tc) = to_crs {
        if !is_crs(tc) {
            return Err("toCrs must be three upper-case letters");
        }
        if tc == &crs {
            return Err("toCrs must differ from crs");
        }
    }

    let mode = match params.get("mode").map(String::as_str) {
        None => None,
        Some("departures") => Some(BoardMode::Departures),
        Some("arrivals") => Some(BoardMode::Arrivals),
        Some(_) => return Err("invalid mode"),
    };

    let after = params.get("after").cloned();
    let before = params.get("before").cloned();
    if let Some(ref a) = after {
        if !is_hhmm(a) {
            return Err("after must be HHMM");
        }
    }
    if let Some(ref b) = before {
        if !is_hhmm(b) {
            return Err("before must be HHMM");
        }
    }
    if let (Some(ref a), Some(ref b)) = (&after, &before) {
        let w = window_keys(Some(a), Some(b), cutover);
        if let Some(end) = w.end {
            if w.start > end {
                return Err("after must not be later than before");
            }
        }
    }

    let limit = match params.get("limit") {
        None => None,
        Some(raw) => {
            if !is_limit(raw) {
                return Err("limit must be a whole number from 1");
            }
            Some(raw.parse::<usize>().unwrap())
        }
    };

    Ok(BoardParams::ServiceDay {
        crs,
        to_crs,
        mode,
        after,
        before,
        limit,
    })
}

pub fn validate_service_params(params: &HashMap<String, String>) -> Result<ServiceParams, &'static str> {
    let guid = params
        .get("guid")
        .map(|s| s.trim())
        .unwrap_or("")
        .to_string();
    if guid.is_empty() {
        return Err("guid required");
    }
    match params.get("runDate") {
        None => Ok(ServiceParams {
            guid,
            run_date: None,
        }),
        Some(rd) => {
            if !is_run_date(rd) {
                return Err("runDate must be six digits");
            }
            Ok(ServiceParams {
                guid,
                run_date: Some(rd.clone()),
            })
        }
    }
}

// ---------------------------------------------------------------------------
// Public-call classifier (`BR1.1` to `BR1.7`)
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum StopRole {
    Origin,
    Intermediate,
    Destination,
}

#[derive(Debug, Clone)]
pub struct StoredStopRow {
    pub service_guid: String,
    pub seq: i64,
    pub crs: Option<String>,
    pub public_arr: Option<String>,
    pub public_dep: Option<String>,
    pub forecast_arr: Option<String>,
    pub forecast_dep: Option<String>,
    pub platform: Option<String>,
    pub planned_platform: Option<String>,
    pub platform_suppressed: bool,
    pub train_length: Option<i64>,
    pub live_run_date: Option<String>,
    pub can: bool,
    pub delayed: bool,
}

#[derive(Debug, Clone)]
pub struct ClassifiedStop {
    pub seq: i64,
    pub crs: Option<String>,
    pub public_arr: Option<String>,
    pub public_dep: Option<String>,
}

#[derive(Debug, Clone)]
pub struct PublicStop {
    pub seq: i64,
    pub crs: Option<String>,
    pub public_arr: Option<String>,
    pub public_dep: Option<String>,
    pub physical_arr: Option<i32>,
    pub physical_dep: Option<i32>,
}

fn is_absent(t: Option<&str>) -> bool {
    matches!(t, None | Some("") | Some("0000"))
}

fn is_midnight_partner(t: &str) -> bool {
    t == "2358" || t == "2359"
}

fn non_empty(t: Option<&str>) -> Option<String> {
    t.filter(|s| !s.is_empty()).map(str::to_string)
}

pub fn classify_public_call(
    arr: Option<&str>,
    dep: Option<&str>,
    role: StopRole,
) -> (Option<String>, Option<String>, bool) {
    match role {
        StopRole::Origin => {
            let time = non_empty(dep);
            let pass = time.is_none();
            (None, time, pass)
        }
        StopRole::Destination => {
            let time = non_empty(arr);
            let pass = time.is_none();
            (time, None, pass)
        }
        StopRole::Intermediate => {
            if is_absent(arr) && is_absent(dep) {
                return (None, None, true);
            }
            let arr_zero = arr == Some("0000");
            let dep_zero = dep == Some("0000");
            if arr_zero {
                if let Some(d) = dep.filter(|s| !s.is_empty() && *s != "0000") {
                    if is_midnight_partner(d) {
                        return (Some("0000".to_string()), Some(d.to_string()), false);
                    }
                    return (None, Some(d.to_string()), false);
                }
            }
            if dep_zero {
                if let Some(a) = arr.filter(|s| !s.is_empty() && *s != "0000") {
                    if is_midnight_partner(a) {
                        return (Some(a.to_string()), Some("0000".to_string()), false);
                    }
                    return (Some(a.to_string()), None, false);
                }
            }
            (non_empty(arr), non_empty(dep), false)
        }
    }
}

pub fn classify_stops(stored: &[StoredStopRow]) -> Vec<ClassifiedStop> {
    let count = stored.len();
    let mut out = Vec::new();
    for (idx, stop) in stored.iter().enumerate() {
        let role = if idx == 0 {
            StopRole::Origin
        } else if idx + 1 == count {
            StopRole::Destination
        } else {
            StopRole::Intermediate
        };
        let (arr, dep, pass) = classify_public_call(
            stop.public_arr.as_deref(),
            stop.public_dep.as_deref(),
            role,
        );
        if pass {
            continue;
        }
        out.push(ClassifiedStop {
            seq: stop.seq,
            crs: stop.crs.clone(),
            public_arr: arr,
            public_dep: dep,
        });
    }
    out
}

pub fn with_physical_times(calls: &[ClassifiedStop]) -> Vec<PublicStop> {
    let mut offset = 0;
    let mut prev: Option<i32> = None;
    let mut step = |hhmm: Option<&str>| -> Option<i32> {
        let h = hhmm?;
        let clock = minutes_of(h);
        if let Some(p) = prev {
            if clock < p {
                offset += DAY_MINUTES;
            }
        }
        prev = Some(clock);
        Some(clock + offset)
    };
    calls
        .iter()
        .map(|c| {
            let physical_arr = step(c.public_arr.as_deref());
            let physical_dep = step(c.public_dep.as_deref());
            PublicStop {
                seq: c.seq,
                crs: c.crs.clone(),
                public_arr: c.public_arr.clone(),
                public_dep: c.public_dep.clone(),
                physical_arr,
                physical_dep,
            }
        })
        .collect()
}

// ---------------------------------------------------------------------------
// Live overlay & stop-time positioning (`BR5.3` to `BR5.7`)
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct UpdateRow {
    pub id: i64,
    pub service_guid: String,
    pub update_type: String,
    pub update_run_date: Option<String>,
    pub event_tags: Option<String>,
    pub applied_at: String,
}

#[derive(Debug, Clone)]
pub struct CheckedStop {
    pub seq: i64,
    pub crs: Option<String>,
    pub public_arr: Option<String>,
    pub public_dep: Option<String>,
    pub forecast_arr: Option<String>,
    pub forecast_dep: Option<String>,
    pub platform: Option<String>,
    pub platform_suppressed: bool,
    pub train_length: Option<i64>,
    pub can: bool,
    pub delayed: bool,
}

pub fn live_applies(live_run_date: Option<&str>, run_date: Option<&str>) -> bool {
    match run_date {
        None => true,
        Some(rd) => live_run_date == Some(rd),
    }
}

pub fn platform_shows(
    live_run_date: Option<&str>,
    run_date: Option<&str>,
    has_run_date_columns: bool,
) -> bool {
    let Some(rd) = run_date else {
        return true;
    };
    if live_run_date == Some(rd) {
        return true;
    }
    live_run_date.is_none() && has_run_date_columns
}

pub fn check_live(stored: &StoredStopRow, run_date: Option<&str>, has_run_date_columns: bool) -> CheckedStop {
    let applies = live_applies(stored.live_run_date.as_deref(), run_date);
    let platform = if platform_shows(
        stored.live_run_date.as_deref(),
        run_date,
        has_run_date_columns,
    ) {
        stored
            .platform
            .clone()
            .or_else(|| stored.planned_platform.clone())
    } else {
        stored.planned_platform.clone()
    };

    if !applies {
        return CheckedStop {
            seq: stored.seq,
            crs: stored.crs.clone(),
            public_arr: stored.public_arr.clone(),
            public_dep: stored.public_dep.clone(),
            forecast_arr: None,
            forecast_dep: None,
            platform,
            platform_suppressed: false,
            train_length: None,
            can: false,
            delayed: false,
        };
    }

    CheckedStop {
        seq: stored.seq,
        crs: stored.crs.clone(),
        public_arr: stored.public_arr.clone(),
        public_dep: stored.public_dep.clone(),
        forecast_arr: stored.forecast_arr.clone(),
        forecast_dep: stored.forecast_dep.clone(),
        platform,
        platform_suppressed: stored.platform_suppressed,
        train_length: stored.train_length,
        can: stored.can,
        delayed: stored.delayed,
    }
}

pub fn checked_public_stops(
    stored: &[StoredStopRow],
    run_date: Option<&str>,
    has_run_date_columns: bool,
) -> Vec<CheckedStop> {
    let mut ordered = stored.to_vec();
    ordered.sort_by_key(|s| s.seq);
    let by_seq: HashMap<i64, &StoredStopRow> = ordered.iter().map(|s| (s.seq, s)).collect();
    classify_stops(&ordered)
        .into_iter()
        .map(|stop| {
            if let Some(row) = by_seq.get(&stop.seq) {
                let mut checked = check_live(row, run_date, has_run_date_columns);
                checked.public_arr = stop.public_arr;
                checked.public_dep = stop.public_dep;
                checked
            } else {
                CheckedStop {
                    seq: stop.seq,
                    crs: stop.crs,
                    public_arr: stop.public_arr,
                    public_dep: stop.public_dep,
                    forecast_arr: None,
                    forecast_dep: None,
                    platform: None,
                    platform_suppressed: false,
                    train_length: None,
                    can: false,
                    delayed: false,
                }
            }
        })
        .collect()
}

pub fn pick_stop_time(stop: &CheckedStop) -> Option<&str> {
    stop.forecast_dep
        .as_deref()
        .or(stop.forecast_arr.as_deref())
        .or(stop.public_dep.as_deref())
        .or(stop.public_arr.as_deref())
}

fn comparable_minutes(stop_hhmm: &str, origin_hhmm: &str) -> i32 {
    let s = minutes_of(stop_hhmm);
    let o = minutes_of(origin_hhmm);
    if s < o { s + DAY_MINUTES } else { s }
}

fn now_comparable_minutes(origin_hhmm: &str, now_hhmm: &str) -> i32 {
    let n = minutes_of(now_hhmm);
    let o = minutes_of(origin_hhmm);
    if n < o && n < 6 * 60 && o >= 18 * 60 {
        n + DAY_MINUTES
    } else {
        n
    }
}

fn reached_stop_index(points: &[CheckedStop], now_hhmm: &str) -> Option<usize> {
    let origin = pick_stop_time(points.first()?)?;
    let now_min = now_comparable_minutes(origin, now_hhmm);
    let mut reached = None;
    for (i, p) in points.iter().enumerate() {
        if let Some(t) = pick_stop_time(p) {
            if comparable_minutes(t, origin) <= now_min {
                reached = Some(i);
            }
        }
    }
    reached
}

pub fn reached_and_next_crs(points: &[CheckedStop], now_hhmm: &str) -> (Option<String>, Option<String>) {
    if points.is_empty() {
        return (None, None);
    }
    match reached_stop_index(points, now_hhmm) {
        None => (None, points[0].crs.clone()),
        Some(idx) => {
            let reached = points[idx].crs.clone();
            let next = points.get(idx + 1).and_then(|s| s.crs.clone());
            (reached, next)
        }
    }
}

pub fn scheduled_hhmm(points: &[CheckedStop], now_hhmm: &str) -> Option<String> {
    if points.is_empty() {
        return None;
    }
    let next_idx = match reached_stop_index(points, now_hhmm) {
        None => 0,
        Some(i) => i + 1,
    };
    if let Some(next) = points.get(next_idx) {
        return pick_stop_time(next).map(str::to_string);
    }
    let terminus = points.last()?;
    terminus
        .forecast_arr
        .as_deref()
        .or(terminus.public_arr.as_deref())
        .map(str::to_string)
}

fn lateness_minutes(forecast: &str, published: &str) -> i32 {
    let mut late = minutes_of(forecast) - minutes_of(published);
    if late < -720 {
        late += DAY_MINUTES;
    }
    if late > 720 {
        late -= DAY_MINUTES;
    }
    late
}

pub fn service_delay_minutes(calls: &[CheckedStop]) -> Option<i32> {
    let mut largest: Option<i32> = None;
    for call in calls {
        let pairs = [
            (call.forecast_arr.as_deref(), call.public_arr.as_deref()),
            (call.forecast_dep.as_deref(), call.public_dep.as_deref()),
        ];
        for (forecast, published) in pairs {
            if let (Some(f), Some(p)) = (forecast, published) {
                if f == p {
                    continue;
                }
                let late = lateness_minutes(f, p);
                largest = Some(largest.map(|m| m.max(late)).unwrap_or(late));
            }
        }
    }
    largest
}

pub fn service_status(
    cancelled: bool,
    deactivated: bool,
    delay_minutes: Option<i32>,
    any_delayed_flag: bool,
) -> (&'static str, bool) {
    if cancelled {
        ("cancelled", true)
    } else if deactivated {
        ("deactivated", true)
    } else if delay_minutes.is_some() || any_delayed_flag {
        ("delayed", true)
    } else {
        ("on time", false)
    }
}

pub fn deactivated_on(updates: &[UpdateRow], run_date: &str) -> bool {
    updates
        .iter()
        .any(|u| u.update_type == "deactivated" && u.update_run_date.as_deref() == Some(run_date))
}

pub fn parse_event_tags(raw: Option<&str>) -> Vec<String> {
    let Some(raw) = raw else {
        return Vec::new();
    };
    serde_json::from_str::<Vec<String>>(raw).unwrap_or_default()
}

pub fn event_tags_for(updates: &[UpdateRow], run_date: Option<&str>) -> Vec<String> {
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    for u in updates {
        if let Some(rd) = run_date {
            if u.update_run_date.as_deref() != Some(rd) {
                continue;
            }
        }
        for tag in parse_event_tags(u.event_tags.as_deref()) {
            if seen.insert(tag.clone()) {
                out.push(tag);
            }
        }
    }
    out
}

// ---------------------------------------------------------------------------
// Board selection & wire response shapes
// ---------------------------------------------------------------------------

#[derive(Debug, Clone)]
pub struct DayRecordRow {
    pub service_guid: String,
    pub train_uid: String,
    pub run_date: String,
    pub cancelled: bool,
    pub origin_crs: String,
    pub dest_crs: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct NextCall {
    pub crs: String,
    pub time: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BoardStopTimes {
    pub public_arr: Option<String>,
    pub public_dep: Option<String>,
    pub forecast_arr: Option<String>,
    pub forecast_dep: Option<String>,
    pub arr: Option<String>,
    pub dep: Option<String>,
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
pub struct BoardRow {
    pub service_guid: Option<String>,
    pub train_uid: String,
    pub run_date: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub call_index: Option<usize>,
    pub origin_crs: String,
    pub dest_crs: String,
    pub status_label: String,
    pub problem: bool,
    pub delay_minutes: Option<i32>,
    pub reached_crs: Option<String>,
    pub next_crs: Option<String>,
    pub board_time: Option<String>,
    pub board: BoardStopTimes,
    pub event_tags: Vec<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub cancellation_label: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub next_calls: Option<Vec<NextCall>>,
}

#[derive(Debug, Clone)]
pub struct SelectedCall {
    pub service_guid: String,
    pub train_uid: String,
    pub run_date: String,
    pub cancelled: bool,
    pub origin_crs: String,
    pub dest_crs: String,
    pub call_index: usize,
    pub seq: i64,
    pub scheduled_key: i32,
    pub delay: i32,
    pub effective_key: i32,
    pub platform: Option<String>,
    pub run_stops: Vec<PublicStop>,
    pub position: usize,
    pub legacy_board_minutes: i32,
}

impl SelectedCall {
    fn identity(&self) -> &str {
        if self.cancelled {
            &self.train_uid
        } else {
            &self.service_guid
        }
    }
}

pub fn compare_calls(a: &SelectedCall, b: &SelectedCall) -> std::cmp::Ordering {
    a.effective_key
        .cmp(&b.effective_key)
        .then_with(|| a.scheduled_key.cmp(&b.scheduled_key))
        .then_with(|| a.dest_crs.cmp(&b.dest_crs))
        .then_with(|| match (&a.platform, &b.platform) {
            (Some(pa), Some(pb)) => pa.cmp(pb),
            (Some(_), None) => std::cmp::Ordering::Less,
            (None, Some(_)) => std::cmp::Ordering::Greater,
            (None, None) => std::cmp::Ordering::Equal,
        })
        .then_with(|| a.identity().cmp(b.identity()))
        .then_with(|| a.call_index.cmp(&b.call_index))
}

#[derive(Debug, Clone)]
pub struct BoardSelection {
    pub rows: Vec<SelectedCall>,
    pub earlier_count: usize,
    pub has_more_before: bool,
    pub has_more_after: bool,
    pub applied_limit: usize,
    pub ceiling_cut: bool,
}

fn call_kind(stop: &PublicStop, mode: Option<BoardMode>) -> Option<&'static str> {
    match mode {
        Some(BoardMode::Departures) => stop.public_dep.as_ref().map(|_| "dep"),
        Some(BoardMode::Arrivals) => stop.public_arr.as_ref().map(|_| "arr"),
        None => {
            if stop.public_dep.is_some() {
                Some("dep")
            } else {
                stop.public_arr.as_ref().map(|_| "arr")
            }
        }
    }
}

fn calls_later_at(run_stops: &[PublicStop], position: usize, to_crs: &str) -> bool {
    run_stops
        .iter()
        .skip(position + 1)
        .any(|s| s.crs.as_deref() == Some(to_crs))
}

pub fn next_calls_of(run_stops: &[PublicStop], position: usize, mode: Option<BoardMode>) -> Vec<NextCall> {
    let slice = match mode {
        Some(BoardMode::Arrivals) => &run_stops[..position],
        _ => &run_stops[position + 1..],
    };
    let hints: Vec<NextCall> = slice
        .iter()
        .filter_map(|s| {
            s.crs.as_ref().map(|crs| NextCall {
                crs: crs.clone(),
                time: s.public_arr.clone().or_else(|| s.public_dep.clone()),
            })
        })
        .collect();
    if mode == Some(BoardMode::Arrivals) {
        let start = hints.len().saturating_sub(NEXT_CALLS_MAX);
        hints[start..].to_vec()
    } else {
        hints.into_iter().take(NEXT_CALLS_MAX).collect()
    }
}

struct Schedule {
    stops: Vec<PublicStop>,
    at_station: HashMap<i64, StoredStopRow>,
}

fn build_schedules(stops: &[StoredStopRow], crs: &str) -> BTreeMap<String, Schedule> {
    let mut by_guid: BTreeMap<String, Vec<StoredStopRow>> = BTreeMap::new();
    for s in stops {
        by_guid.entry(s.service_guid.clone()).or_default().push(s.clone());
    }
    let mut out = BTreeMap::new();
    for (guid, mut rows) in by_guid {
        rows.sort_by_key(|r| r.seq);
        let mut at_station = HashMap::new();
        for row in &rows {
            if row.crs.as_deref() == Some(crs) {
                at_station.insert(row.seq, row.clone());
            }
        }
        let public = with_physical_times(&classify_stops(&rows));
        out.insert(
            guid,
            Schedule {
                stops: public,
                at_station,
            },
        );
    }
    out
}

#[allow(clippy::too_many_arguments)]
pub fn select_board_calls(
    day_records: &[DayRecordRow],
    stops: &[StoredStopRow],
    crs: &str,
    to_crs: Option<&str>,
    mode: Option<BoardMode>,
    window: KeyWindow,
    limit: Option<usize>,
    service_date: &str,
    cutover: &str,
    has_run_date_columns: bool,
) -> BoardSelection {
    let schedules = build_schedules(stops, crs);
    let mut matched = Vec::new();

    for record in day_records {
        let Some(schedule) = schedules.get(&record.service_guid) else {
            continue;
        };
        let mut call_index = 0usize;
        for (position, stop) in schedule.stops.iter().enumerate() {
            if stop.crs.as_deref() != Some(crs) {
                continue;
            }
            let idx = call_index;
            call_index += 1;
            let Some(kind) = call_kind(stop, mode) else {
                continue;
            };
            let (scheduled, physical) = if kind == "dep" {
                match (&stop.public_dep, stop.physical_dep) {
                    (Some(s), Some(p)) => (s.as_str(), p),
                    _ => continue,
                }
            } else {
                match (&stop.public_arr, stop.physical_arr) {
                    (Some(s), Some(p)) => (s.as_str(), p),
                    _ => continue,
                }
            };
            if !in_service_day(&record.run_date, physical, service_date, cutover) {
                continue;
            }
            if let Some(tc) = to_crs {
                if !calls_later_at(&schedule.stops, position, tc) {
                    continue;
                }
            }
            let live = schedule.at_station.get(&stop.seq);
            let live_for_day =
                live.filter(|l| live_applies(l.live_run_date.as_deref(), Some(&record.run_date)));
            let expected = if kind == "dep" {
                live_for_day.and_then(|l| l.forecast_dep.as_deref())
            } else {
                live_for_day.and_then(|l| l.forecast_arr.as_deref())
            };
            let delay = delay_at_call(scheduled, expected, record.cancelled);
            let platform = live.and_then(|l| {
                if platform_shows(
                    l.live_run_date.as_deref(),
                    Some(&record.run_date),
                    has_run_date_columns,
                ) {
                    l.platform.clone().or_else(|| l.planned_platform.clone())
                } else {
                    l.planned_platform.clone()
                }
            });
            matched.push(SelectedCall {
                service_guid: record.service_guid.clone(),
                train_uid: record.train_uid.clone(),
                run_date: record.run_date.clone(),
                cancelled: record.cancelled,
                origin_crs: record.origin_crs.clone(),
                dest_crs: record.dest_crs.clone(),
                call_index: idx,
                seq: stop.seq,
                scheduled_key: service_day_key(scheduled, cutover),
                delay,
                effective_key: effective_key(scheduled, delay, cutover),
                platform,
                run_stops: schedule.stops.clone(),
                position,
                legacy_board_minutes: i32::MAX,
            });
        }
    }

    let earlier_count = matched.iter().filter(|c| c.effective_key < window.start).count();
    let mut windowed: Vec<SelectedCall> = matched
        .iter()
        .filter(|c| in_window(c.effective_key, window))
        .cloned()
        .collect();
    windowed.sort_by(compare_calls);

    let over_ceiling = limit.map(|l| l > ROW_CEILING).unwrap_or(true);
    let applied_limit = if over_ceiling {
        ROW_CEILING
    } else {
        limit.unwrap_or(ROW_CEILING)
    };
    let total_windowed = windowed.len();
    windowed.truncate(applied_limit);

    let has_more_after = if let Some(last) = windowed.last() {
        matched
            .iter()
            .any(|c| compare_calls(c, last) == std::cmp::Ordering::Greater)
    } else {
        matched.iter().any(|c| c.effective_key >= window.start)
    };

    BoardSelection {
        ceiling_cut: total_windowed > windowed.len() && over_ceiling,
        rows: windowed,
        earlier_count,
        has_more_before: earlier_count > 0,
        has_more_after,
        applied_limit,
    }
}

pub fn select_legacy_calls(
    day_records: &[DayRecordRow],
    stops: &[StoredStopRow],
    crs: &str,
    to_crs: Option<&str>,
    calendar_date: &str,
    cutover: &str,
    has_run_date_columns: bool,
) -> Vec<SelectedCall> {
    let schedules = build_schedules(stops, crs);
    let mut picked = Vec::new();
    for record in day_records {
        if record.run_date != calendar_date {
            continue;
        }
        let Some(schedule) = schedules.get(&record.service_guid) else {
            continue;
        };
        let Some((position, stop)) = schedule
            .stops
            .iter()
            .enumerate()
            .find(|(_, s)| s.crs.as_deref() == Some(crs))
        else {
            continue;
        };
        if let Some(tc) = to_crs {
            if !calls_later_at(&schedule.stops, position, tc) {
                continue;
            }
        }
        let live = schedule.at_station.get(&stop.seq);
        let applies = live
            .map(|l| live_applies(l.live_run_date.as_deref(), Some(&record.run_date)))
            .unwrap_or(false);
        let board_time = (if applies {
            live.and_then(|l| l.forecast_dep.as_deref())
        } else {
            None
        })
        .or(if applies {
            live.and_then(|l| l.forecast_arr.as_deref())
        } else {
            None
        })
        .or(stop.public_dep.as_deref())
        .or(stop.public_arr.as_deref());

        let kind = call_kind(stop, None).unwrap_or("dep");
        let scheduled = if kind == "dep" {
            stop.public_dep.as_deref().unwrap_or("0000")
        } else {
            stop.public_arr.as_deref().unwrap_or("0000")
        };
        let expected = if applies {
            if kind == "dep" {
                live.and_then(|l| l.forecast_dep.as_deref())
            } else {
                live.and_then(|l| l.forecast_arr.as_deref())
            }
        } else {
            None
        };
        let delay = delay_at_call(scheduled, expected, record.cancelled);
        let platform = live.and_then(|l| {
            if platform_shows(
                l.live_run_date.as_deref(),
                Some(&record.run_date),
                has_run_date_columns,
            ) {
                l.platform.clone().or_else(|| l.planned_platform.clone())
            } else {
                l.planned_platform.clone()
            }
        });

        picked.push(SelectedCall {
            service_guid: record.service_guid.clone(),
            train_uid: record.train_uid.clone(),
            run_date: record.run_date.clone(),
            cancelled: record.cancelled,
            origin_crs: record.origin_crs.clone(),
            dest_crs: record.dest_crs.clone(),
            call_index: 0,
            seq: stop.seq,
            scheduled_key: service_day_key(scheduled, cutover),
            delay,
            effective_key: effective_key(scheduled, delay, cutover),
            platform,
            run_stops: schedule.stops.clone(),
            position,
            legacy_board_minutes: board_time.map(minutes_of).unwrap_or(i32::MAX),
        });
    }

    picked.sort_by(|a, b| {
        a.legacy_board_minutes
            .cmp(&b.legacy_board_minutes)
            .then_with(|| a.identity().cmp(b.identity()))
    });
    picked
}

pub fn build_board_rows(
    calls: &[SelectedCall],
    live_stops: &[StoredStopRow],
    updates: &[UpdateRow],
    now_hhmm: &str,
    has_run_date_columns: bool,
    service_day_shape: bool,
    mode: Option<BoardMode>,
) -> Vec<BoardRow> {
    let mut stops_by_guid: HashMap<&str, Vec<StoredStopRow>> = HashMap::new();
    for s in live_stops {
        stops_by_guid
            .entry(s.service_guid.as_str())
            .or_default()
            .push(s.clone());
    }
    let mut updates_by_guid: HashMap<&str, Vec<UpdateRow>> = HashMap::new();
    for u in updates {
        updates_by_guid
            .entry(u.service_guid.as_str())
            .or_default()
            .push(u.clone());
    }

    calls
        .iter()
        .filter_map(|call| {
            let raw_stops = stops_by_guid
                .get(call.service_guid.as_str())
                .map(Vec::as_slice)
                .unwrap_or(&[]);
            let checked = checked_public_stops(raw_stops, Some(&call.run_date), has_run_date_columns);
            let here = checked.iter().find(|s| s.seq == call.seq)?;
            let row_updates = updates_by_guid
                .get(call.service_guid.as_str())
                .map(Vec::as_slice)
                .unwrap_or(&[]);
            let deactivated = !call.cancelled && deactivated_on(row_updates, &call.run_date);
            let delay_minutes = if call.cancelled {
                None
            } else {
                service_delay_minutes(&checked)
            };
            let any_delayed = !call.cancelled && checked.iter().any(|s| s.delayed);
            let (status_label, problem) =
                service_status(call.cancelled, deactivated, delay_minutes, any_delayed);
            let (reached_crs, next_crs) = if call.cancelled {
                (None, None)
            } else {
                reached_and_next_crs(&checked, now_hhmm)
            };
            let board_time = pick_stop_time(here).map(str::to_string);
            Some(BoardRow {
                service_guid: if call.cancelled {
                    None
                } else {
                    Some(call.service_guid.clone())
                },
                train_uid: call.train_uid.clone(),
                run_date: call.run_date.clone(),
                call_index: if service_day_shape {
                    Some(call.call_index)
                } else {
                    None
                },
                origin_crs: call.origin_crs.clone(),
                dest_crs: call.dest_crs.clone(),
                status_label: status_label.to_string(),
                problem,
                delay_minutes,
                reached_crs,
                next_crs,
                board_time,
                board: BoardStopTimes {
                    public_arr: here.public_arr.clone(),
                    public_dep: here.public_dep.clone(),
                    forecast_arr: here.forecast_arr.clone(),
                    forecast_dep: here.forecast_dep.clone(),
                    arr: here.forecast_arr.clone().or_else(|| here.public_arr.clone()),
                    dep: here.forecast_dep.clone().or_else(|| here.public_dep.clone()),
                    platform: here.platform.clone(),
                    platform_suppressed: here.platform_suppressed,
                    train_length: here.train_length,
                    can: here.can,
                    delayed: here.delayed,
                },
                event_tags: event_tags_for(row_updates, Some(&call.run_date)),
                cancellation_label: if call.cancelled {
                    Some("cancelled".to_string())
                } else {
                    None
                },
                next_calls: if service_day_shape {
                    Some(next_calls_of(&call.run_stops, call.position, mode))
                } else {
                    None
                },
            })
        })
        .collect()
}

// ---------------------------------------------------------------------------
// Disruption alternatives (`KDD-012`)
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct AffectedServiceRef {
    pub guid: String,
    pub run_date: String,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct AlternativeTrain {
    pub guid: String,
    pub run_date: String,
    pub origin_crs: String,
    pub destination_crs: String,
    pub scheduled_departure: String,
    pub expected_departure: Option<String>,
    pub platform: Option<String>,
    pub delay_minutes: i32,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct DisruptionAlternativesAnswer {
    pub issue: Option<&'static str>,
    pub affected_service: AffectedServiceRef,
    pub alternatives: Vec<AlternativeTrain>,
}

pub fn classify_disruption_issue(
    cancelled: bool,
    terminated_short: bool,
    delay_minutes: i32,
) -> Option<&'static str> {
    if cancelled {
        Some("CANCELLED")
    } else if terminated_short {
        Some("TERMINATED_SHORT")
    } else if delay_minutes >= HEAVILY_DELAYED_THRESHOLD_MINUTES {
        Some("HEAVILY_DELAYED")
    } else {
        None
    }
}
