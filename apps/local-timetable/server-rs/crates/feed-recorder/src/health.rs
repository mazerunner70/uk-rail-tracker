use anyhow::Result;
use chrono::{DateTime, Utc};
use serde::Serialize;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::Arc;
use tokio::io::AsyncWriteExt;
use tokio::net::TcpListener;
use tokio::sync::Mutex;
use tracing::{error, info};

#[derive(Debug, Default)]
pub struct HealthMetrics {
    pub started_at: Option<DateTime<Utc>>,
    pub last_write_at: Mutex<Option<DateTime<Utc>>>,
    pub last_mirror_at: Mutex<Option<DateTime<Utc>>>,
    pub messages_recorded: AtomicU64,
    pub s3_upload_errors: AtomicU64,
    pub mirror_errors: AtomicU64,
    pub spool_bytes: AtomicU64,
    pub stall_timeout_secs: u64,
    pub spool_alert_bytes: u64,
    pub kafka_enabled: bool,
}

#[derive(Debug, Clone, Serialize)]
pub struct HealthSnapshot {
    pub ok: bool,
    pub kafka_enabled: bool,
    pub stalled: bool,
    pub stall_secs: u64,
    pub spool_bytes: u64,
    pub spool_alert_bytes: u64,
    pub spool_over_limit: bool,
    pub messages_recorded: u64,
    pub s3_upload_errors: u64,
    pub mirror_errors: u64,
    pub last_write_at: Option<DateTime<Utc>>,
    pub last_mirror_at: Option<DateTime<Utc>>,
}

impl HealthMetrics {
    pub fn new(kafka_enabled: bool, stall_timeout_secs: u64, spool_alert_bytes: u64) -> Self {
        Self {
            started_at: Some(Utc::now()),
            last_write_at: Mutex::new(None),
            last_mirror_at: Mutex::new(None),
            messages_recorded: AtomicU64::new(0),
            s3_upload_errors: AtomicU64::new(0),
            mirror_errors: AtomicU64::new(0),
            spool_bytes: AtomicU64::new(0),
            stall_timeout_secs,
            spool_alert_bytes,
            kafka_enabled,
        }
    }

    pub async fn record_write(&self, now: DateTime<Utc>) {
        self.messages_recorded.fetch_add(1, Ordering::Relaxed);
        *self.last_write_at.lock().await = Some(now);
    }

    pub async fn record_mirror(&self, now: DateTime<Utc>) {
        *self.last_mirror_at.lock().await = Some(now);
    }

    pub async fn snapshot(&self, now: DateTime<Utc>) -> HealthSnapshot {
        let last_write_at = *self.last_write_at.lock().await;
        let last_mirror_at = *self.last_mirror_at.lock().await;
        let ref_ts = last_write_at.or(self.started_at).unwrap_or(now);
        let stall_secs = (now - ref_ts).num_seconds().max(0) as u64;
        let stalled = self.kafka_enabled && stall_secs > self.stall_timeout_secs;
        let spool_bytes = self.spool_bytes.load(Ordering::Relaxed);
        let spool_over_limit = spool_bytes > self.spool_alert_bytes;

        HealthSnapshot {
            ok: !stalled && !spool_over_limit,
            kafka_enabled: self.kafka_enabled,
            stalled,
            stall_secs,
            spool_bytes,
            spool_alert_bytes: self.spool_alert_bytes,
            spool_over_limit,
            messages_recorded: self.messages_recorded.load(Ordering::Relaxed),
            s3_upload_errors: self.s3_upload_errors.load(Ordering::Relaxed),
            mirror_errors: self.mirror_errors.load(Ordering::Relaxed),
            last_write_at,
            last_mirror_at,
        }
    }
}

pub async fn serve_health(metrics: Arc<HealthMetrics>, port: u16) -> Result<()> {
    let addr = format!("0.0.0.0:{port}");
    let listener = TcpListener::bind(&addr).await?;
    info!(%addr, "feed-recorder health endpoint listening");

    loop {
        let (mut socket, _) = listener.accept().await?;
        let metrics = Arc::clone(&metrics);
        tokio::spawn(async move {
            let snap = metrics.snapshot(Utc::now()).await;
            let status = if snap.ok {
                "200 OK"
            } else {
                "503 Service Unavailable"
            };
            let body = serde_json::to_string(&snap).unwrap_or_else(|_| "{}".to_string());
            let resp = format!(
                "HTTP/1.1 {status}\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                body.len()
            );
            if let Err(err) = socket.write_all(resp.as_bytes()).await {
                error!(%err, "failed writing health response");
            }
        });
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use chrono::Duration;

    #[tokio::test]
    async fn reports_stalled_and_spool_over_limit() {
        let start = Utc::now();
        let metrics = HealthMetrics {
            started_at: Some(start - Duration::seconds(600)),
            ..HealthMetrics::new(true, 300, 1024)
        };
        let snap = metrics.snapshot(start).await;
        assert!(!snap.ok);
        assert!(snap.stalled);
        assert!(!snap.spool_over_limit);

        metrics.record_write(start).await;
        metrics.spool_bytes.store(2048, Ordering::Relaxed);
        let snap2 = metrics.snapshot(start).await;
        assert!(!snap2.ok);
        assert!(!snap2.stalled);
        assert!(snap2.spool_over_limit);
        assert_eq!(snap2.messages_recorded, 1);
    }
}
