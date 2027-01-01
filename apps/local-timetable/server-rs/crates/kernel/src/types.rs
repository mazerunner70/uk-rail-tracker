//! Core `no_std + alloc` newtypes, keys, enums, `Store` record shapes,
//! and audit types matching `docs/data-accuracy/05-transform-and-dispositions.md`
//! and `docs/data-accuracy/11-target-schema.md`.

use alloc::string::String;
use alloc::vec::Vec;

/// Validates a tiny ASCII byte slice (up to 7 bytes) without triggering CBMC's
/// unbounded `run_utf8_validation` loop.
#[cfg(kani)]
fn ascii_str(bytes: &[u8]) -> &str {
    // Unrolled check (zero loop so `--default-unwind 3` stays 100% sound).
    if bytes.len() > 10 {
        return "";
    }
    if bytes.len() > 0 && bytes[0] > 0x7f {
        return "";
    }
    if bytes.len() > 1 && bytes[1] > 0x7f {
        return "";
    }
    if bytes.len() > 2 && bytes[2] > 0x7f {
        return "";
    }
    if bytes.len() > 3 && bytes[3] > 0x7f {
        return "";
    }
    if bytes.len() > 4 && bytes[4] > 0x7f {
        return "";
    }
    if bytes.len() > 5 && bytes[5] > 0x7f {
        return "";
    }
    if bytes.len() > 6 && bytes[6] > 0x7f {
        return "";
    }
    if bytes.len() > 7 && bytes[7] > 0x7f {
        return "";
    }
    if bytes.len() > 8 && bytes[8] > 0x7f {
        return "";
    }
    if bytes.len() > 9 && bytes[9] > 0x7f {
        return "";
    }
    // Safety: all bytes verified <= 0x7f (valid ASCII / UTF-8).
    unsafe { core::str::from_utf8_unchecked(bytes) }
}

#[cfg(not(kani))]
fn ascii_str(bytes: &[u8]) -> &str {
    core::str::from_utf8(bytes).unwrap_or("")
}

fn push_u32_decimal(out: &mut String, mut v: u32, min_digits: usize) {
    let mut buf = [b'0'; 10];
    let mut i = buf.len();
    if v == 0 {
        i -= 1;
        buf[i] = b'0';
    } else {
        while v > 0 {
            i -= 1;
            buf[i] = b'0' + (v % 10) as u8;
            v /= 10;
        }
    }
    while buf.len() - i < min_digits {
        i -= 1;
        buf[i] = b'0';
    }
    out.push_str(ascii_str(&buf[i..]));
}

// ---------------------------------------------------------------------------
// Scalar newtypes
// ---------------------------------------------------------------------------

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct TrainUid(pub [u8; 6]);

impl TrainUid {
    pub fn as_str(&self) -> &str {
        ascii_str(&self.0)
    }
}

#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct Rid(pub String);

impl Rid {
    pub fn new(value: impl Into<String>) -> Self {
        Self(value.into())
    }

