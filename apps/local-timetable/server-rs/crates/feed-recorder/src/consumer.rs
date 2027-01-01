use crate::config::KafkaConfig;
use crate::health::HealthMetrics;
use crate::offset_store::OffsetStore;
use crate::spool::{SpoolRecord, SpoolWriter};
use anyhow::{Context, Result};
use chrono::Utc;
use rdkafka::config::ClientConfig;
use rdkafka::consumer::{BaseConsumer, Consumer};
use rdkafka::{Message, Offset, TopicPartitionList};
use std::path::PathBuf;
use std::sync::Arc;
use std::time::Duration;
use tokio::sync::Mutex;
use tracing::{error, info, warn};

/// Runs the sole RDM Kafka consumer loop with exponential backoff reconnects.
///
/// Key invariants:
/// - Uses the single permitted `KAFKA_GROUP_ID`.
/// - Never commits offsets to the Kafka broker (`enable.auto.commit = false`).
/// - Persists offsets locally in `OffsetStore`.
/// - Writes exact raw UTF-8 JSON bytes untouched to the hourly local spool.
pub async fn run_kafka_consumer(
    cfg: KafkaConfig,
    spool_dir: PathBuf,
    offsets: Arc<Mutex<OffsetStore>>,
    metrics: Arc<HealthMetrics>,
) {
    let mut backoff_secs = 2u64;
    loop {
        match consume_session(&cfg, &spool_dir, Arc::clone(&offsets), Arc::clone(&metrics)).await {
            Ok(()) => {
                info!("kafka consumer session ended cleanly");
                return;
            }
            Err(err) => {
                error!(%err, backoff_secs, "kafka consumer session failed; reconnecting");
                tokio::time::sleep(Duration::from_secs(backoff_secs)).await;
                backoff_secs = (backoff_secs * 2).min(60);
            }
        }
    }
}

async fn consume_session(
    cfg: &KafkaConfig,
    spool_dir: &PathBuf,
    offsets: Arc<Mutex<OffsetStore>>,
    metrics: Arc<HealthMetrics>,
) -> Result<()> {
    let mut client_cfg = ClientConfig::new();
    client_cfg
        .set("bootstrap.servers", &cfg.bootstrap_servers)
        .set("group.id", &cfg.group_id)
        .set("security.protocol", "SASL_SSL")
        .set("sasl.mechanism", "PLAIN")
        .set("sasl.username", &cfg.consumer_key)
        .set("sasl.password", &cfg.consumer_secret)
        // NEVER commit offsets to RDM broker; local OffsetStore is the source of truth.
        .set("enable.auto.commit", "false")
        .set("enable.auto.offset.store", "false")
        .set("auto.offset.reset", "latest")
        .set("session.timeout.ms", "30000");

    if let Some(ca) = &cfg.ssl_ca_location {
        client_cfg.set("ssl.ca.location", ca);
    }

    let consumer: BaseConsumer = client_cfg
        .create()
        .context("failed creating rdkafka BaseConsumer")?;

    let partition_ids: Vec<i32> = {
        let metadata = consumer
            .fetch_metadata(Some(&cfg.topic_json), Duration::from_secs(15))
            .with_context(|| format!("failed fetching metadata for topic {}", cfg.topic_json))?;

        let topic_meta = metadata
            .topics()
            .iter()
            .find(|t| t.name() == cfg.topic_json)
            .with_context(|| format!("topic {} not found in broker metadata", cfg.topic_json))?;

        topic_meta.partitions().iter().map(|p| p.id()).collect()
    };

    let mut tpl = TopicPartitionList::new();
    {
        let store = offsets.lock().await;
        for pid in partition_ids {
            let offset = match store.next_offset(&cfg.topic_json, pid) {
                Some(next) => {
                    info!(topic = %cfg.topic_json, partition = pid, next_offset = next, "resuming from local offset");
                    Offset::Offset(next)
                }
                None => {
                    info!(topic = %cfg.topic_json, partition = pid, "no local offset; starting at live end");
                    Offset::End
                }
            };
            tpl.add_partition_offset(&cfg.topic_json, pid, offset)?;
        }
    }

    consumer
        .assign(&tpl)
        .context("failed assigning topic partitions")?;

    let mut spool = SpoolWriter::new(spool_dir)?;
    let mut unsaved_count = 0u32;

    loop {
        match consumer.poll(Duration::from_millis(500)) {
            None => {
                if unsaved_count > 0 {
                    let store = offsets.lock().await;
                    if let Err(err) = store.save() {
                        error!(%err, "failed flushing local offsets");
                    }
                    unsaved_count = 0;
                }
                tokio::task::yield_now().await;
            }
            Some(Err(err)) => {
                warn!(%err, "kafka poll error");
                return Err(err.into());
            }
            Some(Ok(msg)) => {
                let topic = msg.topic().to_string();
                let partition = msg.partition();
                let offset = msg.offset();

                // Skip redelivered offsets below our local cursor.
                {
                    let store = offsets.lock().await;
                    if let Some(next) = store.next_offset(&topic, partition) {
                        if offset < next {
                            continue;
                        }
                    }
                }

                let raw = match msg.payload() {
                    Some(bytes) => String::from_utf8_lossy(bytes).into_owned(),
                    None => continue,
                };

                let now = Utc::now();
                let record = SpoolRecord {
                    topic: topic.clone(),
                    partition,
                    offset,
                    timestamp_ms: msg.timestamp().to_millis(),
                    raw,
                };
                spool.append(&record, now)?;

                let mut store = offsets.lock().await;
                store.set_next_offset(&topic, partition, offset + 1);
                unsaved_count += 1;
                if unsaved_count >= 100 {
                    store.save()?;
                    unsaved_count = 0;
                }
                drop(store);

                metrics.record_write(now).await;
            }
        }
    }
}
