//! Native Rust integration test running `contract/board/cases/*.json` directly
//! against the `axum` app (`SCRUM-138`).

use axum::{
    body::{to_bytes, Body},
    http::Request,
};
use rusqlite::{params, Connection};
use serde_json::{json, Value};
use server::{
    build_router,
    clock::FixedLondonClock,
    sim::SimulatorCoordinator,
    state::{AppState, KnownStationRegistry, LoadHandlers, LoadProgress},
};
use std::collections::HashSet;
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::Arc;
use tower::ServiceExt;

const LEGACY_SCHEMA_DDL: &str = r#"
CREATE TABLE IF NOT EXISTS feed_meta (
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS journeys (
    service_guid TEXT PRIMARY KEY,
    train_uid TEXT NOT NULL,
    toc TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'normal',
    origin_crs TEXT NOT NULL DEFAULT '',
    dest_crs TEXT NOT NULL DEFAULT ''
);
CREATE TABLE IF NOT EXISTS calling_points (
    service_guid TEXT NOT NULL,
    seq INTEGER NOT NULL,
    crs TEXT,
    public_arr TEXT,
    public_dep TEXT,
    forecast_arr TEXT,
    forecast_dep TEXT,
    platform TEXT,
    platform_suppressed INTEGER NOT NULL DEFAULT 0,
    train_length INTEGER,
    live_run_date TEXT,
    PRIMARY KEY (service_guid, seq)
);
CREATE TABLE IF NOT EXISTS service_day (
    train_uid TEXT NOT NULL,
    calendar_date TEXT NOT NULL,
    service_guid TEXT NOT NULL,
    cancelled INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (train_uid, calendar_date, service_guid)
);
CREATE TABLE IF NOT EXISTS applied_updates (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    service_guid TEXT NOT NULL,
    update_type TEXT NOT NULL,
    update_run_date TEXT,
    event_tags TEXT,
    applied_at TEXT NOT NULL
);
"#;

fn seed_fixture_db(path: &Path, rows: &Value) {
    let conn = Connection::open(path).unwrap();
    conn.execute_batch(LEGACY_SCHEMA_DDL).unwrap();
    conn.execute(
        "INSERT INTO feed_meta (key, value) VALUES ('load_day', '261214'), ('hd_sequence', '1'), ('loaded_at', '2026-12-14T00:00:00Z')",
        [],
    )
    .unwrap();

    if let Some(services) = rows.get("services").and_then(Value::as_array) {
        for svc in services {
            let guid = svc["serviceGuid"].as_str().unwrap();
            let uid = svc["trainUid"].as_str().unwrap();
            let stops = svc["stops"].as_array().unwrap();
            let origin_crs = stops
                .first()
                .and_then(|s| s["crs"].as_str())
                .unwrap_or("");
            let dest_crs = stops.last().and_then(|s| s["crs"].as_str()).unwrap_or("");
            conn.execute(
                "INSERT INTO journeys (service_guid, train_uid, toc, status, origin_crs, dest_crs) VALUES (?1, ?2, 'LM', 'normal', ?3, ?4)",
                params![guid, uid, origin_crs, dest_crs],
            )
            .unwrap();

            for (idx, stop) in stops.iter().enumerate() {
                let crs = stop.get("crs").and_then(Value::as_str);
                let pub_arr = stop.get("publicArr").and_then(Value::as_str);
                let pub_dep = stop.get("publicDep").and_then(Value::as_str);
                let platform = stop.get("platform").and_then(Value::as_str);
                let plat_sup = stop
                    .get("platformSuppressed")
                    .and_then(Value::as_bool)
                    .unwrap_or(false) as i64;
                let train_len = stop.get("trainLength").and_then(Value::as_i64);

                let live = stop.get("live");
                let fc_arr = live
                    .and_then(|l| l.get("forecastArr"))
                    .and_then(Value::as_str)
                    .or_else(|| stop.get("forecastArr").and_then(Value::as_str));
                let fc_dep = live
                    .and_then(|l| l.get("forecastDep"))
                    .and_then(Value::as_str)
                    .or_else(|| stop.get("forecastDep").and_then(Value::as_str));
                let live_rd = live
                    .and_then(|l| l.get("runDate"))
                    .and_then(Value::as_str)
                    .or_else(|| stop.get("liveRunDate").and_then(Value::as_str));
                let eff_plat = live
                    .and_then(|l| l.get("platform"))
                    .and_then(Value::as_str)
                    .or(platform);
                let eff_sup = live
                    .and_then(|l| l.get("platformSuppressed"))
                    .and_then(Value::as_bool)
                    .map(|b| b as i64)
                    .unwrap_or(plat_sup);
                let eff_len = live
                    .and_then(|l| l.get("trainLength"))
                    .and_then(Value::as_i64)
                    .or(train_len);

                conn.execute(
                    "INSERT INTO calling_points (service_guid, seq, crs, public_arr, public_dep, forecast_arr, forecast_dep, platform, platform_suppressed, train_length, live_run_date) \
                     VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11)",
                    params![
                        guid,
                        (idx as i64) + 1,
                        crs,
                        pub_arr,
                        pub_dep,
                        fc_arr,
                        fc_dep,
                        eff_plat,
                        eff_sup,
                        eff_len,
                        live_rd
                    ],
                )
                .unwrap();
            }

            let cancelled_on: HashSet<&str> = svc
                .get("cancelledOn")
                .and_then(Value::as_array)
                .map(|a| a.iter().filter_map(Value::as_str).collect())
                .unwrap_or_default();

            if let Some(rds) = svc.get("runDates").and_then(Value::as_array) {
                for rd_val in rds {
                    if let Some(rd) = rd_val.as_str() {
                        let cancelled = cancelled_on.contains(rd) as i64;
                        conn.execute(
                            "INSERT INTO service_day (train_uid, calendar_date, service_guid, cancelled) VALUES (?1, ?2, ?3, ?4)",
                            params![uid, rd, guid, cancelled],
                        )
                        .unwrap();
                    }
                }
            }

            if let Some(deact) = svc.get("deactivated").and_then(Value::as_array) {
                for rd_val in deact {
                    if let Some(rd) = rd_val.as_str() {
                        conn.execute(
                            "INSERT INTO applied_updates (service_guid, update_type, update_run_date, event_tags, applied_at) VALUES (?1, 'deactivated', ?2, '[]', '2026-12-14T00:01:00Z')",
                            params![guid, rd],
                        )
                        .unwrap();
                    }
                }
            }

            if let Some(tags) = svc.get("eventTags").and_then(Value::as_array) {
                for tag_entry in tags {
                    if let (Some(rd), Some(list)) = (
                        tag_entry.get("runDate").and_then(Value::as_str),
                        tag_entry.get("tags").and_then(Value::as_array),
                    ) {
                        let tags_json = serde_json::to_string(list).unwrap();
                        conn.execute(
                            "INSERT INTO applied_updates (service_guid, update_type, update_run_date, event_tags, applied_at) VALUES (?1, 'TS', ?2, ?3, '2026-12-14T00:02:00Z')",
                            params![guid, rd, tags_json],
                        )
                        .unwrap();
                    }
                }
            }
        }
    }
}

fn build_query_uri(req: &Value) -> String {
    let kind = req["kind"].as_str().unwrap_or("board");
    let mut parts: Vec<String> = Vec::new();
    if let Some(obj) = req.as_object() {
        for (k, v) in obj {
            if k == "kind" {
                continue;
            }
            if let Some(s) = v.as_str() {
                parts.push(format!("{k}={s}"));
            } else if let Some(n) = v.as_i64() {
                parts.push(format!("{k}={n}"));
            }
        }
    }
    if parts.is_empty() {
        format!("/{kind}")
    } else {
        format!("/{kind}?{}", parts.join("&"))
    }
}

fn contract_cases_dir() -> PathBuf {
    PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../../../contract/board/cases")
}

#[tokio::test]
async fn runs_contract_board_server_cases() {
    let dir = contract_cases_dir();
    let mut paths: Vec<PathBuf> = fs::read_dir(&dir)
        .expect("contract/board/cases directory missing")
        .flatten()
        .map(|e| e.path())
        .filter(|p| p.extension().and_then(|e| e.to_str()) == Some("json"))
        .collect();
    paths.sort();

    let tmp_base = std::env::temp_dir().join(format!("server-rs-contract-{}", std::process::id()));
    fs::create_dir_all(&tmp_base).unwrap();

    let mut executed = 0usize;
    let mut failures = Vec::new();

    for path in &paths {
        let raw = fs::read_to_string(path).unwrap();
        let fixture: Value = serde_json::from_str(&raw).unwrap();
        let scope = fixture["scope"].as_array().cloned().unwrap_or_default();
        if !scope.iter().any(|s| s.as_str() == Some("server")) {
            continue;
        }
        let case_id = fixture["caseId"].as_str().unwrap();
        let expected_list = match fixture.get("expected").and_then(|e| e.get("server")).and_then(Value::as_array) {
            Some(list) => list,
            None => continue,
        };
        let requests = fixture["requests"].as_array().unwrap();
        let now_date = fixture["now"]["date"].as_str().unwrap();
        let now_time = fixture["now"]["time"].as_str().unwrap();
        let cutover = fixture["cutover"].as_str().unwrap_or("0400").to_string();

        let db_path = tmp_base.join(format!("{case_id}.sqlite"));
        let _ = fs::remove_file(&db_path);
        seed_fixture_db(&db_path, &fixture["rows"]);

        let mut geo_codes = HashSet::new();
        if let Some(geo) = fixture
            .get("stations")
            .and_then(|s| s.get("geo"))
            .and_then(Value::as_array)
        {
            for c in geo {
                if let Some(s) = c.as_str() {
                    geo_codes.insert(s.to_string());
                }
            }
        }

        let mut state = AppState::new(db_path.clone(), cutover);
        state.clock = Arc::new(FixedLondonClock::new(now_date, now_time));
        state.known_stations = Arc::new(KnownStationRegistry::new(geo_codes));

        if let Some(mode) = fixture
            .get("simulate")
            .and_then(|s| s.get("unavailable"))
            .and_then(Value::as_str)
        {
            state.forced_read_failure = Some(mode.to_string());
        } else if fixture
            .get("rows")
            .and_then(|r| r.get("fileState"))
            .and_then(Value::as_str)
            == Some("missing")
        {
            let _ = fs::remove_file(&db_path);
        }

        let app = build_router(Arc::new(state));

        for (i, (req_val, exp)) in requests.iter().zip(expected_list.iter()).enumerate() {
            let uri = build_query_uri(req_val);
            let resp = app
                .clone()
                .oneshot(
                    Request::builder()
                        .uri(&uri)
                        .body(Body::empty())
                        .unwrap(),
                )
                .await
                .unwrap();

            let status = resp.status().as_u16();
            let exp_status = exp["status"].as_u64().unwrap() as u16;
            let body_bytes = to_bytes(resp.into_body(), 1024 * 1024).await.unwrap();
            let actual_body: Value = serde_json::from_slice(&body_bytes).unwrap_or(json!({}));

            if status != exp_status {
                failures.push(format!(
                    "{case_id}[{i}] {uri}: status expected {exp_status}, got {status} (body={actual_body})"
                ));
            } else if let Some(exp_body) = exp.get("body") {
                if &actual_body != exp_body {
                    failures.push(format!(
                        "{case_id}[{i}] {uri}: body mismatch\n  expected: {exp_body}\n  actual:   {actual_body}"
                    ));
                }
            }
            executed += 1;
        }
    }

    let _ = fs::remove_dir_all(&tmp_base);
    assert!(executed > 0, "expected to execute contract cases");
    assert!(
        failures.is_empty(),
        "contract failures ({}/{}):\n{}",
        failures.len(),
        executed,
        failures.join("\n\n")
    );
}

struct StubLoadHandlers;
impl LoadHandlers for StubLoadHandlers {
    fn start_load(&self) -> LoadProgress {
        LoadProgress {
            state: "running".to_string(),
            how_far: 10,
            sentence: "Loading timetable...".to_string(),
            timetable_date: Some("261214".to_string()),
        }
    }
    fn get_load_progress(&self) -> LoadProgress {
        LoadProgress::default()
    }
}

#[tokio::test]
async fn smoke_tests_secondary_and_sim_routes_and_metrics() {
    let tmp_dir = std::env::temp_dir().join(format!("server-rs-smoke-{}", std::process::id()));
    fs::create_dir_all(&tmp_dir).unwrap();
    let db_path = tmp_dir.join("test.sqlite");
    seed_fixture_db(
        &db_path,
        &json!({
            "services": [{
                "serviceGuid": "g1",
                "trainUid": "U1",
                "runDates": ["261214"],
                "stops": [
                    { "crs": "BHM", "publicArr": null, "publicDep": "0900" },
                    { "crs": "EUS", "publicArr": "1030", "publicDep": null }
                ]
            }]
        }),
    );
    fs::write(
        tmp_dir.join("network-schematic.json"),
        json!({ "nodes": [], "edges": [] }).to_string(),
    )
    .unwrap();

    let bundle_dir = tmp_dir.join("bundles/demo");
    fs::create_dir_all(&bundle_dir).unwrap();
    fs::write(
        bundle_dir.join("bundle.json"),
        json!({ "originTimeMs": 1_765_702_800_000_i64, "appliedUpdates": [], "stops": [{ "crs": "BHM", "depMs": 1_765_702_800_000_i64 }, { "crs": "EUS", "arrMs": 1_765_708_200_000_i64 }] }).to_string(),
    )
    .unwrap();

    let mut state = AppState::new(db_path, "0400".to_string());
    state.clock = Arc::new(FixedLondonClock::new("261214", "0830"));
    state.load_handlers = Some(Arc::new(StubLoadHandlers));
    state.simulator = Some(Arc::new(SimulatorCoordinator::new(tmp_dir.join("bundles"))));
    let app = build_router(Arc::new(state));

    // /network, /network-map, /load, /pair, /service/alternatives
    for (method, uri, body) in [
        ("GET", "/network", None),
        ("GET", "/network-map", None),
        ("GET", "/load", None),
        ("POST", "/load", None),
        (
            "POST",
            "/pair",
            Some(json!({ "earlierCrs": "BHM", "laterCrs": "EUS" }).to_string()),
        ),
        ("GET", "/service/alternatives?guid=g1&runDate=261214", None),
        ("GET", "/sim", None),
        ("GET", "/sim/state", None),
        (
            "POST",
            "/sim/load",
            Some(json!({ "bundleId": "demo" }).to_string()),
        ),
        ("POST", "/sim/start", Some(json!({ "rate": 5 }).to_string())),
        ("POST", "/sim/pause", Some("{}".to_string())),
        ("POST", "/sim/jump-next-stop", Some("{}".to_string())),
        ("POST", "/sim/rate", Some(json!({ "rate": 20 }).to_string())),
        ("POST", "/sim/reset", Some("{}".to_string())),
        ("POST", "/sim/stop", Some("{}".to_string())),
    ] {
        let mut builder = Request::builder().method(method).uri(uri);
        let req_body = if let Some(b) = body {
            builder = builder.header("content-type", "application/json");
            Body::from(b)
        } else {
            Body::empty()
        };
        let resp = app.clone().oneshot(builder.body(req_body).unwrap()).await.unwrap();
        assert!(
            resp.status().is_success(),
            "{method} {uri} failed with {}",
            resp.status()
        );
    }

    // Check /health reports recorded HTTP counters
    let resp = app
        .clone()
        .oneshot(Request::builder().uri("/health").body(Body::empty()).unwrap())
        .await
        .unwrap();
    assert_eq!(resp.status(), 200);
    let bytes = to_bytes(resp.into_body(), 1024 * 1024).await.unwrap();
    let health: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(health["ok"], true);
    assert!(health["status_2xx"].as_u64().unwrap() >= 14);
    assert_eq!(health["status_5xx"], 0);

    let _ = fs::remove_dir_all(&tmp_dir);
}

#[tokio::test]
async fn target_schema_hides_wet_ors_platsup_and_surfaces_accuracy_fields() {
    let tmp_dir = std::env::temp_dir().join(format!("server-rs-target-{}", std::process::id()));
    fs::create_dir_all(&tmp_dir).unwrap();
    let db_path = tmp_dir.join("target.sqlite");
    let conn = Connection::open(&db_path).unwrap();
    adapters::schema::init_db(&conn).unwrap();

    conn.execute(
        "INSERT INTO journeys (service_guid, train_uid, date_runs_from, date_runs_to, days_run, train_status, toc, stp_indicator, origin_crs, dest_crs, is_passenger) \
         VALUES ('G-T1', 'T12345', '261214', '261215', '1111111', 'P', 'LM', 'P', 'BHM', 'EUS', 1)",
        [],
    )
    .unwrap();
    conn.execute(
        "INSERT INTO calling_points (service_guid, seq, stop_key, tiploc, crs, public_dep, planned_platform, call_kind) \
         VALUES ('G-T1', 1, 'BHM| |0900| | ', 'BHAMNWS', 'BHM', '0900', '4A', 'call')",
        [],
    )
    .unwrap();
    conn.execute(
        "INSERT INTO calling_points (service_guid, seq, stop_key, tiploc, crs, public_arr, planned_platform, call_kind) \
         VALUES ('G-T1', 2, 'EUS|1030| | | ', 'EUSTON', 'EUS', '1030', '1', 'call')",
        [],
    )
    .unwrap();
    conn.execute(
        "INSERT INTO service_day (train_uid, calendar_date, service_guid, cancelled_by_stp) VALUES ('T12345', '261214', 'G-T1', 0)",
        [],
    )
    .unwrap();
    conn.execute(
        "INSERT INTO live_stops (service_guid, run_date, stop_key, dep_wet, platsup, cis_platsup, dep_delayed, suppr) \
         VALUES ('G-T1', '261214', 'BHM| |0900| | ', '0917', 0, 1, 1, 1)",
        [],
    )
    .unwrap();
    drop(conn);

    let mut state = AppState::new(db_path, "0400".to_string());
    state.clock = Arc::new(FixedLondonClock::new("261214", "0830"));
    let app = build_router(Arc::new(state));

    let resp = app
        .clone()
        .oneshot(
            Request::builder()
                .uri("/board?crs=BHM&mode=departures")
                .body(Body::empty())
                .unwrap(),
        )
        .await
        .unwrap();
    assert_eq!(resp.status(), 200);
    let bytes = to_bytes(resp.into_body(), 1024 * 1024).await.unwrap();
    let body: Value = serde_json::from_slice(&bytes).unwrap();
    let train = &body["trains"][0];
    let board = &train["board"];

    // wet (0917) must NEVER appear on the wire
    assert!(board["forecastDep"].is_null());
    assert_eq!(board["dep"], "0900");
    // planned_platform surfaced when live platform is absent
    assert_eq!(board["platform"], "4A");
    // cis_platsup=1 sets platformSuppressed=true via platsup || cis_platsup
    assert_eq!(board["platformSuppressed"], true);
    // per-stop can and delayed surfaced
    assert_eq!(board["can"], true);
    assert_eq!(board["delayed"], true);
    assert_eq!(train["statusLabel"], "delayed");

    let _ = fs::remove_dir_all(&tmp_dir);
}
