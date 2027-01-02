//! London wall-clock abstraction for `/board`, `/service`, `/network`, and `/pair`.

use chrono::{DateTime, Utc};
use chrono_tz::Europe::London;
use std::sync::{Arc, Mutex};

/// Provides the current London calendar date (`YYMMDD`) and wall-clock time (`HHMM`).
pub trait LondonClock: Send + Sync {
    fn calendar_yymmdd(&self) -> String;
    fn now_hhmm(&self) -> String;
    fn now_iso(&self) -> String;
}

/// Real system clock converted to `Europe/London` (BST/GMT aware).
#[derive(Debug, Default, Clone)]
pub struct SystemLondonClock;

impl LondonClock for SystemLondonClock {
    fn calendar_yymmdd(&self) -> String {
        Utc::now().with_timezone(&London).format("%y%m%d").to_string()
    }

    fn now_hhmm(&self) -> String {
        Utc::now().with_timezone(&London).format("%H%M").to_string()
    }

    fn now_iso(&self) -> String {
        Utc::now().to_rfc3339()
    }
}

/// Fixed clock for deterministic contract tests and simulator replay.
#[derive(Debug, Clone)]
pub struct FixedLondonClock {
    pub date_yymmdd: String,
    pub time_hhmm: String,
    pub iso: String,
}

impl FixedLondonClock {
    pub fn new(date_yymmdd: impl Into<String>, time_hhmm: impl Into<String>) -> Self {
        let d = date_yymmdd.into();
        let t = time_hhmm.into();
        let iso = format_yymmdd_hhmm_iso(&d, &t);
        Self {
            date_yymmdd: d,
            time_hhmm: t,
            iso,
        }
    }
}

impl LondonClock for FixedLondonClock {
    fn calendar_yymmdd(&self) -> String {
        self.date_yymmdd.clone()
    }

    fn now_hhmm(&self) -> String {
        self.time_hhmm.clone()
    }

    fn now_iso(&self) -> String {
        self.iso.clone()
    }
}

/// Dynamic clock updated by the simulator coordinator when replay is active.
#[derive(Clone)]
pub struct SharedSimClock {
    inner: Arc<Mutex<Option<i64>>>,
    fallback: Arc<dyn LondonClock>,
}

impl SharedSimClock {
    pub fn new(inner: Arc<Mutex<Option<i64>>>, fallback: Arc<dyn LondonClock>) -> Self {
        Self { inner, fallback }
    }
}

impl LondonClock for SharedSimClock {
    fn calendar_yymmdd(&self) -> String {
        if let Some(ms) = *self.inner.lock().unwrap() {
            if let Some(dt) = DateTime::from_timestamp_millis(ms) {
                return dt.with_timezone(&London).format("%y%m%d").to_string();
            }
        }
        self.fallback.calendar_yymmdd()
    }

    fn now_hhmm(&self) -> String {
        if let Some(ms) = *self.inner.lock().unwrap() {
            if let Some(dt) = DateTime::from_timestamp_millis(ms) {
                return dt.with_timezone(&London).format("%H%M").to_string();
            }
        }
        self.fallback.now_hhmm()
    }

    fn now_iso(&self) -> String {
        if let Some(ms) = *self.inner.lock().unwrap() {
            if let Some(dt) = DateTime::from_timestamp_millis(ms) {
                return dt.to_rfc3339();
            }
        }
        self.fallback.now_iso()
    }
}

fn format_yymmdd_hhmm_iso(yymmdd: &str, hhmm: &str) -> String {
    if yymmdd.len() == 6 && hhmm.len() == 4 {
        format!(
            "20{}-{}-{}T{}:{}:00Z",
            &yymmdd[0..2],
            &yymmdd[2..4],
            &yymmdd[4..6],
            &hhmm[0..2],
            &hhmm[2..4]
        )
    } else {
        Utc::now().to_rfc3339()
    }
}
