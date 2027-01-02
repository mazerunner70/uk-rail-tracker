//! Axum HTTP route handlers for KDD-008 wire parity (`SCRUM-139`, `SCRUM-140`).

use crate::board_logic::{validate_board_params, validate_service_params, BoardMode, BoardParams};
use crate::metrics::health_handler;
use crate::state::AppState;
use crate::views::{
    build_board_answer, build_network_answer, build_service_alternatives_answer,
    build_service_detail_answer, build_station_pair_answer, read_network_map, BoardOutcome,
    ServiceOutcome,
};
use axum::{
    extract::{Query, State},
    http::{HeaderValue, StatusCode},
    response::{IntoResponse, Response},
    Json,
};
use serde::Deserialize;
use serde_json::json;
use std::collections::HashMap;
use std::sync::Arc;

fn with_sim_header(state: &AppState, mut resp: Response) -> Response {
    if let Some(sim) = &state.simulator {
        if let Some(val) = sim.clock_header_value() {
            if let Ok(hv) = HeaderValue::from_str(&val) {
                resp.headers_mut().insert("X-Simulated-Clock", hv);
            }
        }
    }
    resp
}

pub async fn board_handler(
    State(state): State<Arc<AppState>>,
    Query(params): Query<HashMap<String, String>>,
) -> Response {
    let validated = match validate_board_params(&params, &state.cutover) {
        Ok(p) => p,
        Err(msg) => {
            return with_sim_header(
                &state,
                (StatusCode::BAD_REQUEST, Json(json!({ "error": msg }))).into_response(),
            );
        }
    };
    let sqlite_path = state.effective_sqlite_path();
    let forced = state.forced_read_failure.as_deref();

    let outcome = match validated {
        BoardParams::Legacy { crs, to_crs } => build_board_answer(
            &sqlite_path,
            forced,
            state.clock.as_ref(),
            &state.known_stations,
            &state.cutover,
            &crs,
            to_crs.as_deref(),
            None,
        ),
        BoardParams::ServiceDay {
            crs,
            to_crs,
            mode,
            after,
            before,
            limit,
        } => build_board_answer(
            &sqlite_path,
            forced,
            state.clock.as_ref(),
            &state.known_stations,
            &state.cutover,
            &crs,
            to_crs.as_deref(),
            Some((mode, after.as_deref(), before.as_deref(), limit)),
        ),
    };

    let resp = match outcome {
        BoardOutcome::Legacy(ans) => (StatusCode::OK, Json(ans)).into_response(),
        BoardOutcome::ServiceDay(ans) => (StatusCode::OK, Json(ans)).into_response(),
        BoardOutcome::UnknownCrs => (
            StatusCode::BAD_REQUEST,
            Json(json!({ "error": "unknown crs" })),
        )
            .into_response(),
        BoardOutcome::UnknownToCrs => (
            StatusCode::BAD_REQUEST,
            Json(json!({ "error": "unknown toCrs" })),
        )
            .into_response(),
        BoardOutcome::Failure(f) => (StatusCode::SERVICE_UNAVAILABLE, Json(f)).into_response(),
    };
    with_sim_header(&state, resp)
}

pub async fn service_handler(
    State(state): State<Arc<AppState>>,
    Query(params): Query<HashMap<String, String>>,
) -> Response {
    let validated = match validate_service_params(&params) {
        Ok(p) => p,
        Err(msg) => {
            return with_sim_header(
                &state,
                (StatusCode::BAD_REQUEST, Json(json!({ "error": msg }))).into_response(),
            );
        }
    };
    let sqlite_path = state.effective_sqlite_path();
    let outcome = build_service_detail_answer(
        &sqlite_path,
        state.forced_read_failure.as_deref(),
        state.clock.as_ref(),
        &validated.guid,
        validated.run_date.as_deref(),
    );
    let resp = match outcome {
        ServiceOutcome::Ok(ans) => (StatusCode::OK, Json(ans)).into_response(),
        ServiceOutcome::NotFound => (
            StatusCode::NOT_FOUND,
            Json(json!({ "error": "service not found" })),
        )
            .into_response(),
        ServiceOutcome::Failure(f) => (StatusCode::SERVICE_UNAVAILABLE, Json(f)).into_response(),
    };
    with_sim_header(&state, resp)
}

