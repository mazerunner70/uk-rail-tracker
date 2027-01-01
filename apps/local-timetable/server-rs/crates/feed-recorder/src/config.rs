use anyhow::{bail, Context, Result};
use std::env;
use std::path::PathBuf;

pub const DEFAULT_SPOOL_DIR: &str = "/data/spool/kafka";
pub const DEFAULT_STATE_FILE: &str = "/data/spool/recorder_offsets.json";
pub const DEFAULT_MIRROR_STATE_FILE: &str = "/data/spool/mirror_state.json";
pub const DEFAULT_SPOOL_RETENTION_HOURS: u64 = 48;
pub const DEFAULT_SPOOL_ALERT_BYTES: u64 = 4 * 1024 * 1024 * 1024; // 4 GiB
pub const DEFAULT_ARCHIVE_PREFIX: &str = "feed-archive";
pub const DEFAULT_RECEPTION_BUCKET: &str = "raildata-ingest-0701";
pub const DEFAULT_MCA_MIRROR_INTERVAL_SECS: u64 = 300;
pub const DEFAULT_S3_UPLOAD_INTERVAL_SECS: u64 = 60;
pub const DEFAULT_HEALTH_PORT: u16 = 8085;
pub const DEFAULT_STALL_TIMEOUT_SECS: u64 = 300;
pub const DEFAULT_AWS_REGION: &str = "eu-west-2";

#[derive(Debug, Clone)]
pub struct KafkaConfig {
    pub bootstrap_servers: String,
    pub consumer_key: String,
    pub consumer_secret: String,
    pub group_id: String,
    pub topic_json: String,
    pub ssl_ca_location: Option<String>,
}

#[derive(Debug, Clone)]
pub struct Config {
    pub kafka: Option<KafkaConfig>,
    pub spool_dir: PathBuf,
    pub state_file: PathBuf,
    pub mirror_state_file: PathBuf,
    pub spool_retention_hours: u64,
    pub spool_alert_bytes: u64,
    pub archive_bucket: Option<String>,
    pub archive_prefix: String,
    pub reception_bucket: String,
    pub mca_mirror_interval_secs: u64,
    pub s3_upload_interval_secs: u64,
    pub health_port: u16,
    pub stall_timeout_secs: u64,
    pub aws_region: String,
}

impl Config {
    pub fn from_env() -> Result<Self> {
        Self::from_lookup(|k| env::var(k).ok())
    }

