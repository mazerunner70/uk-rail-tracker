//! Rust HTTP server library (KDD-008 wire parity + Epic 4 monitoring).

pub mod board_logic;
pub mod clock;
pub mod metrics;
pub mod routes;
pub mod sim;
pub mod state;
pub mod views;

use axum::{
    middleware,
    routing::{get, post},
    Router,
};
use std::sync::Arc;
use tower_http::compression::CompressionLayer;

pub use state::{AppState, KnownStationRegistry, LoadHandlers, LoadProgress};

/// Builds the main `axum::Router` with all HTTP endpoints, gzip compression,
/// and status/error metrics middleware.
pub fn build_router(state: Arc<AppState>) -> Router {
    let mut router = Router::new()
        .route("/board", get(routes::board_handler))
        .route("/service", get(routes::service_handler))
        .route(
            "/service/alternatives",
            get(routes::service_alternatives_handler),
        )
        .route("/network", get(routes::network_handler))
        .route("/network-map", get(routes::network_map_handler))
        .route("/load", get(routes::load_get_handler).post(routes::load_post_handler))
        .route("/pair", post(routes::pair_handler))
        .route("/health", get(routes::app_health_handler));

    if state.simulator.is_some() {
        router = router
            .route("/sim", get(sim::sim_html_handler))
            .route("/sim/state", get(sim::sim_state_handler))
            .route("/sim/load", post(sim::sim_load_handler))
            .route("/sim/start", post(sim::sim_start_handler))
            .route("/sim/pause", post(sim::sim_pause_handler))
            .route("/sim/reset", post(sim::sim_reset_handler))
            .route("/sim/stop", post(sim::sim_stop_handler))
            .route("/sim/jump-next-stop", post(sim::sim_jump_next_stop_handler))
            .route("/sim/rate", post(sim::sim_rate_handler));
    }

    router
        .layer(CompressionLayer::new())
        .layer(middleware::from_fn_with_state(
            Arc::clone(&state.metrics),
            metrics::metrics_middleware,
        ))
        .with_state(state)
}

/// Builds the loopback-only health router for CloudWatch metric polling (`SCRUM-141`).
pub fn build_health_router(metrics: Arc<metrics::HttpMetrics>) -> Router {
    Router::new()
        .route("/health", get(metrics::health_handler))
        .with_state(metrics)
}