pub async fn service_alternatives_handler(
    State(state): State<Arc<AppState>>,
    Query(params): Query<HashMap<String, String>>,
) -> Response {
    let validated = match validate_service_params(&params) {
        Ok(p) => p,
        Err(msg) => {
            return with_sim_header(
                &state,
                (StatusCode::BAD_REQUEST, Json(json!({ "error": msg }))).into_response(),
            );
        }
    };
    let origin_override = params
        .get("originCrs")
        .map(|s| s.trim().to_ascii_uppercase())
        .filter(|s| !s.is_empty());
    let dest_override = params
        .get("destCrs")
        .map(|s| s.trim().to_ascii_uppercase())
        .filter(|s| !s.is_empty());
    let sqlite_path = state.effective_sqlite_path();
    let res = build_service_alternatives_answer(
        &sqlite_path,
        state.forced_read_failure.as_deref(),
        state.clock.as_ref(),
        &state.known_stations,
        &state.cutover,
        &validated.guid,
        validated.run_date.as_deref(),
        origin_override.as_deref(),
        dest_override.as_deref(),
    );
    let resp = match res {
        Ok(Some(ans)) => (StatusCode::OK, Json(ans)).into_response(),
        Ok(None) => (
            StatusCode::NOT_FOUND,
            Json(json!({ "error": "service not found" })),
        )
            .into_response(),
        Err(f) => (StatusCode::SERVICE_UNAVAILABLE, Json(f)).into_response(),
    };
    with_sim_header(&state, resp)
}

pub async fn network_handler(
    State(state): State<Arc<AppState>>,
    Query(params): Query<HashMap<String, String>>,
) -> Response {
    let since = params.get("since").and_then(|s| s.parse::<i64>().ok());
    let generation = params.get("generation").map(String::as_str);
    let sqlite_path = state.effective_sqlite_path();
    let resp = match build_network_answer(
        &sqlite_path,
        state.forced_read_failure.as_deref(),
        state.clock.as_ref(),
        since,
        generation,
    ) {
        Ok(ans) => (StatusCode::OK, Json(ans)).into_response(),
        Err(f) => (StatusCode::SERVICE_UNAVAILABLE, Json(f)).into_response(),
    };
    with_sim_header(&state, resp)
}

pub async fn network_map_handler(State(state): State<Arc<AppState>>) -> Response {
    let sqlite_path = state.effective_sqlite_path();
    let resp = match read_network_map(&sqlite_path, state.network_schematic_path.as_deref()) {
        Ok(val) => (StatusCode::OK, Json(val)).into_response(),
        Err(f) => (StatusCode::SERVICE_UNAVAILABLE, Json(f)).into_response(),
    };
    with_sim_header(&state, resp)
}

pub async fn load_get_handler(State(state): State<Arc<AppState>>) -> Response {
    let resp = match &state.load_handlers {
        Some(h) => (StatusCode::OK, Json(h.get_load_progress())).into_response(),
        None => (
            StatusCode::SERVICE_UNAVAILABLE,
            Json(json!({ "error": "load not configured" })),
        )
            .into_response(),
    };
    with_sim_header(&state, resp)
}

pub async fn load_post_handler(State(state): State<Arc<AppState>>) -> Response {
    let resp = match &state.load_handlers {
        Some(h) => (StatusCode::ACCEPTED, Json(h.start_load())).into_response(),
        None => (
            StatusCode::SERVICE_UNAVAILABLE,
            Json(json!({ "error": "load not configured" })),
        )
            .into_response(),
    };
    with_sim_header(&state, resp)
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PairRequest {
    pub earlier_crs: Option<String>,
    pub later_crs: Option<String>,
}

pub async fn pair_handler(
    State(state): State<Arc<AppState>>,
    Json(body): Json<PairRequest>,
) -> Response {
    let (Some(earlier), Some(later)) = (
        body.earlier_crs.filter(|s| !s.is_empty()),
        body.later_crs.filter(|s| !s.is_empty()),
    ) else {
        return with_sim_header(
            &state,
            (
                StatusCode::BAD_REQUEST,
                Json(json!({ "error": "earlierCrs and laterCrs required" })),
            )
                .into_response(),
        );
    };
    let sqlite_path = state.effective_sqlite_path();
    let resp = match build_station_pair_answer(
        &sqlite_path,
        state.forced_read_failure.as_deref(),
        state.clock.as_ref(),
        &earlier,
        &later,
    ) {
        Ok(ans) => (StatusCode::OK, Json(ans)).into_response(),
        Err(f) => (StatusCode::SERVICE_UNAVAILABLE, Json(f)).into_response(),
    };
    with_sim_header(&state, resp)
}

pub async fn app_health_handler(State(state): State<Arc<AppState>>) -> Response {
    health_handler(State(Arc::clone(&state.metrics)))
        .await
        .into_response()
}

// Keep unused-import silence away if BoardMode is referenced through routes
#[allow(dead_code)]
fn _mode_marker(_: BoardMode) {}
