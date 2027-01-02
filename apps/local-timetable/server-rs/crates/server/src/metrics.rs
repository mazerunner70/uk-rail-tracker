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

#[derive(Debug, Clone, Default, Serialize)]
pub struct SpoolMetricsSnapshot {
    pub last_poll_at: Option<DateTime<Utc>>,
    pub last_message_at: Option<DateTime<Utc>>,
    pub lag_bytes: u64,
    pub unread_files: u64,
    pub stall_secs: u64,
    pub applied_total: u64,
    pub ignored_total: u64,
    pub refused_total: u64,
    pub dead_letter_total: u64,
    pub inv06_failures_total: u64,
    pub s3_gap_recoveries_total: u64,
}

#[derive(Debug, Clone, Default, Serialize)]
pub struct CifTypeMetricsSnapshot {
    pub last_applied_at: Option<DateTime<Utc>>,
    pub last_file_name: Option<String>,
    pub last_extract_date: Option<String>,
    pub last_sequence: Option<u32>,
    pub age_secs: u64,
    pub mirror_to_apply_lag_secs: u64,
    pub records_read: u64,
    pub bs_new: u64,
    pub bs_revise: u64,
    pub bs_delete: u64,
    pub aa_count: u64,
    pub ti_count: u64,
    pub ta_count: u64,
    pub td_count: u64,
    pub ignored_skipped: u64,
    pub service_days_written: u64,
    pub parse_failures_total: u64,
    pub apply_failures_total: u64,
    pub seq_gap_total: u64,
    pub seq_ooo_total: u64,
    pub seq_dup_total: u64,
}

#[derive(Debug, Clone, Default, Serialize)]
pub struct CifMetricsSnapshot {
    pub mca: CifTypeMetricsSnapshot,
    pub cfa: CifTypeMetricsSnapshot,
    pub same_day_full_arrivals: u64,
    pub same_day_update_arrivals: u64,
}

#[derive(Debug, Clone, Default)]
pub struct IngestMetricsState {
    pub spool: SpoolMetricsSnapshot,
    pub cif: CifMetricsSnapshot,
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
    pub ingest: Mutex<IngestMetricsState>,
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
    pub spool: SpoolMetricsSnapshot,
    pub cif: CifMetricsSnapshot,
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
            ingest: Mutex::new(IngestMetricsState::default()),
        }
    }

    /// Updates live spool processing metrics (`E5-S4`).
    pub fn update_spool(&self, f: impl FnOnce(&mut SpoolMetricsSnapshot)) {
        let mut guard = self.ingest.lock().unwrap();
        f(&mut guard.spool);
    }

    /// Updates `.MCA` / `.CFA` ingest metrics (`E5-S4`).
    pub fn update_cif(&self, f: impl FnOnce(&mut CifMetricsSnapshot)) {
        let mut guard = self.ingest.lock().unwrap();
        f(&mut guard.cif);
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

        let mut ingest = self.ingest.lock().unwrap().clone();
        if ingest.spool.unread_files > 0 || ingest.spool.lag_bytes > 0 {
            if let Some(last) = ingest.spool.last_message_at {
                ingest.spool.stall_secs = (now - last).num_seconds().max(0) as u64;
            }
        } else {
            ingest.spool.stall_secs = 0;
        }
        if let Some(last) = ingest.cif.mca.last_applied_at {
            ingest.cif.mca.age_secs = (now - last).num_seconds().max(0) as u64;
        }
        if let Some(last) = ingest.cif.cfa.last_applied_at {
            ingest.cif.cfa.age_secs = (now - last).num_seconds().max(0) as u64;
        }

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
            spool: ingest.spool,
            cif: ingest.cif,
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

    #[test]
    fn computes_spool_stall_and_cif_age_in_snapshot() {
        let m = HttpMetrics::new();
        let now = Utc::now();
        m.update_spool(|s| {
            s.last_message_at = Some(now - chrono::Duration::seconds(400));
            s.unread_files = 2;
            s.lag_bytes = 2048;
            s.applied_total = 15;
            s.dead_letter_total = 1;
        });
        m.update_cif(|c| {
            c.mca.last_applied_at = Some(now - chrono::Duration::seconds(3600));
            c.mca.records_read = 500_000;
            c.cfa.last_applied_at = Some(now - chrono::Duration::seconds(1800));
            c.cfa.seq_gap_total = 1;
            c.same_day_full_arrivals = 2;
        });

        let snap = m.snapshot(now);
        assert_eq!(snap.spool.stall_secs, 400);
        assert_eq!(snap.spool.applied_total, 15);
        assert_eq!(snap.spool.dead_letter_total, 1);
        assert_eq!(snap.cif.mca.age_secs, 3600);
        assert_eq!(snap.cif.mca.records_read, 500_000);
        assert_eq!(snap.cif.cfa.age_secs, 1800);
        assert_eq!(snap.cif.cfa.seq_gap_total, 1);
        assert_eq!(snap.cif.same_day_full_arrivals, 2);
    }
}