    pub fn from_lookup<F>(get: F) -> Result<Self>
    where
        F: Fn(&str) -> Option<String>,
    {
        let non_empty = |k: &str| {
            get(k)
                .map(|v| v.trim().to_string())
                .filter(|v| !v.is_empty())
        };

        let kafka = match (
            non_empty("KAFKA_BOOTSTRAP_SERVERS"),
            non_empty("KAFKA_CONSUMER_KEY"),
            non_empty("KAFKA_CONSUMER_SECRET"),
            non_empty("KAFKA_GROUP_ID"),
            non_empty("KAFKA_TOPIC_JSON"),
        ) {
            (Some(bootstrap_servers), Some(consumer_key), Some(consumer_secret), Some(group_id), Some(topic_json)) => {
                Some(KafkaConfig {
                    bootstrap_servers,
                    consumer_key,
                    consumer_secret,
                    group_id,
                    topic_json,
                    ssl_ca_location: non_empty("KAFKA_SSL_CA_LOCATION"),
                })
            }
            (None, None, None, None, None) => None,
            _ => bail!(
                "incomplete Kafka configuration: set all of KAFKA_BOOTSTRAP_SERVERS, \
                 KAFKA_CONSUMER_KEY, KAFKA_CONSUMER_SECRET, KAFKA_GROUP_ID, KAFKA_TOPIC_JSON"
            ),
        };

        let parse_u64 = |key: &str, default: u64| -> Result<u64> {
            match non_empty(key) {
                Some(v) => v
                    .parse::<u64>()
                    .with_context(|| format!("invalid integer for {key}: {v}")),
                None => Ok(default),
            }
        };

        let health_port = match non_empty("HEALTH_PORT") {
            Some(v) => v
                .parse::<u16>()
                .with_context(|| format!("invalid port for HEALTH_PORT: {v}"))?,
            None => DEFAULT_HEALTH_PORT,
        };

        let archive_prefix = non_empty("ARCHIVE_PREFIX")
            .unwrap_or_else(|| DEFAULT_ARCHIVE_PREFIX.to_string())
            .trim_matches('/')
            .to_string();

        Ok(Self {
            kafka,
            spool_dir: PathBuf::from(
                non_empty("SPOOL_DIR").unwrap_or_else(|| DEFAULT_SPOOL_DIR.to_string()),
            ),
            state_file: PathBuf::from(
                non_empty("STATE_FILE").unwrap_or_else(|| DEFAULT_STATE_FILE.to_string()),
            ),
            mirror_state_file: PathBuf::from(
                non_empty("MIRROR_STATE_FILE")
                    .unwrap_or_else(|| DEFAULT_MIRROR_STATE_FILE.to_string()),
            ),
            spool_retention_hours: parse_u64(
                "SPOOL_RETENTION_HOURS",
                DEFAULT_SPOOL_RETENTION_HOURS,
            )?,
            spool_alert_bytes: parse_u64("SPOOL_ALERT_BYTES", DEFAULT_SPOOL_ALERT_BYTES)?,
            archive_bucket: non_empty("ARCHIVE_BUCKET"),
            archive_prefix,
            reception_bucket: non_empty("RECEPTION_BUCKET")
                .unwrap_or_else(|| DEFAULT_RECEPTION_BUCKET.to_string()),
            mca_mirror_interval_secs: parse_u64(
                "MCA_MIRROR_INTERVAL_SECS",
                DEFAULT_MCA_MIRROR_INTERVAL_SECS,
            )?,
            s3_upload_interval_secs: parse_u64(
                "S3_UPLOAD_INTERVAL_SECS",
                DEFAULT_S3_UPLOAD_INTERVAL_SECS,
            )?,
            health_port,
            stall_timeout_secs: parse_u64("STALL_TIMEOUT_SECS", DEFAULT_STALL_TIMEOUT_SECS)?,
            aws_region: non_empty("AWS_REGION")
                .or_else(|| non_empty("AWS_DEFAULT_REGION"))
                .unwrap_or_else(|| DEFAULT_AWS_REGION.to_string()),
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::HashMap;

    #[test]
    fn defaults_without_kafka_config() {
        let map: HashMap<&str, &str> = HashMap::new();
        let cfg = Config::from_lookup(|k| map.get(k).map(|v| (*v).to_string())).unwrap();
        assert!(cfg.kafka.is_none());
        assert_eq!(cfg.spool_dir, PathBuf::from(DEFAULT_SPOOL_DIR));
        assert_eq!(cfg.spool_retention_hours, 48);
        assert_eq!(cfg.spool_alert_bytes, 4 * 1024 * 1024 * 1024);
        assert_eq!(cfg.archive_prefix, "feed-archive");
        assert_eq!(cfg.reception_bucket, "raildata-ingest-0701");
        assert_eq!(cfg.health_port, 8085);
    }

    #[test]
    fn trims_archive_prefix_slashes() {
        let mut map = HashMap::new();
        map.insert("ARCHIVE_PREFIX", "/custom/prefix/");
        let cfg = Config::from_lookup(|k| map.get(k).map(|v| (*v).to_string())).unwrap();
        assert_eq!(cfg.archive_prefix, "custom/prefix");
    }

    #[test]
    fn rejects_partial_kafka_config() {
        let mut map = HashMap::new();
        map.insert("KAFKA_BOOTSTRAP_SERVERS", "broker:9092");
        let err = Config::from_lookup(|k| map.get(k).map(|v| (*v).to_string())).unwrap_err();
        assert!(err.to_string().contains("incomplete Kafka configuration"));
    }

    #[test]
    fn parses_full_kafka_config() {
        let mut map = HashMap::new();
        map.insert("KAFKA_BOOTSTRAP_SERVERS", "broker:9092");
        map.insert("KAFKA_CONSUMER_KEY", "key");
        map.insert("KAFKA_CONSUMER_SECRET", "secret");
        map.insert("KAFKA_GROUP_ID", "sole-group");
        map.insert("KAFKA_TOPIC_JSON", "prod-json");
        map.insert("ARCHIVE_BUCKET", "urt-lt-feed-archive-123");
        let cfg = Config::from_lookup(|k| map.get(k).map(|v| (*v).to_string())).unwrap();
        let kafka = cfg.kafka.expect("kafka should be set");
        assert_eq!(kafka.group_id, "sole-group");
        assert_eq!(kafka.topic_json, "prod-json");
        assert_eq!(cfg.archive_bucket.as_deref(), Some("urt-lt-feed-archive-123"));
    }
}