    pub fn as_str(&self) -> &str {
        &self.0
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct Tiploc(pub [u8; 7]);

impl Tiploc {
    pub fn from_bytes_padded(bytes: &[u8]) -> Self {
        let mut out = [b' '; 7];
        let n = bytes.len().min(7);
        out[..n].copy_from_slice(&bytes[..n]);
        Self(out)
    }

    pub fn trimmed_str(&self) -> &str {
        ascii_str(&self.0).trim()
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct Crs(pub [u8; 3]);

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct DateYyMmDd(pub u32);

impl DateYyMmDd {
    pub fn is_valid(&self) -> bool {
        let mm = (self.0 / 100) % 100;
        let dd = self.0 % 100;
        (1..=12).contains(&mm) && (1..=31).contains(&dd) && self.0 <= 991231
    }

    /// Mon = bit 6 .. Sun = bit 0.
    /// Converts YYMMDD (assumed 2000..=2099) into a weekday bitmask matching CIF `days_run`.
    pub fn weekday_bit(&self) -> u8 {
        let y = 2000i32 + (self.0 / 10_000) as i32;
        let m = ((self.0 / 100) % 100) as i32;
        let d = (self.0 % 100) as i32;
        let days = days_from_civil(y, m, d);
        // 1970-01-01 was Thursday (index 3 when Mon=0..Sun=6).
        let mon0 = (days + 3).rem_euclid(7) as u8;
        1u8 << (6 - mon0)
    }

    /// Advances the calendar date by one day (simple Gregorian helper for `no_std`).
    pub fn next_day(&self) -> Option<Self> {
        if !self.is_valid() {
            return None;
        }
        let y = 2000i32 + (self.0 / 10_000) as i32;
        let m = ((self.0 / 100) % 100) as i32;
        let d = (self.0 % 100) as i32;
        let days = days_from_civil(y, m, d) + 1;
        let (ny, nm, nd) = civil_from_days(days);
        if !(2000..=2099).contains(&ny) {
            return None;
        }
        Some(Self(
            ((ny - 2000) as u32) * 10_000 + (nm as u32) * 100 + (nd as u32),
        ))
    }
}

/// Howard Hinnant's `days_from_civil` (days since 1970-01-01).
const fn days_from_civil(y: i32, m: i32, d: i32) -> i32 {
    let y = y - if m <= 2 { 1 } else { 0 };
    let era = if y >= 0 { y } else { y - 399 } / 400;
    let yoe = y - era * 400;
    let mp = m + if m > 2 { -3 } else { 9 };
    let doy = (153 * mp + 2) / 5 + d - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    era * 146_097 + doe - 719_468
}

/// Howard Hinnant's `civil_from_days`.
const fn civil_from_days(z: i32) -> (i32, i32, i32) {
    let z = z + 719_468;
    let era = if z >= 0 { z } else { z - 146_096 } / 146_097;
    let doe = z - era * 146_097;
    let yoe = (doe - doe / 1460 + doe / 36524 - doe / 146_096) / 365;
    let y = yoe + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = doy - (153 * mp + 2) / 5 + 1;
    let m = mp + if mp < 10 { 3 } else { -9 };
    (y + if m <= 2 { 1 } else { 0 }, m, d)
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct PublicHhmm(pub u16);

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct WttTime(pub u32);

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct EpochMs(pub i64);

#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct Rsid(pub String);

#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct Platform(pub String);

#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct ServiceGuid(pub String);

impl ServiceGuid {
    pub fn from_cif(uid: TrainUid, date_runs_from: DateYyMmDd, stp: StpIndicator) -> Self {
        let mut s = String::with_capacity(15);
        s.push_str(uid.as_str());
        s.push('_');
        push_u32_decimal(&mut s, date_runs_from.0, 6);
        s.push('_');
        s.push(stp.as_char());
        Self(s)
    }

    pub fn from_darwin(rid: &Rid) -> Self {
        let mut s = String::with_capacity(2 + rid.as_str().len());
        s.push_str("D:");
        s.push_str(rid.as_str());
        Self(s)
    }

    pub fn is_darwin_only(&self) -> bool {
        self.0.starts_with("D:")
    }

    pub fn as_str(&self) -> &str {
        &self.0
    }
}

/// Circular-times stop identity key:
/// `{tiploc}|{loc_suffix}|{wta}|{wtd}|{wtp}`.
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct StopKey(pub String);

impl StopKey {
    pub fn from_parts(
        tiploc: Tiploc,
        loc_suffix: char,
        wtt_arr: Option<WttTime>,
        wtt_dep: Option<WttTime>,
        wtt_pass: Option<WttTime>,
    ) -> Self {
        let mut s = String::with_capacity(32);
        s.push_str(tiploc.trimmed_str());
        s.push('|');
        s.push(loc_suffix);
        s.push('|');
        if let Some(t) = wtt_arr {
            push_u32_decimal(&mut s, t.0, 1);
        }
        s.push('|');
        if let Some(t) = wtt_dep {
            push_u32_decimal(&mut s, t.0, 1);
        }
        s.push('|');
        if let Some(t) = wtt_pass {
            push_u32_decimal(&mut s, t.0, 1);
        }
        Self(s)
    }
}

// ---------------------------------------------------------------------------
// Composite map keys
// ---------------------------------------------------------------------------

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct CifIdentityKey {
    pub train_uid: TrainUid,
    pub date_runs_from: DateYyMmDd,
    pub stp_indicator: StpIndicator,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct AssocIdentityKey {
    pub base_uid: TrainUid,
    pub assoc_uid: TrainUid,
    pub date_runs_from: DateYyMmDd,
    pub stp_indicator: StpIndicator,
    pub tiploc: Tiploc,
    pub base_suffix: char,
    pub assoc_suffix: char,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct ServiceDayKey {
    pub train_uid: TrainUid,
    pub calendar_date: DateYyMmDd,
}

#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct LiveStopKey {
    pub service_guid: ServiceGuid,
    pub run_date: DateYyMmDd,
    pub stop_key: StopKey,
}

#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct RunOverrideKey {
    pub service_guid: ServiceGuid,
    pub run_date: DateYyMmDd,
}

#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct LiveAssocKey {
    pub main_rid: Rid,
    pub assoc_rid: Rid,
    pub tiploc: Tiploc,
    pub run_date: DateYyMmDd,
}

#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct PartitionKey {
    pub topic: String,
    pub partition: i32,
}

// ---------------------------------------------------------------------------
// Domain enums
// ---------------------------------------------------------------------------

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub enum BankHolidayCode {
    X,
    E,
    G,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub enum TrainStatus {
    P,
    B,
    F,
    T,
    StpP, // 1
    StpB, // 2
    StpF, // 3
    StpT, // 4
    Stp5, // 5
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub enum StpIndicator {
    P,
    O,
    C,
    N,
}

impl StpIndicator {
    pub const fn as_char(self) -> char {
        match self {
            Self::P => 'P',
            Self::O => 'O',
            Self::C => 'C',
            Self::N => 'N',
        }
    }

    /// Precedence rank: `C > O > P` (`N` is standalone).
    pub const fn precedence(self) -> u8 {
        match self {
            Self::C => 3,
            Self::O => 2,
            Self::P => 1,
            Self::N => 0,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub enum CallKind {
    Origin,
    Call,
    SetDownOnly,
    PickUpOnly,
    Request,
    Destination,
    NonPassenger,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub enum AssocCategory {
    Jj,
    Vv,
    Np,
    Lk,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub enum AssocDateInd {
    S,
    N,
    P,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub enum AssocType {
    Passenger, // 'P'
    Operating, // 'O' or blank
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub enum Uncertainty {
    Delay,
    Cancellation,
    Other,
}

// ---------------------------------------------------------------------------
// Store records
// ---------------------------------------------------------------------------

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct ScheduleRecord {
    pub service_guid: ServiceGuid,
    pub train_uid: TrainUid,
    pub date_runs_from: DateYyMmDd,
    pub date_runs_to: DateYyMmDd,
    pub days_run: u8,
    pub bank_holiday_running: Option<BankHolidayCode>,
    pub train_status: TrainStatus,
    pub train_cat: Option<[u8; 2]>,
    pub headcode: Option<[u8; 4]>,
    pub rsid: Option<Rsid>,
    pub toc: [u8; 2],
    pub stp_indicator: StpIndicator,
    pub origin_crs: Option<Crs>,
    pub dest_crs: Option<Crs>,
    pub origin_std: Option<PublicHhmm>,
    pub is_passenger: bool,
    pub stops: Vec<ScheduleStop>,
}

impl ScheduleRecord {
    pub fn identity_key(&self) -> CifIdentityKey {
        CifIdentityKey {
            train_uid: self.train_uid,
            date_runs_from: self.date_runs_from,
            stp_indicator: self.stp_indicator,
        }
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct ScheduleStop {
    pub seq: u16,
    pub stop_key: StopKey,
    pub tiploc: Tiploc,
    pub loc_suffix: char,
    pub crs: Option<Crs>,
    pub public_arr: Option<PublicHhmm>,
    pub public_dep: Option<PublicHhmm>,
    pub wtt_arr: Option<WttTime>,
    pub wtt_dep: Option<WttTime>,
    pub wtt_pass: Option<WttTime>,
    pub planned_platform: Option<Platform>,
    pub activity_raw: [u8; 12],
    pub call_kind: CallKind,
    pub cr_headcode: Option<[u8; 4]>,
    pub cr_train_cat: Option<[u8; 2]>,
    pub cr_rsid: Option<Rsid>,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct AssocRecord {
    pub base_uid: TrainUid,
    pub assoc_uid: TrainUid,
    pub date_runs_from: DateYyMmDd,
    pub date_runs_to: DateYyMmDd,
    pub days_run: u8,
    pub category: AssocCategory,
    pub date_ind: AssocDateInd,
    pub tiploc: Tiploc,
    pub base_suffix: char,
    pub assoc_suffix: char,
    pub assoc_type: AssocType,
    pub stp_indicator: StpIndicator,
}

impl AssocRecord {
    pub fn identity_key(&self) -> AssocIdentityKey {
        AssocIdentityKey {
            base_uid: self.base_uid,
            assoc_uid: self.assoc_uid,
            date_runs_from: self.date_runs_from,
            stp_indicator: self.stp_indicator,
            tiploc: self.tiploc,
            base_suffix: self.base_suffix,
            assoc_suffix: self.assoc_suffix,
        }
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct ServiceDayRecord {
    pub train_uid: TrainUid,
    pub calendar_date: DateYyMmDd,
    pub service_guid: ServiceGuid,
    pub cancelled_by_stp: bool,
    pub conflict_flag: bool,
}

#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct TimeFieldState {
    pub at: Option<PublicHhmm>,
    pub et: Option<PublicHhmm>,
    pub wet: Option<PublicHhmm>,
    pub et_min: Option<PublicHhmm>,
    pub et_unknown: bool,
    pub delayed: bool,
    pub last_ts: Option<EpochMs>,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct LiveStopState {
    pub service_guid: ServiceGuid,
    pub run_date: DateYyMmDd,
    pub stop_key: StopKey,
    pub arr: TimeFieldState,
    pub dep: TimeFieldState,
    pub pass: TimeFieldState,
    pub platform: Option<Platform>,
    pub platsup: bool,
    pub cis_platsup: bool,
    pub plat_conf: bool,
    pub plat_last_ts: Option<EpochMs>,
    pub train_length: Option<u8>,
    pub length_last_ts: Option<EpochMs>,
    pub detach_front: bool,
    pub suppr: bool,
    pub uncertainty: Option<Uncertainty>,
    pub late_reason_code: Option<u16>,
}

impl LiveStopState {
    pub fn empty(service_guid: ServiceGuid, run_date: DateYyMmDd, stop_key: StopKey) -> Self {
        Self {
            service_guid,
            run_date,
            stop_key,
            arr: TimeFieldState::default(),
            dep: TimeFieldState::default(),
            pass: TimeFieldState::default(),
            platform: None,
            platsup: false,
            cis_platsup: false,
            plat_conf: false,
            plat_last_ts: None,
            train_length: None,
            length_last_ts: None,
            detach_front: false,
            suppr: false,
            uncertainty: None,
            late_reason_code: None,
        }
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct RunOverrideState {
    pub service_guid: ServiceGuid,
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
    pub override_stops: Option<Vec<OverrideStop>>,
    pub last_ts: Option<EpochMs>,
}

impl RunOverrideState {
    pub fn empty(service_guid: ServiceGuid, run_date: DateYyMmDd) -> Self {
        Self {
            service_guid,
            run_date,
            rid: None,
            is_darwin_only: false,
            is_passenger_svc: None,
            cancelled: false,
            deactivated: false,
            deleted: false,
            diverted_via: None,
            cancel_reason_code: None,
            diversion_reason_code: None,
            late_reason_code: None,
            override_stops: None,
            last_ts: None,
        }
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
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
    pub cancelled: bool,
    pub false_dest: Option<Tiploc>,
    pub affected_by_diversion: bool,
    pub rdelay_mins: Option<i16>,
    pub cancel_reason_code: Option<u16>,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct LiveAssocRecord {
    pub main_rid: Rid,
    pub assoc_rid: Rid,
    pub tiploc: Tiploc,
    pub run_date: DateYyMmDd,
    pub category: AssocCategory,
    pub is_cancelled: bool,
    pub is_deleted: bool,
    pub last_ts: Option<EpochMs>,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct RidAlias {
    pub service_guid: ServiceGuid,
    pub run_date: DateYyMmDd,
    pub train_uid: Option<TrainUid>,
}

#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct FeedReceipt {
    pub last_cfa_ref: Option<String>,
    pub last_cfa_seq: Option<u16>,
    pub last_mca_seq: Option<u16>,
}

// ---------------------------------------------------------------------------
// Dispositions & audit events (outside Store)
// ---------------------------------------------------------------------------

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub enum Disposition {
    Apply,
    Ignore,
    Refuse,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub enum AuditReason {
    StaleTs,
    BindMissD0,
    MissingRunDateD4,
    MissingReviseTarget,
    MissingDeleteTarget,
    AmbiguousStop,
    DarwinOnlyRun,
    OrphanedLive,
    TiplocRenamedActive,
    CfaRefGap,
    CfaSeqGap,
    UnknownCifRecord,
    UnknownDarwinChild,
    DecodeError,
}

#[cfg(not(kani))]
#[macro_export]
macro_rules! audit_detail {
    ($($arg:tt)*) => {
        alloc::format!($($arg)*)
    };
}

#[cfg(kani)]
#[macro_export]
macro_rules! audit_detail {
    ($($arg:tt)*) => {
        alloc::string::String::new()
    };
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct AuditEvent {
    pub reason: AuditReason,
    pub rule_id: &'static str,
    pub service_guid: Option<ServiceGuid>,
    pub run_date: Option<DateYyMmDd>,
    pub rid: Option<Rid>,
    pub detail: String,
}

impl AuditEvent {
    pub fn new(reason: AuditReason, rule_id: &'static str, detail: impl Into<String>) -> Self {
        Self {
            reason,
            rule_id,
            service_guid: None,
            run_date: None,
            rid: None,
            detail: detail.into(),
        }
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct KernelOutcome<S> {
    pub disposition: Disposition,
    pub store: S,
    pub audit_events: Vec<AuditEvent>,
}
