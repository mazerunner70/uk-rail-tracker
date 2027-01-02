//! HTTP status/error counters and loopback `/health` JSON snapshot (`SCRUM-141`).
//!
//! Mirrors the `feed-recorder` monitoring pattern: a 5-min systemd timer polls
//! `http://127.0.0.1:8086/health` and publishes deltas to CloudWatch namespace
//! `urt-lt/server-rs`.

use axum::{
    extract::{MatchedPath, Request, State},
    http::StatusCode,
    middleware::Next,
    response::{IntoResponse, Response},
    Json,
};
use chrono::{DateTime, Utc};
use serde::Serialize;
use std::collections::BTreeMap;
use std::sync::{
    atomic::{AtomicU64, Ordering},
    Arc, Mutex,
};

#[derive(Debug, Default)]
pub struct RouteCounters {
    pub total: u64,
    pub status_2xx: u64,
    pub status_3xx: u64,
    pub status_4xx: u64,
    pub status_5xx: u64,
}

#[derive(Debug, Clone, Serialize)]
pub struct RouteCountersSnapshot {
    pub total: u64,
    pub status_2xx: u64,
    pub status_3xx: u64,
    pub status_4xx: u64,
    pub status_5xx: u64,
}

#[derive(Debug)]
pub struct HttpMetrics {
    pub started_at: DateTime<Utc>,
    pub total_requests: AtomicU64,
    pub status_2xx: AtomicU64,
    pub status_3xx: AtomicU64,
    pub status_4xx: AtomicU64,
    pub status_5xx: AtomicU64,
    pub non_200_3xx: AtomicU64,
    pub by_route: Mutex<BTreeMap<String, RouteCounters>>,
}

impl Default for HttpMetrics {
    fn default() -> Self {
        Self::new()
    }
}

#[derive(Debug, Clone, Serialize)]
pub struct HealthSnapshot {
    pub ok: bool,
    pub service: &'static str,
    pub started_at: DateTime<Utc>,
    pub uptime_secs: u64,
    pub total_requests: u64,
    pub status_2xx: u64,
    pub status_3xx: u64,
    pub status_4xx: u64,
    pub status_5xx: u64,
    pub non_200_3xx: u64,
    pub by_route: BTreeMap<String, RouteCountersSnapshot>,
}

impl HttpMetrics {
    pub fn new() -> Self {
        Self {
            started_at: Utc::now(),
            total_requests: AtomicU64::new(0),
            status_2xx: AtomicU64::new(0),
            status_3xx: AtomicU64::new(0),
            status_4xx: AtomicU64::new(0),
            status_5xx: AtomicU64::new(0),
            non_200_3xx: AtomicU64::new(0),
            by_route: Mutex::new(BTreeMap::new()),
        }
    }

    pub fn record(&self, route: &str, status: StatusCode) {
        let code = status.as_u16();
        self.total_requests.fetch_add(1, Ordering::Relaxed);
        if (200..300).contains(&code) {
            self.status_2xx.fetch_add(1, Ordering::Relaxed);
        } else if (300..400).contains(&code) {
            self.status_3xx.fetch_add(1, Ordering::Relaxed);
        } else if (400..500).contains(&code) {
            self.status_4xx.fetch_add(1, Ordering::Relaxed);
            self.non_200_3xx.fetch_add(1, Ordering::Relaxed);
        } else if code >= 500 {
            self.status_5xx.fetch_add(1, Ordering::Relaxed);
            self.non_200_3xx.fetch_add(1, Ordering::Relaxed);
        } else {
            self.non_200_3xx.fetch_add(1, Ordering::Relaxed);
        }

        let mut map = self.by_route.lock().unwrap();
        let entry = map.entry(route.to_string()).or_default();
        entry.total += 1;
        if (200..300).contains(&code) {
            entry.status_2xx += 1;
        } else if (300..400).contains(&code) {
            entry.status_3xx += 1;
        } else if (400..500).contains(&code) {
            entry.status_4xx += 1;
        } else if code >= 500 {
            entry.status_5xx += 1;
        }
    }

    pub fn snapshot(&self, now: DateTime<Utc>) -> HealthSnapshot {
        let uptime_secs = (now - self.started_at).num_seconds().max(0) as u64;
        let map = self.by_route.lock().unwrap();
        let by_route = map
            .iter()
            .map(|(k, v)| {
                (
                    k.clone(),
                    RouteCountersSnapshot {
                        total: v.total,
                        status_2xx: v.status_2xx,
                        status_3xx: v.status_3xx,
                        status_4xx: v.status_4xx,
                        status_5xx: v.status_5xx,
                    },
                )
            })
            .collect();

        HealthSnapshot {
            ok: true,
            service: "server-rs",
            started_at: self.started_at,
            uptime_secs,
            total_requests: self.total_requests.load(Ordering::Relaxed),
            status_2xx: self.status_2xx.load(Ordering::Relaxed),
            status_3xx: self.status_3xx.load(Ordering::Relaxed),
            status_4xx: self.status_4xx.load(Ordering::Relaxed),
            status_5xx: self.status_5xx.load(Ordering::Relaxed),
            non_200_3xx: self.non_200_3xx.load(Ordering::Relaxed),
            by_route,
        }
    }
}

/// Axum middleware recording HTTP status class counts and per-route totals.
/// Skips `/health` so monitoring polls don't pollute traffic metrics.
pub async fn metrics_middleware(
    State(metrics): State<Arc<HttpMetrics>>,
    req: Request,
    next: Next,
) -> Response {
    let route = req
        .extensions()
        .get::<MatchedPath>()
        .map(|p| p.as_str().to_string())
        .unwrap_or_else(|| req.uri().path().to_string());
    let resp = next.run(req).await;
    if route != "/health" {
        metrics.record(&route, resp.status());
    }
    resp
}

/// Returns the JSON health & HTTP status snapshot.
pub async fn health_handler(State(metrics): State<Arc<HttpMetrics>>) -> impl IntoResponse {
    (StatusCode::OK, Json(metrics.snapshot(Utc::now())))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn records_status_classes_and_per_route_counts() {
        let m = HttpMetrics::new();
        m.record("/board", StatusCode::OK);
        m.record("/board", StatusCode::NOT_MODIFIED);
        m.record("/board", StatusCode::BAD_REQUEST);
        m.record("/service", StatusCode::SERVICE_UNAVAILABLE);

        let snap = m.snapshot(Utc::now());
        assert!(snap.ok);
        assert_eq!(snap.total_requests, 4);
        assert_eq!(snap.status_2xx, 1);
        assert_eq!(snap.status_3xx, 1);
        assert_eq!(snap.status_4xx, 1);
        assert_eq!(snap.status_5xx, 1);
        assert_eq!(snap.non_200_3xx, 2);
        assert_eq!(snap.by_route["/board"].status_4xx, 1);
        assert_eq!(snap.by_route["/service"].status_5xx, 1);
    }
}
