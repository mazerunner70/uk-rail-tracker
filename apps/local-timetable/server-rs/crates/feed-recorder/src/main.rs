use anyhow::Result;
use aws_config::BehaviorVersion;
use aws_sdk_s3::Client as S3Client;
use feed_recorder::config::Config;
use feed_recorder::consumer::run_kafka_consumer;
use feed_recorder::health::{serve_health, HealthMetrics};
use feed_recorder::mirror::run_mirror_loop;
use feed_recorder::offset_store::OffsetStore;
use feed_recorder::s3_archive::run_archive_loop;
use std::sync::Arc;
use tokio::sync::Mutex;
use tracing::{info, warn};

#[tokio::main]
async fn main() -> Result<()> {
    tracing_subscriber::fmt()
        .with_env_filter(
            tracing_subscriber::EnvFilter::try_from_default_env()
                .unwrap_or_else(|_| tracing_subscriber::EnvFilter::new("info")),
        )
        .init();

    let cfg = Config::from_env()?;
    info!(
        spool_dir = %cfg.spool_dir.display(),
        archive_bucket = ?cfg.archive_bucket,
        reception_bucket = %cfg.reception_bucket,
        kafka_enabled = cfg.kafka.is_some(),
        "starting feed-recorder"
    );

    let offsets = Arc::new(Mutex::new(OffsetStore::load(&cfg.state_file)?));
    let metrics = Arc::new(HealthMetrics::new(
        cfg.kafka.is_some(),
        cfg.stall_timeout_secs,
        cfg.spool_alert_bytes,
    ));

    let s3_client = if cfg.archive_bucket.is_some() {
        let aws_cfg = aws_config::defaults(BehaviorVersion::latest())
            .region(aws_config::Region::new(cfg.aws_region.clone()))
            .load()
            .await;
        Some(S3Client::new(&aws_cfg))
    } else {
        warn!("ARCHIVE_BUCKET not set; S3 upload and MCA/CFA mirroring disabled");
        None
    };

    let health_handle = tokio::spawn(serve_health(Arc::clone(&metrics), cfg.health_port));

    let archive_handle = tokio::spawn(run_archive_loop(
        s3_client.clone(),
        cfg.archive_bucket.clone(),
        cfg.archive_prefix.clone(),
        cfg.spool_dir.clone(),
        cfg.spool_retention_hours,
        cfg.spool_alert_bytes,
        cfg.s3_upload_interval_secs,
        Arc::clone(&offsets),
        Arc::clone(&metrics),
    ));

    let mirror_handle = if let (Some(client), Some(archive_bucket)) =
        (s3_client.clone(), cfg.archive_bucket.clone())
    {
        Some(tokio::spawn(run_mirror_loop(
            client,
            cfg.reception_bucket.clone(),
            archive_bucket,
            cfg.archive_prefix.clone(),
            cfg.mirror_state_file.clone(),
            cfg.mca_mirror_interval_secs,
            Arc::clone(&metrics),
        )))
    } else {
        None
    };

    let kafka_handle = if let Some(kafka_cfg) = cfg.kafka.clone() {
        Some(tokio::spawn(run_kafka_consumer(
            kafka_cfg,
            cfg.spool_dir.clone(),
            Arc::clone(&offsets),
            Arc::clone(&metrics),
        )))
    } else {
        warn!("KAFKA_* not configured; feed-recorder running without Kafka ingress");
        None
    };

    tokio::signal::ctrl_c().await?;
    info!("shutdown signal received; flushing local offsets");

    if let Some(h) = kafka_handle {
        h.abort();
    }
    if let Some(h) = mirror_handle {
        h.abort();
    }
    archive_handle.abort();
    health_handle.abort();

    offsets.lock().await.save()?;
    Ok(())
}
