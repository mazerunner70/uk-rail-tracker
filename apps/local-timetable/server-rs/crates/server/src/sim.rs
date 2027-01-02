//! Simulator endpoints (`/sim`, `/sim/state`, `/sim/load`, `/sim/start`,
//! `/sim/pause`, `/sim/reset`, `/sim/stop`, `/sim/jump-next-stop`, `/sim/rate`)
//! (`SCRUM-137`).

use crate::clock::{LondonClock, SharedSimClock, SystemLondonClock};
use crate::state::AppState;
use axum::{
    extract::State,
    http::{HeaderValue, StatusCode},
    response::{Html, IntoResponse, Response},
    Json,
};
use chrono::DateTime;
use serde::{Deserialize, Serialize};
use serde_json::json;
use std::fs;
use std::path::PathBuf;
use std::sync::{Arc, Mutex};

const VALID_RATES: &[i64] = &[0, 1, 5, 20];

const SIM_HTML: &str = r#"<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <title>Journey &amp; Speed Simulator</title>
</head>
<body>
  <h1>Journey &amp; Speed Simulator</h1>
  <p>Powered by server-rs.</p>
</body>
</html>"#;

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SimulatorState {
    pub active: bool,
    pub playing: bool,
    pub bundle_id: Option<String>,
    pub available_bundles: Vec<String>,
    pub rate: i64,
    pub simulated_now_ms: Option<i64>,
    pub simulated_iso: Option<String>,
    pub applied_update_count: usize,
    pub total_update_count: usize,
    pub current_stop_crs: Option<String>,
    pub current_speed_mps: f64,
    pub current_motion: &'static str,
    pub next_stop_crs: Option<String>,
    pub adb_device: Option<String>,
    pub adb_warning: Option<String>,
    pub warnings: Vec<String>,
}

struct SimInner {
    active: bool,
    playing: bool,
    bundle_id: Option<String>,
    rate: i64,
    simulated_now_ms: Option<i64>,
    applied_update_count: usize,
    total_update_count: usize,
    current_stop_crs: Option<String>,
    current_speed_mps: f64,
    current_motion: &'static str,
    next_stop_crs: Option<String>,
    warnings: Vec<String>,
    sqlite_path: Option<PathBuf>,
    stop_times_ms: Vec<(i64, Option<String>)>,
}

pub struct SimulatorCoordinator {
    bundles_dir: PathBuf,
    inner: Mutex<SimInner>,
    clock_ms: Arc<Mutex<Option<i64>>>,
}

impl SimulatorCoordinator {
    pub fn new(bundles_dir: PathBuf) -> Self {
        Self {
            bundles_dir,
            inner: Mutex::new(SimInner {
                active: false,
                playing: false,
                bundle_id: None,
                rate: 1,
                simulated_now_ms: None,
                applied_update_count: 0,
                total_update_count: 0,
                current_stop_crs: None,
                current_speed_mps: 0.0,
                current_motion: "STILL",
                next_stop_crs: None,
                warnings: Vec::new(),
                sqlite_path: None,
                stop_times_ms: Vec::new(),
            }),
            clock_ms: Arc::new(Mutex::new(None)),
        }
    }

    pub fn clock(&self) -> Arc<dyn LondonClock> {
        Arc::new(SharedSimClock::new(
            Arc::clone(&self.clock_ms),
            Arc::new(SystemLondonClock),
        ))
    }

    pub fn clock_header_value(&self) -> Option<String> {
        let inner = self.inner.lock().unwrap();
        if !inner.active {
            return None;
        }
        let ms = inner.simulated_now_ms?;
        DateTime::from_timestamp_millis(ms).map(|dt| dt.to_rfc3339())
    }

    pub fn get_sqlite_path(&self) -> Option<PathBuf> {
        self.inner.lock().unwrap().sqlite_path.clone()
    }

    pub fn list_bundles(&self) -> Vec<String> {
        let Ok(entries) = fs::read_dir(&self.bundles_dir) else {
            return Vec::new();
        };
        let mut names: Vec<String> = entries
            .flatten()
            .filter_map(|e| {
                let p = e.path();
                if p.is_dir() && p.join("bundle.json").exists() {
                    e.file_name().into_string().ok()
                } else {
                    None
                }
            })
            .collect();
        names.sort();
        names
    }

