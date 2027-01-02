//! Conversion helpers between `kernel` types and SQLite column values.

use kernel::{
    AssocCategory, AssocDateInd, AssocType, AuditReason, BankHolidayCode, CallKind, Crs,
    DateYyMmDd, OverrideStop, PublicHhmm, StpIndicator, Tiploc, TrainStatus, TrainUid,
    Uncertainty, WttTime,
};
use serde::{Deserialize, Serialize};

pub fn fmt_date(d: DateYyMmDd) -> String {
    format!("{:06}", d.0)
}

pub fn parse_date(s: &str) -> Option<DateYyMmDd> {
    let trimmed = s.trim();
    if trimmed.len() != 6 || !trimmed.bytes().all(|b| b.is_ascii_digit()) {
        return None;
    }
    let v: u32 = trimmed.parse().ok()?;
    let d = DateYyMmDd(v);
    d.is_valid().then_some(d)
}

pub fn fmt_hhmm(t: PublicHhmm) -> String {
    format!("{:04}", t.0)
}

pub fn parse_hhmm(s: &str) -> Option<PublicHhmm> {
    let digits: String = s.chars().filter(|c| c.is_ascii_digit()).collect();
    if digits.len() < 4 {
        return None;
    }
    let v: u16 = digits[..4].parse().ok()?;
    (v <= 2359).then_some(PublicHhmm(v))
}

pub fn parse_wtt_time(raw: &str) -> Option<WttTime> {
    let s: String = raw.trim().chars().filter(|&c| c != ':').collect();
    if s.len() < 4 || !s.bytes().take(4).all(|b| b.is_ascii_digit()) {
        return None;
    }
    let hh: u32 = s[0..2].parse().ok()?;
    let mm: u32 = s[2..4].parse().ok()?;
    if hh > 23 || mm > 59 {
        return None;
    }
    let ss: u32 = if s.len() >= 5 && s.as_bytes()[4] == b'H' {
        30
    } else if s.len() >= 6 && s.bytes().skip(4).take(2).all(|b| b.is_ascii_digit()) {
        s[4..6].parse().ok()?
    } else {
        0
    };
    if ss > 59 {
        return None;
    }
    Some(WttTime(hh * 3600 + mm * 60 + ss))
}

pub fn fmt_days_run(mask: u8) -> String {
    let mut s = String::with_capacity(7);
    for bit in (0..7).rev() {
        s.push(if (mask & (1 << bit)) != 0 { '1' } else { '0' });
    }
    s
}

pub fn parse_days_run(s: &str) -> u8 {
    let mut mask = 0u8;
    for (i, b) in s.bytes().take(7).enumerate() {
        if b == b'1' {
            mask |= 1 << (6 - i);
        }
    }
    mask
}

pub fn fmt_crs(c: Crs) -> String {
    String::from_utf8_lossy(&c.0).to_string()
}

pub fn parse_crs(s: &str) -> Option<Crs> {
    let t = s.trim();
    if t.len() != 3 || !t.bytes().all(|b| b.is_ascii_alphabetic()) {
        return None;
    }
    let up = t.to_ascii_uppercase();
    let b = up.as_bytes();
    Some(Crs([b[0], b[1], b[2]]))
}

pub fn parse_uid(s: &str) -> Option<TrainUid> {
    let b = s.as_bytes();
    if b.len() < 6 {
        return None;
    }
    Some(TrainUid([b[0], b[1], b[2], b[3], b[4], b[5]]))
}

pub fn fmt_bytes2(b: [u8; 2]) -> String {
    String::from_utf8_lossy(&b).to_string()
}

pub fn parse_bytes2(s: &str) -> Option<[u8; 2]> {
    let b = s.as_bytes();
    if b.len() < 2 {
        return None;
    }
    Some([b[0], b[1]])
}

pub fn fmt_bytes4(b: [u8; 4]) -> String {
    String::from_utf8_lossy(&b).to_string()
}

pub fn parse_bytes4(s: &str) -> Option<[u8; 4]> {
    let b = s.as_bytes();
    if b.len() < 4 {
        return None;
    }
    Some([b[0], b[1], b[2], b[3]])
}

pub fn fmt_activity(b: [u8; 12]) -> String {
    String::from_utf8_lossy(&b).to_string()
}

