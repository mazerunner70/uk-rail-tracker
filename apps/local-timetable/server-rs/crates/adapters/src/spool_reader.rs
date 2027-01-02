//! Local spool tailer for `feed-recorder`'s hourly JSONL files, with S3 archive
//! gap recovery when the local spool has rotated past SQLite `kafka_offsets`.

use anyhow::{Context, Result};
use aws_sdk_s3::Client as S3Client;
use flate2::read::GzDecoder;
use serde::{Deserialize, Serialize};
use std::fs::{self, File};
use std::future::Future;
use std::io::{BufRead, BufReader, Read};
use std::path::{Path, PathBuf};
use std::pin::Pin;

/// Wire-compatible mirror of `feed-recorder`'s hourly JSONL spool record.
///
/// Defined here so `adapters` and `server-rs` never depend on `feed-recorder`
/// or link `rdkafka` / `cmake` / Kafka TLS stacks.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SpoolRecord {
    pub topic: String,
    pub partition: i32,
    pub offset: i64,
    pub timestamp_ms: Option<i64>,
    pub raw: String,
}

/// Abstraction over the hourly `.jsonl.gz` Kafka archive in S3 so gap recovery
/// can be tested cleanly without network access.
pub trait ArchiveReader: Send + Sync {
    /// Lists archive object keys (sorted chronologically) under the configured prefix.
    fn list_hourly_keys<'a>(
        &'a self,
    ) -> Pin<Box<dyn Future<Output = Result<Vec<String>>> + Send + 'a>>;

    /// Downloads and returns the decompressed JSONL contents of one archive object.
    fn read_hourly_jsonl<'a>(
        &'a self,
        key: &'a str,
    ) -> Pin<Box<dyn Future<Output = Result<String>> + Send + 'a>>;
}

/// Real S3 implementation backed by `aws-sdk-s3` and `flate2`.
pub struct S3ArchiveReader {
    client: S3Client,
    bucket: String,
    prefix: String,
}

impl S3ArchiveReader {
    pub fn new(client: S3Client, bucket: impl Into<String>, prefix: impl Into<String>) -> Self {
        let prefix = prefix.into().trim_matches('/').to_string();
        let full_prefix = if prefix.is_empty() {
            "kafka/".to_string()
        } else {
            format!("{prefix}/kafka/")
        };
        Self {
            client,
            bucket: bucket.into(),
            prefix: full_prefix,
        }
    }
}

impl ArchiveReader for S3ArchiveReader {
    fn list_hourly_keys<'a>(
        &'a self,
    ) -> Pin<Box<dyn Future<Output = Result<Vec<String>>> + Send + 'a>> {
        Box::pin(async move {
            let mut keys = Vec::new();
            let mut continuation: Option<String> = None;
            loop {
                let mut req = self
                    .client
                    .list_objects_v2()
                    .bucket(&self.bucket)
                    .prefix(&self.prefix);
                if let Some(tok) = continuation.take() {
                    req = req.continuation_token(tok);
                }
                let resp = req
                    .send()
                    .await
                    .with_context(|| format!("failed listing s3://{}/{}", self.bucket, self.prefix))?;
                for obj in resp.contents() {
                    if let Some(k) = obj.key() {
                        if k.ends_with(".jsonl.gz") {
                            keys.push(k.to_string());
                        }
                    }
                }
                if resp.is_truncated() == Some(true) {
                    continuation = resp.next_continuation_token().map(str::to_string);
                } else {
                    break;
                }
            }
            keys.sort();
            Ok(keys)
        })
    }

    fn read_hourly_jsonl<'a>(
        &'a self,
        key: &'a str,
    ) -> Pin<Box<dyn Future<Output = Result<String>> + Send + 'a>> {
        Box::pin(async move {
            let obj = self
                .client
                .get_object()
                .bucket(&self.bucket)
                .key(key)
                .send()
                .await
                .with_context(|| format!("failed reading s3://{}/{key}", self.bucket))?;
            let bytes = obj.body.collect().await?.into_bytes();
            let mut gz = GzDecoder::new(&bytes[..]);
            let mut text = String::new();
            gz.read_to_string(&mut text)
                .with_context(|| format!("failed decompressing gzip object {key}"))?;
            Ok(text)
        })
    }
}

/// Lists local spool files (`YYYYMMDD-HH.jsonl`) in chronological order.
pub fn list_local_spool_files(dir: &Path) -> Result<Vec<PathBuf>> {
    if !dir.exists() {
        return Ok(Vec::new());
    }
    let mut files = Vec::new();
    for entry in fs::read_dir(dir)? {
        let path = entry?.path();
        if path.is_file()
            && path
                .file_name()
                .and_then(|n| n.to_str())
                .map(|n| n.ends_with(".jsonl"))
                .unwrap_or(false)
        {
            files.push(path);
        }
    }
    files.sort();
    Ok(files)
}