    pub fn get_state(&self) -> SimulatorState {
        let inner = self.inner.lock().unwrap();
        let simulated_iso = inner
            .simulated_now_ms
            .and_then(DateTime::from_timestamp_millis)
            .map(|dt| dt.to_rfc3339());
        SimulatorState {
            active: inner.active,
            playing: inner.playing,
            bundle_id: inner.bundle_id.clone(),
            available_bundles: self.list_bundles(),
            rate: inner.rate,
            simulated_now_ms: inner.simulated_now_ms,
            simulated_iso,
            applied_update_count: inner.applied_update_count,
            total_update_count: inner.total_update_count,
            current_stop_crs: inner.current_stop_crs.clone(),
            current_speed_mps: inner.current_speed_mps,
            current_motion: inner.current_motion,
            next_stop_crs: inner.next_stop_crs.clone(),
            adb_device: None,
            adb_warning: None,
            warnings: inner.warnings.clone(),
        }
    }

    pub fn load_bundle(&self, bundle_id: &str) -> Result<SimulatorState, String> {
        let bundle_path = self.bundles_dir.join(bundle_id).join("bundle.json");
        if !bundle_path.exists() {
            return Err(format!("bundle not found: {bundle_id}"));
        }
        let raw = fs::read_to_string(&bundle_path).map_err(|e| e.to_string())?;
        let val: serde_json::Value = serde_json::from_str(&raw).map_err(|e| e.to_string())?;
        let total_updates = val
            .get("appliedUpdates")
            .and_then(|v| v.as_array())
            .map(Vec::len)
            .unwrap_or(0);
        let start_ms = val
            .get("originTimeMs")
            .and_then(|v| v.as_i64())
            .map(|ms| ms - 5 * 60 * 1000)
            .unwrap_or_else(|| chrono::Utc::now().timestamp_millis());

        let mut stop_times_ms = Vec::new();
        if let Some(stops) = val.get("stops").and_then(|v| v.as_array()) {
            for s in stops {
                if let Some(ts) = s
                    .get("depMs")
                    .or_else(|| s.get("arrMs"))
                    .and_then(|v| v.as_i64())
                {
                    let crs = s.get("crs").and_then(|v| v.as_str()).map(str::to_string);
                    stop_times_ms.push((ts, crs));
                }
            }
        }

        let mut inner = self.inner.lock().unwrap();
        inner.active = true;
        inner.playing = false;
        inner.bundle_id = Some(bundle_id.to_string());
        inner.rate = 1;
        inner.simulated_now_ms = Some(start_ms);
        inner.applied_update_count = 0;
        inner.total_update_count = total_updates;
        inner.current_stop_crs = None;
        inner.current_speed_mps = 0.0;
        inner.current_motion = "STILL";
        inner.next_stop_crs = stop_times_ms.first().and_then(|(_, c)| c.clone());
        inner.warnings.clear();
        inner.stop_times_ms = stop_times_ms;
        *self.clock_ms.lock().unwrap() = Some(start_ms);
        drop(inner);
        Ok(self.get_state())
    }

    pub fn start(&self, rate: Option<i64>) -> Result<SimulatorState, String> {
        let mut inner = self.inner.lock().unwrap();
        if !inner.active {
            return Err("no bundle loaded".to_string());
        }
        if let Some(r) = rate {
            if !VALID_RATES.contains(&r) {
                return Err("rate must be 0, 1, 5, or 20".to_string());
            }
            inner.rate = if r == 0 { 1 } else { r };
        }
        inner.playing = true;
        drop(inner);
        Ok(self.get_state())
    }

    pub fn pause(&self) -> SimulatorState {
        let mut inner = self.inner.lock().unwrap();
        inner.playing = false;
        inner.rate = 0;
        drop(inner);
        self.get_state()
    }

    pub fn set_rate(&self, rate: i64) -> Result<SimulatorState, String> {
        if !VALID_RATES.contains(&rate) {
            return Err("rate must be 0, 1, 5, or 20".to_string());
        }
        let mut inner = self.inner.lock().unwrap();
        inner.rate = rate;
        inner.playing = rate > 0 && inner.active;
        drop(inner);
        Ok(self.get_state())
    }

    pub fn reset(&self) -> SimulatorState {
        let mut inner = self.inner.lock().unwrap();
        inner.playing = false;
        inner.applied_update_count = 0;
        inner.current_speed_mps = 0.0;
        inner.current_motion = "STILL";
        if let Some((first_ms, _)) = inner.stop_times_ms.first() {
            let start = first_ms - 5 * 60 * 1000;
            inner.simulated_now_ms = Some(start);
            *self.clock_ms.lock().unwrap() = Some(start);
        }
        drop(inner);
        self.get_state()
    }

    pub fn stop(&self) -> SimulatorState {
        let mut inner = self.inner.lock().unwrap();
        inner.active = false;
        inner.playing = false;
        inner.bundle_id = None;
        inner.simulated_now_ms = None;
        inner.applied_update_count = 0;
        inner.total_update_count = 0;
        inner.current_stop_crs = None;
        inner.current_speed_mps = 0.0;
        inner.current_motion = "STILL";
        inner.next_stop_crs = None;
        inner.sqlite_path = None;
        inner.stop_times_ms.clear();
        *self.clock_ms.lock().unwrap() = None;
        drop(inner);
        self.get_state()
    }

