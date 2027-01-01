use anyhow::{Context, Result};
use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;
use std::fs;
use std::path::{Path, PathBuf};

/// Local-only Kafka offset store.
///
/// Rail Data Marketplace allows only one `KAFKA_GROUP_ID` per subscription, and
/// this recorder never commits offsets back to the broker. Instead, resume
/// positions are persisted atomically on local disk.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct OffsetState {
    /// Map of `"<topic>:<partition>"` -> next offset to consume (`offset + 1`).
    pub offsets: BTreeMap<String, i64>,
    /// Hour filenames (`YYYYMMDD-HH.jsonl`) already gzipped and uploaded to S3.
    #[serde(default)]
    pub uploaded_hours: BTreeMap<String, DateTime<Utc>>,
    pub updated_at: Option<DateTime<Utc>>,
}

#[derive(Debug, Clone)]
pub struct OffsetStore {
    path: PathBuf,
    state: OffsetState,
}

impl OffsetStore {
    pub fn load(path: impl AsRef<Path>) -> Result<Self> {
        let path = path.as_ref().to_path_buf();
        let state = if path.exists() {
            let bytes = fs::read(&path)
                .with_context(|| format!("failed reading offset state {}", path.display()))?;
            serde_json::from_slice(&bytes)
                .with_context(|| format!("failed parsing offset state {}", path.display()))?
        } else {
            OffsetState::default()
        };
        Ok(Self { path, state })
    }

    fn key(topic: &str, partition: i32) -> String {
        format!("{topic}:{partition}")
    }

    pub fn next_offset(&self, topic: &str, partition: i32) -> Option<i64> {
        self.state.offsets.get(&Self::key(topic, partition)).copied()
    }

    pub fn set_next_offset(&mut self, topic: &str, partition: i32, next_offset: i64) {
        self.state
            .offsets
            .insert(Self::key(topic, partition), next_offset);
        self.state.updated_at = Some(Utc::now());
    }

    pub fn is_hour_uploaded(&self, filename: &str) -> bool {
        self.state.uploaded_hours.contains_key(filename)
    }

    pub fn mark_hour_uploaded(&mut self, filename: String) {
        self.state.uploaded_hours.insert(filename, Utc::now());
        self.state.updated_at = Some(Utc::now());
    }

    pub fn save(&self) -> Result<()> {
        if let Some(parent) = self.path.parent() {
            fs::create_dir_all(parent)
                .with_context(|| format!("failed creating state dir {}", parent.display()))?;
        }
        let tmp = self.path.with_extension("json.tmp");
        let bytes = serde_json::to_vec_pretty(&self.state)?;
        fs::write(&tmp, &bytes)
            .with_context(|| format!("failed writing temp state {}", tmp.display()))?;
        fs::rename(&tmp, &self.path).with_context(|| {
            format!(
                "failed renaming {} to {}",
                tmp.display(),
                self.path.display()
            )
        })?;
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::{SystemTime, UNIX_EPOCH};

    fn temp_path(name: &str) -> PathBuf {
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        std::env::temp_dir().join(format!("urt-feed-recorder-{name}-{nanos}.json"))
    }

    #[test]
    fn roundtrips_offsets_and_uploaded_hours() {
        let path = temp_path("offsets");
        let mut store = OffsetStore::load(&path).unwrap();
        assert_eq!(store.next_offset("prod-json", 0), None);

        store.set_next_offset("prod-json", 0, 42);
        store.set_next_offset("prod-json", 1, 99);
        store.mark_hour_uploaded("20261231-18.jsonl".to_string());
        store.save().unwrap();

        let reloaded = OffsetStore::load(&path).unwrap();
        assert_eq!(reloaded.next_offset("prod-json", 0), Some(42));
        assert_eq!(reloaded.next_offset("prod-json", 1), Some(99));
        assert!(reloaded.is_hour_uploaded("20261231-18.jsonl"));
        assert!(!reloaded.is_hour_uploaded("20261231-19.jsonl"));

        let _ = fs::remove_file(path);
    }
}
