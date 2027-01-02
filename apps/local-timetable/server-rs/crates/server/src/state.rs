//! Shared application state, load progress hooks, and known-station registry.

use crate::clock::{LondonClock, SystemLondonClock};
use crate::metrics::HttpMetrics;
use crate::sim::SimulatorCoordinator;
use rusqlite::Connection;
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, HashSet};
use std::path::PathBuf;
use std::sync::{Arc, Mutex};

/// Load job state returned by `GET /load` and `POST /load`.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct LoadProgress {
    pub state: String,
    pub how_far: u32,
    pub sentence: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub timetable_date: Option<String>,
}

impl Default for LoadProgress {
    fn default() -> Self {
        Self {
            state: "idle".to_string(),
            how_far: 0,
            sentence: "No timetable load in progress.".to_string(),
            timetable_date: None,
        }
    }
}

/// Optional handler hooks for `/load` (`GET`/`POST`).
pub trait LoadHandlers: Send + Sync {
    fn start_load(&self) -> LoadProgress;
    fn get_load_progress(&self) -> LoadProgress;
}

/// In-memory memo of known CRS station codes per DB generation.
#[derive(Debug, Default)]
pub struct KnownStationRegistry {
    geo_codes: HashSet<String>,
    memo: Mutex<BTreeMap<String, (String, HashSet<String>)>>,
}

impl KnownStationRegistry {
    pub fn new(geo_codes: HashSet<String>) -> Self {
        Self {
            geo_codes,
            memo: Mutex::new(BTreeMap::new()),
        }
    }

    pub fn is_known(&self, conn: &Connection, sqlite_path: &str, crs: &str) -> bool {
        if self.geo_codes.contains(crs) {
            return true;
        }
        let gen = read_generation(conn);
        let mut memo = self.memo.lock().unwrap();
        let needs_refresh = match memo.get(sqlite_path) {
            Some((cached_gen, _)) => cached_gen != &gen,
            None => true,
        };
        if needs_refresh {
            let codes = read_timetable_codes(conn);
            memo.insert(sqlite_path.to_string(), (gen, codes));
        }
        memo.get(sqlite_path)
            .map(|(_, codes)| codes.contains(crs))
            .unwrap_or(false)
    }
}

fn read_generation(conn: &Connection) -> String {
    // Support both legacy `feed_meta` and target `feed_receipt`.
    let has_feed_meta = conn
        .query_row(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='feed_meta'",
            [],
            |_| Ok(()),
        )
        .is_ok();
    if has_feed_meta {
        let mut stmt = match conn.prepare(
            "SELECT key, value FROM feed_meta WHERE key IN ('load_day', 'hd_sequence', 'loaded_at')",
        ) {
            Ok(s) => s,
            Err(_) => return String::new(),
        };
        let mut map = BTreeMap::new();
        if let Ok(rows) = stmt.query_map([], |r| {
            Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?))
        }) {
            for row in rows.flatten() {
                map.insert(row.0, row.1);
            }
        }
        return format!(
            "{}|{}|{}",
            map.get("load_day").map(String::as_str).unwrap_or(""),
            map.get("hd_sequence").map(String::as_str).unwrap_or(""),
            map.get("loaded_at").map(String::as_str).unwrap_or(""),
        );
    }

    let has_receipt = conn
        .query_row(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='feed_receipt'",
            [],
            |_| Ok(()),
        )
        .is_ok();
    if has_receipt {
        let row: rusqlite::Result<(String, String, String)> = conn.query_row(
            "SELECT COALESCE(file_name,''), COALESCE(file_seq,''), COALESCE(applied_at,'') \
             FROM feed_receipt ORDER BY applied_at DESC LIMIT 1",
            [],
            |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?)),
        );
        if let Ok((f, s, a)) = row {
            return format!("{f}|{s}|{a}");
        }
    }
    String::new()
}

fn read_timetable_codes(conn: &Connection) -> HashSet<String> {
    let sql = r#"
        SELECT DISTINCT cp.crs AS crs
        FROM calling_points cp
        WHERE cp.crs IS NOT NULL
          AND (
            (cp.public_arr IS NOT NULL AND cp.public_arr NOT IN ('', '0000'))
            OR (cp.public_dep IS NOT NULL AND cp.public_dep NOT IN ('', '0000'))
            OR (cp.public_dep = '0000'
                AND cp.seq = (SELECT MIN(lo.seq) FROM calling_points lo WHERE lo.service_guid = cp.service_guid))
            OR (cp.public_arr = '0000'
                AND cp.seq = (SELECT MAX(hi.seq) FROM calling_points hi WHERE hi.service_guid = cp.service_guid))
          )"#;
    let mut set = HashSet::new();
    if let Ok(mut stmt) = conn.prepare(sql) {
        if let Ok(rows) = stmt.query_map([], |r| r.get::<_, String>(0)) {
            for row in rows.flatten() {
                set.insert(row);
            }
        }
    }
    set
}

/// Global application state shared across all `axum` handlers.
pub struct AppState {
    pub sqlite_path: PathBuf,
    pub network_schematic_path: Option<PathBuf>,
    pub cutover: String,
    pub clock: Arc<dyn LondonClock>,
    pub known_stations: Arc<KnownStationRegistry>,
    pub load_handlers: Option<Arc<dyn LoadHandlers>>,
    pub metrics: Arc<HttpMetrics>,
    pub simulator: Option<Arc<SimulatorCoordinator>>,
    /// Optional forced read failure reason for contract testing (e.g. `locked`, `deleted`, `missing`, `older-schema`).
    pub forced_read_failure: Option<String>,
}

impl AppState {
    pub fn new(sqlite_path: PathBuf, cutover: String) -> Self {
        Self {
            sqlite_path,
            network_schematic_path: None,
            cutover,
            clock: Arc::new(SystemLondonClock),
            known_stations: Arc::new(KnownStationRegistry::default()),
            load_handlers: None,
            metrics: Arc::new(HttpMetrics::new()),
            simulator: None,
            forced_read_failure: None,
        }
    }

    pub fn effective_sqlite_path(&self) -> PathBuf {
        if let Some(sim) = &self.simulator {
            if let Some(p) = sim.get_sqlite_path() {
                return p;
            }
        }
        self.sqlite_path.clone()
    }
}