    pub fn jump_to_next_stop(&self) -> SimulatorState {
        let mut inner = self.inner.lock().unwrap();
        let now = inner.simulated_now_ms.unwrap_or(0);
        let found = inner
            .stop_times_ms
            .iter()
            .enumerate()
            .find(|(_, (t, _))| *t > now)
            .map(|(idx, (ts, crs))| {
                let next = inner
                    .stop_times_ms
                    .get(idx + 1)
                    .and_then(|(_, c)| c.clone());
                (*ts, crs.clone(), next)
            });
        if let Some((ts, crs, next)) = found {
            inner.simulated_now_ms = Some(ts);
            inner.current_stop_crs = crs;
            inner.next_stop_crs = next;
            *self.clock_ms.lock().unwrap() = Some(ts);
        }
        drop(inner);
        self.get_state()
    }
}

fn attach_header(sim: &SimulatorCoordinator, mut resp: Response) -> Response {
    if let Some(val) = sim.clock_header_value() {
        if let Ok(hv) = HeaderValue::from_str(&val) {
            resp.headers_mut().insert("X-Simulated-Clock", hv);
        }
    }
    resp
}

pub async fn sim_html_handler(State(state): State<Arc<AppState>>) -> Response {
    let sim = state.simulator.as_ref().unwrap();
    attach_header(sim, Html(SIM_HTML).into_response())
}

pub async fn sim_state_handler(State(state): State<Arc<AppState>>) -> Response {
    let sim = state.simulator.as_ref().unwrap();
    attach_header(sim, (StatusCode::OK, Json(sim.get_state())).into_response())
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LoadBundleBody {
    pub bundle_id: Option<String>,
}

pub async fn sim_load_handler(
    State(state): State<Arc<AppState>>,
    Json(body): Json<LoadBundleBody>,
) -> Response {
    let sim = state.simulator.as_ref().unwrap();
    let Some(id) = body.bundle_id.filter(|s| !s.is_empty()) else {
        return attach_header(
            sim,
            (
                StatusCode::BAD_REQUEST,
                Json(json!({ "error": "bundleId is required" })),
            )
                .into_response(),
        );
    };
    let resp = match sim.load_bundle(&id) {
        Ok(s) => (StatusCode::OK, Json(s)).into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(json!({ "error": e }))).into_response(),
    };
    attach_header(sim, resp)
}

#[derive(Debug, Default, Deserialize)]
pub struct RateBody {
    pub rate: Option<i64>,
}

pub async fn sim_start_handler(
    State(state): State<Arc<AppState>>,
    body: Option<Json<RateBody>>,
) -> Response {
    let sim = state.simulator.as_ref().unwrap();
    let rate = body.and_then(|b| b.rate);
    let resp = match sim.start(rate) {
        Ok(s) => (StatusCode::OK, Json(s)).into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(json!({ "error": e }))).into_response(),
    };
    attach_header(sim, resp)
}

pub async fn sim_pause_handler(State(state): State<Arc<AppState>>) -> Response {
    let sim = state.simulator.as_ref().unwrap();
    attach_header(sim, (StatusCode::OK, Json(sim.pause())).into_response())
}

pub async fn sim_reset_handler(State(state): State<Arc<AppState>>) -> Response {
    let sim = state.simulator.as_ref().unwrap();
    attach_header(sim, (StatusCode::OK, Json(sim.reset())).into_response())
}

pub async fn sim_stop_handler(State(state): State<Arc<AppState>>) -> Response {
    let sim = state.simulator.as_ref().unwrap();
    attach_header(sim, (StatusCode::OK, Json(sim.stop())).into_response())
}

pub async fn sim_jump_next_stop_handler(State(state): State<Arc<AppState>>) -> Response {
    let sim = state.simulator.as_ref().unwrap();
    attach_header(
        sim,
        (StatusCode::OK, Json(sim.jump_to_next_stop())).into_response(),
    )
}

pub async fn sim_rate_handler(
    State(state): State<Arc<AppState>>,
    Json(body): Json<RateBody>,
) -> Response {
    let sim = state.simulator.as_ref().unwrap();
    let Some(rate) = body.rate else {
        return attach_header(
            sim,
            (
                StatusCode::BAD_REQUEST,
                Json(json!({ "error": "rate must be 0, 1, 5, or 20" })),
            )
                .into_response(),
        );
    };
    let resp = match sim.set_rate(rate) {
        Ok(s) => (StatusCode::OK, Json(s)).into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(json!({ "error": e }))).into_response(),
    };
    attach_header(sim, resp)
}
