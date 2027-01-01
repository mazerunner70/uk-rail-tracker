use anyhow::{Context, Result};
use chrono::{DateTime, Duration, NaiveDateTime, TimeZone, Utc};
use serde::{Deserialize, Serialize};
use std::fs::{self, File, OpenOptions};
use std::io::{BufWriter, Write};
use std::path::{Path, PathBuf};

/// One line in `/data/spool/kafka/YYYYMMDD-HH.jsonl`.
///
/// `raw` preserves the exact untouched UTF-8 message bytes from RDM Kafka so
/// `server-rs` and offline replay can recover the original payload and offset.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SpoolRecord {
    pub topic: String,
    pub partition: i32,
    pub offset: i64,
    pub timestamp_ms: Option<i64>,
    pub raw: String,
}

/// Hourly rolling JSONL writer for raw Kafka messages.
pub struct SpoolWriter {
    dir: PathBuf,
    current_hour: Option<String>,
    writer: Option<BufWriter<File>>,
}

impl SpoolWriter {
    pub fn new(dir: impl AsRef<Path>) -> Result<Self> {
        let dir = dir.as_ref().to_path_buf();
        fs::create_dir_all(&dir)
            .with_context(|| format!("failed creating spool dir {}", dir.display()))?;
        Ok(Self {
            dir,
            current_hour: None,
            writer: None,
        })
    }

    pub fn dir(&self) -> &Path {
        &self.dir
    }

    pub fn append(&mut self, record: &SpoolRecord, now: DateTime<Utc>) -> Result<PathBuf> {
        let hour = hour_stem(now);
        let filename = format!("{hour}.jsonl");
        let path = self.dir.join(&filename);

        if self.current_hour.as_deref() != Some(hour.as_str()) {
            self.flush()?;
            let file = OpenOptions::new()
                .create(true)
                .append(true)
                .open(&path)
                .with_context(|| format!("failed opening spool file {}", path.display()))?;
            self.writer = Some(BufWriter::new(file));
            self.current_hour = Some(hour);
        }

        let writer = self.writer.as_mut().expect("writer initialized above");
        let line = serde_json::to_string(record)?;
        writer.write_all(line.as_bytes())?;
        writer.write_all(b"\n")?;
        writer.flush()?;
        Ok(path)
    }

    pub fn flush(&mut self) -> Result<()> {
        if let Some(writer) = self.writer.as_mut() {
            writer.flush()?;
        }
        Ok(())
    }
}

/// Returns `YYYYMMDD-HH` in UTC for the spool filename stem.
pub fn hour_stem(ts: DateTime<Utc>) -> String {
    ts.format("%Y%m%d-%H").to_string()
}

/// Parses a `YYYYMMDD-HH.jsonl` filename back to its UTC hour start timestamp.
pub fn parse_spool_filename(filename: &str) -> Option<DateTime<Utc>> {
    let stem = filename.strip_suffix(".jsonl")?;
    let naive = NaiveDateTime::parse_from_str(&format!("{stem}:00:00"), "%Y%m%d-%H:%M:%S").ok()?;
    Some(Utc.from_utc_datetime(&naive))
}

/// Builds the S3 archive key for a completed hourly spool file:
/// `{prefix}/kafka/YYYY/MM/DD/HH.jsonl.gz`.
pub fn archive_key_for_spool_file(prefix: &str, filename: &str) -> Option<String> {
    let ts = parse_spool_filename(filename)?;
    let prefix = prefix.trim_matches('/');
    let rel = format!("kafka/{}.jsonl.gz", ts.format("%Y/%m/%d/%H"));
    if prefix.is_empty() {
        Some(rel)
    } else {
        Some(format!("{prefix}/{rel}"))
    }
}