pub fn parse_activity(s: &str) -> [u8; 12] {
    let mut out = [b' '; 12];
    let bytes = s.as_bytes();
    let n = bytes.len().min(12);
    out[..n].copy_from_slice(&bytes[..n]);
    out
}

pub fn fmt_bh(code: BankHolidayCode) -> &'static str {
    match code {
        BankHolidayCode::X => "X",
        BankHolidayCode::E => "E",
        BankHolidayCode::G => "G",
    }
}

pub fn parse_bh(s: &str) -> Option<BankHolidayCode> {
    match s.trim() {
        "X" => Some(BankHolidayCode::X),
        "E" => Some(BankHolidayCode::E),
        "G" => Some(BankHolidayCode::G),
        _ => None,
    }
}

pub fn fmt_train_status(st: TrainStatus) -> &'static str {
    match st {
        TrainStatus::P => "P",
        TrainStatus::B => "B",
        TrainStatus::F => "F",
        TrainStatus::T => "T",
        TrainStatus::StpP => "1",
        TrainStatus::StpB => "2",
        TrainStatus::StpF => "3",
        TrainStatus::StpT => "4",
        TrainStatus::Stp5 => "5",
    }
}

pub fn parse_train_status(s: &str) -> TrainStatus {
    match s.trim() {
        "B" => TrainStatus::B,
        "F" => TrainStatus::F,
        "T" => TrainStatus::T,
        "1" => TrainStatus::StpP,
        "2" => TrainStatus::StpB,
        "3" => TrainStatus::StpF,
        "4" => TrainStatus::StpT,
        "5" => TrainStatus::Stp5,
        _ => TrainStatus::P,
    }
}

pub fn parse_stp(s: &str) -> StpIndicator {
    match s.trim() {
        "O" => StpIndicator::O,
        "C" => StpIndicator::C,
        "N" => StpIndicator::N,
        _ => StpIndicator::P,
    }
}

pub fn fmt_call_kind(ck: CallKind) -> &'static str {
    match ck {
        CallKind::Origin => "origin",
        CallKind::Call => "call",
        CallKind::SetDownOnly => "set_down_only",
        CallKind::PickUpOnly => "pick_up_only",
        CallKind::Request => "request",
        CallKind::Destination => "destination",
        CallKind::NonPassenger => "non_passenger",
    }
}

pub fn parse_call_kind(s: &str) -> CallKind {
    match s.trim() {
        "origin" => CallKind::Origin,
        "set_down_only" => CallKind::SetDownOnly,
        "pick_up_only" => CallKind::PickUpOnly,
        "request" => CallKind::Request,
        "destination" => CallKind::Destination,
        "non_passenger" => CallKind::NonPassenger,
        _ => CallKind::Call,
    }
}

pub fn fmt_assoc_category(cat: AssocCategory) -> &'static str {
    match cat {
        AssocCategory::Jj => "JJ",
        AssocCategory::Vv => "VV",
        AssocCategory::Np => "NP",
        AssocCategory::Lk => "LK",
    }
}

pub fn parse_assoc_category(s: &str) -> Option<AssocCategory> {
    match s.trim() {
        "JJ" => Some(AssocCategory::Jj),
        "VV" => Some(AssocCategory::Vv),
        "NP" => Some(AssocCategory::Np),
        "LK" => Some(AssocCategory::Lk),
        _ => None,
    }
}

pub fn fmt_assoc_date_ind(ind: AssocDateInd) -> &'static str {
    match ind {
        AssocDateInd::S => "S",
        AssocDateInd::N => "N",
        AssocDateInd::P => "P",
    }
}

pub fn parse_assoc_date_ind(s: &str) -> AssocDateInd {
    match s.trim() {
        "N" => AssocDateInd::N,
        "P" => AssocDateInd::P,
        _ => AssocDateInd::S,
    }
}

pub fn fmt_assoc_type(t: AssocType) -> &'static str {
    match t {
        AssocType::Passenger => "P",
        AssocType::Operating => "O",
    }
}

pub fn parse_assoc_type(s: &str) -> AssocType {
    match s.trim() {
        "P" => AssocType::Passenger,
        _ => AssocType::Operating,
    }
}

pub fn fmt_uncertainty(u: Uncertainty) -> &'static str {
    match u {
        Uncertainty::Delay => "Delay",
        Uncertainty::Cancellation => "Cancellation",
        Uncertainty::Other => "Other",
    }
}

