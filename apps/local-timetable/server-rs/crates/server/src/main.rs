//! HTTP server binary (KDD-008 wire parity + Epic 4 monitoring).

use anyhow::Result;
use server::{
    board_logic::parse_cutover, build_health_router, build_router, sim::SimulatorCoordinator,
    state::AppState,
};
use std::env;
use std::net::SocketAddr;
use std::path::PathBuf;
use std::sync::Arc;
use tokio::net::TcpListener;
use tracing::{info, warn};

#[tokio::main]
async fn main() -> Result<()> {
    tracing_subscriber::fmt()
        .with_env_filter(
            tracing_subscriber::EnvFilter::try_from_default_env()
                .unwrap_or_else(|_| tracing_subscriber::EnvFilter::new("info")),
        )
        .init();

    let port: u16 = env::var("PORT")
        .ok()
        .and_then(|v| v.parse().ok())
        .unwrap_or(8080);
    let health_port: u16 = env::var("HEALTH_PORT")
        .ok()
        .and_then(|v| v.parse().ok())
        .unwrap_or(8086);
    let sqlite_path = PathBuf::from(
        env::var("SQLITE_PATH").unwrap_or_else(|_| "/data/timetable-rs.sqlite".to_string()),
    );
    let cutover_raw = env::var("BOARD_CUTOVER").ok();
    let cutover = parse_cutover(cutover_raw.as_deref(), |msg| warn!("{msg}"));

    let mut state = AppState::new(sqlite_path, cutover);
    if let Ok(schematic) = env::var("NETWORK_SCHEMATIC_PATH") {
        state.network_schematic_path = Some(PathBuf::from(schematic));
    }

    if env::var("SIMULATOR_MODE").as_deref() == Ok("1") {
        let bundles_dir = env::var("SIM_BUNDLES_DIR")
            .map(PathBuf::from)
            .unwrap_or_else(|_| PathBuf::from("/data/sim-bundles"));
        let sim = Arc::new(SimulatorCoordinator::new(bundles_dir));
        state.clock = sim.clock();
        state.simulator = Some(sim);
        info!("simulator mode enabled (/sim/* routes mounted)");
    }

    let state = Arc::new(state);
    let metrics = Arc::clone(&state.metrics);

    let health_bind: std::net::IpAddr = env::var("HEALTH_BIND")
        .ok()
        .and_then(|v| v.parse().ok())
        .unwrap_or_else(|| std::net::IpAddr::from([127, 0, 0, 1]));
    let health_addr = SocketAddr::from((health_bind, health_port));
    let health_listener = TcpListener::bind(health_addr).await?;
    info!(%health_addr, "server-rs loopback health endpoint listening");
    let health_task = tokio::spawn(async move {
        let _ = axum::serve(health_listener, build_health_router(metrics)).await;
    });

    let app_addr = SocketAddr::from(([0, 0, 0, 0], port));
    let app_listener = TcpListener::bind(app_addr).await?;
    info!(%app_addr, "server-rs HTTP server listening");

    axum::serve(app_listener, build_router(state)).await?;
    health_task.abort();
    Ok(())
}