/// Reads all `SpoolRecord` entries with `offset >= min_offset` from a local spool directory.
/// Also returns the earliest offset observed locally so callers can detect gaps.
pub fn read_local_spool_since(dir: &Path, topic: &str, min_offset: i64) -> Result<(Option<i64>, Vec<SpoolRecord>)> {
    let mut earliest: Option<i64> = None;
    let mut out = Vec::new();
    for path in list_local_spool_files(dir)? {
        let file = File::open(&path)?;
        for line in BufReader::new(file).lines() {
            let line = line?;
            if line.trim().is_empty() {
                continue;
            }
            let rec: SpoolRecord = serde_json::from_str(&line)
                .with_context(|| format!("invalid SpoolRecord in {}", path.display()))?;
            if rec.topic != topic {
                continue;
            }
            earliest = Some(earliest.map_or(rec.offset, |e| e.min(rec.offset)));
            if rec.offset >= min_offset {
                out.push(rec);
            }
        }
    }
    Ok((earliest, out))
}

/// Reads records from the local spool, automatically falling back to
/// `ArchiveReader` when the local spool has rotated past `min_offset`.
pub async fn read_spool_with_gap_recovery(
    dir: &Path,
    topic: &str,
    min_offset: i64,
    archive: &dyn ArchiveReader,
) -> Result<Vec<SpoolRecord>> {
    let (earliest_local, local_records) = read_local_spool_since(dir, topic, min_offset)?;
    let has_gap = match earliest_local {
        None => true,
        Some(first) => first > min_offset,
    };
    if !has_gap {
        return Ok(local_records);
    }

    let mut recovered = Vec::new();
    for key in archive.list_hourly_keys().await? {
        let text = archive.read_hourly_jsonl(&key).await?;
        for line in text.lines() {
            if line.trim().is_empty() {
                continue;
            }
            let rec: SpoolRecord = serde_json::from_str(line)
                .with_context(|| format!("invalid SpoolRecord in archive {key}"))?;
            if rec.topic == topic
                && rec.offset >= min_offset
                && earliest_local.map_or(true, |first| rec.offset < first)
            {
                recovered.push(rec);
            }
        }
    }
    recovered.extend(local_records);
    recovered.sort_by_key(|r| r.offset);
    Ok(recovered)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::BTreeMap;
    use std::io::Write;
    use tempfile::tempdir;

    struct FakeArchive {
        objects: BTreeMap<String, String>,
    }

    impl ArchiveReader for FakeArchive {
        fn list_hourly_keys<'a>(
            &'a self,
        ) -> Pin<Box<dyn Future<Output = Result<Vec<String>>> + Send + 'a>> {
            let keys: Vec<String> = self.objects.keys().cloned().collect();
            Box::pin(async move { Ok(keys) })
        }

        fn read_hourly_jsonl<'a>(
            &'a self,
            key: &'a str,
        ) -> Pin<Box<dyn Future<Output = Result<String>> + Send + 'a>> {
            let val = self.objects.get(key).cloned();
            Box::pin(async move { val.context("missing fake archive key") })
        }
    }

    #[tokio::test]
    async fn recovers_gap_from_archive_before_local_spool() {
        let dir = tempdir().unwrap();
        let spool_path = dir.path().join("20270101-11.jsonl");
        let mut f = File::create(&spool_path).unwrap();
        let rec3 = SpoolRecord {
            topic: "darwin-pp".to_string(),
            partition: 0,
            offset: 12,
            timestamp_ms: Some(3),
            raw: "<Pport/>".to_string(),
        };
        writeln!(f, "{}", serde_json::to_string(&rec3).unwrap()).unwrap();

        let rec1 = SpoolRecord {
            topic: "darwin-pp".to_string(),
            partition: 0,
            offset: 10,
            timestamp_ms: Some(1),
            raw: "<Pport/>".to_string(),
        };
        let rec2 = SpoolRecord {
            topic: "darwin-pp".to_string(),
            partition: 0,
            offset: 11,
            timestamp_ms: Some(2),
            raw: "<Pport/>".to_string(),
        };
        let mut objects = BTreeMap::new();
        objects.insert(
            "kafka/2027/01/01/10.jsonl.gz".to_string(),
            format!(
                "{}\n{}\n",
                serde_json::to_string(&rec1).unwrap(),
                serde_json::to_string(&rec2).unwrap()
            ),
        );
        let archive = FakeArchive { objects };

        let got = read_spool_with_gap_recovery(dir.path(), "darwin-pp", 10, &archive)
            .await
            .unwrap();
        let offsets: Vec<i64> = got.iter().map(|r| r.offset).collect();
        assert_eq!(offsets, vec![10, 11, 12]);
    }
}