pub fn parse_uncertainty(s: &str) -> Option<Uncertainty> {
    match s.trim() {
        "Delay" => Some(Uncertainty::Delay),
        "Cancellation" => Some(Uncertainty::Cancellation),
        "Other" => Some(Uncertainty::Other),
        _ => None,
    }
}

pub fn fmt_audit_reason(r: AuditReason) -> &'static str {
    match r {
        AuditReason::StaleTs => "stale_ts",
        AuditReason::BindMissD0 => "bind_miss_d0",
        AuditReason::MissingRunDateD4 => "missing_run_date_d4",
        AuditReason::MissingReviseTarget => "missing_revise_target",
        AuditReason::MissingDeleteTarget => "missing_delete_target",
        AuditReason::AmbiguousStop => "ambiguous_stop",
        AuditReason::DarwinOnlyRun => "darwin_only_run",
        AuditReason::OrphanedLive => "orphaned_live",
        AuditReason::TiplocRenamedActive => "tiploc_renamed_active",
        AuditReason::CfaRefGap => "cfa_ref_gap",
        AuditReason::CfaSeqGap => "cfa_seq_gap",
        AuditReason::UnknownCifRecord => "unknown_cif_record",
        AuditReason::UnknownDarwinChild => "unknown_darwin_child",
        AuditReason::DecodeError => "decode_error",
    }
}

pub fn fmt_first_char(s: &str) -> char {
    s.chars().next().unwrap_or(' ')
}

/// Serde mirror for storing `Vec<OverrideStop>` compactly in `run_overrides.override_stops_json`.
#[derive(Debug, Clone, Serialize, Deserialize)]
struct OverrideStopJson {
    seq: u16,
    stop_key: String,
    tiploc: String,
    public_arr: Option<u16>,
    public_dep: Option<u16>,
    wtt_arr: Option<u32>,
    wtt_dep: Option<u32>,
    wtt_pass: Option<u32>,
    activity_raw: String,
    cancelled: bool,
    false_dest: Option<String>,
    affected_by_diversion: bool,
    rdelay_mins: Option<i16>,
    cancel_reason_code: Option<u16>,
}

pub fn encode_override_stops(stops: &[OverrideStop]) -> String {
    let items: Vec<OverrideStopJson> = stops
        .iter()
        .map(|s| OverrideStopJson {
            seq: s.seq,
            stop_key: s.stop_key.0.clone(),
            tiploc: String::from_utf8_lossy(&s.tiploc.0).to_string(),
            public_arr: s.public_arr.map(|t| t.0),
            public_dep: s.public_dep.map(|t| t.0),
            wtt_arr: s.wtt_arr.map(|t| t.0),
            wtt_dep: s.wtt_dep.map(|t| t.0),
            wtt_pass: s.wtt_pass.map(|t| t.0),
            activity_raw: fmt_activity(s.activity_raw),
            cancelled: s.cancelled,
            false_dest: s
                .false_dest
                .map(|t| String::from_utf8_lossy(&t.0).to_string()),
            affected_by_diversion: s.affected_by_diversion,
            rdelay_mins: s.rdelay_mins,
            cancel_reason_code: s.cancel_reason_code,
        })
        .collect();
    serde_json::to_string(&items).unwrap_or_else(|_| "[]".to_string())
}

pub fn decode_override_stops(json: &str) -> Vec<OverrideStop> {
    let items: Vec<OverrideStopJson> = serde_json::from_str(json).unwrap_or_default();
    items
        .into_iter()
        .map(|s| OverrideStop {
            seq: s.seq,
            stop_key: kernel::StopKey(s.stop_key),
            tiploc: Tiploc::from_bytes_padded(s.tiploc.as_bytes()),
            public_arr: s.public_arr.map(PublicHhmm),
            public_dep: s.public_dep.map(PublicHhmm),
            wtt_arr: s.wtt_arr.map(WttTime),
            wtt_dep: s.wtt_dep.map(WttTime),
            wtt_pass: s.wtt_pass.map(WttTime),
            activity_raw: parse_activity(&s.activity_raw),
            cancelled: s.cancelled,
            false_dest: s
                .false_dest
                .map(|t| Tiploc::from_bytes_padded(t.as_bytes())),
            affected_by_diversion: s.affected_by_diversion,
            rdelay_mins: s.rdelay_mins,
            cancel_reason_code: s.cancel_reason_code,
        })
        .collect()
}