/// Lists completed hourly spool files (strictly older than the current UTC hour).
pub fn list_completed_spool_files(dir: &Path, now: DateTime<Utc>) -> Result<Vec<(String, PathBuf)>> {
    if !dir.exists() {
        return Ok(Vec::new());
    }
    let current = format!("{}.jsonl", hour_stem(now));
    let mut files = Vec::new();
    for entry in fs::read_dir(dir)? {
        let entry = entry?;
        let path = entry.path();
        if !path.is_file() {
            continue;
        }
        let Some(name) = path.file_name().and_then(|n| n.to_str()) else {
            continue;
        };
        if parse_spool_filename(name).is_some() && name < current.as_str() {
            files.push((name.to_string(), path));
        }
    }
    files.sort_by(|a, b| a.0.cmp(&b.0));
    Ok(files)
}

/// Returns total byte size of regular files directly inside `dir`.
pub fn spool_dir_bytes(dir: &Path) -> Result<u64> {
    if !dir.exists() {
        return Ok(0);
    }
    let mut total = 0u64;
    for entry in fs::read_dir(dir)? {
        let entry = entry?;
        let meta = entry.metadata()?;
        if meta.is_file() {
            total = total.saturating_add(meta.len());
        }
    }
    Ok(total)
}

/// Removes spool `.jsonl` files older than `retention_hours`.
pub fn prune_expired_spool_files(
    dir: &Path,
    now: DateTime<Utc>,
    retention_hours: u64,
) -> Result<Vec<String>> {
    if !dir.exists() {
        return Ok(Vec::new());
    }
    let cutoff = now - Duration::hours(retention_hours as i64);
    let mut removed = Vec::new();
    for entry in fs::read_dir(dir)? {
        let entry = entry?;
        let path = entry.path();
        let Some(name) = path.file_name().and_then(|n| n.to_str()) else {
            continue;
        };
        if let Some(file_ts) = parse_spool_filename(name) {
            if file_ts < cutoff {
                fs::remove_file(&path)?;
                removed.push(name.to_string());
            }
        }
    }
    Ok(removed)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::{SystemTime, UNIX_EPOCH};

    fn temp_dir(name: &str) -> PathBuf {
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        std::env::temp_dir().join(format!("urt-spool-{name}-{nanos}"))
    }

    #[test]
    fn maps_spool_filename_to_s3_archive_key() {
        let key = archive_key_for_spool_file("feed-archive", "20261231-18.jsonl").unwrap();
        assert_eq!(key, "feed-archive/kafka/2026/12/31/18.jsonl.gz");
        assert!(archive_key_for_spool_file("feed-archive", "not-a-spool.jsonl").is_none());
    }

    #[test]
    fn rotates_hourly_and_preserves_raw_json_untouched() {
        let dir = temp_dir("rotate");
        let mut writer = SpoolWriter::new(&dir).unwrap();
        let t1 = Utc.with_ymd_and_hms(2026, 12, 31, 18, 5, 0).unwrap();
        let t2 = Utc.with_ymd_and_hms(2026, 12, 31, 19, 1, 0).unwrap();
        let raw = r#"{"Pport":{"uR":{"TS":{"@rid":"202612317123456"}}}}"#.to_string();

        let p1 = writer
            .append(
                &SpoolRecord {
                    topic: "prod-json".into(),
                    partition: 0,
                    offset: 10,
                    timestamp_ms: Some(1_700_000_000_000),
                    raw: raw.clone(),
                },
                t1,
            )
            .unwrap();
        let p2 = writer
            .append(
                &SpoolRecord {
                    topic: "prod-json".into(),
                    partition: 0,
                    offset: 11,
                    timestamp_ms: Some(1_700_000_001_000),
                    raw: raw.clone(),
                },
                t2,
            )
            .unwrap();

        assert_ne!(p1, p2);
        let content = fs::read_to_string(&p1).unwrap();
        let parsed: SpoolRecord = serde_json::from_str(content.trim()).unwrap();
        assert_eq!(parsed.raw, raw);
        assert_eq!(parsed.offset, 10);

        let completed = list_completed_spool_files(&dir, t2).unwrap();
        assert_eq!(completed.len(), 1);
        assert_eq!(completed[0].0, "20261231-18.jsonl");

        let pruned = prune_expired_spool_files(
            &dir,
            t2 + Duration::hours(49),
            48,
        )
        .unwrap();
        assert_eq!(pruned.len(), 2);

        let _ = fs::remove_dir_all(dir);
    }
}
