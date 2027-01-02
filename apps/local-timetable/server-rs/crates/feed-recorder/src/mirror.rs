use crate::health::HealthMetrics;
use anyhow::{Context, Result};
use aws_sdk_s3::Client as S3Client;
use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::atomic::Ordering;
use std::sync::Arc;
use std::time::Duration;
use tracing::{error, info};

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct MirrorState {
    /// Map of source S3 key -> last mirrored ETag.
    pub mirrored_etags: BTreeMap<String, String>,
    pub updated_at: Option<DateTime<Utc>>,
}

impl MirrorState {
    pub fn load(path: &Path) -> Result<Self> {
        if !path.exists() {
            return Ok(Self::default());
        }
        let bytes = fs::read(path)
            .with_context(|| format!("failed reading mirror state {}", path.display()))?;
        serde_json::from_slice(&bytes)
            .with_context(|| format!("failed parsing mirror state {}", path.display()))
    }

    pub fn save(&self, path: &Path) -> Result<()> {
        if let Some(parent) = path.parent() {
            fs::create_dir_all(parent)?;
        }
        let tmp = path.with_extension("json.tmp");
        let bytes = serde_json::to_vec_pretty(self)?;
        fs::write(&tmp, &bytes)?;
        fs::rename(&tmp, path)?;
        Ok(())
    }
}

/// Returns true for the two inbound CIF archive objects (`timetable_full.zip`
/// and `timetable_update.zip`).
pub fn should_mirror_key(key: &str) -> bool {
    let basename = key
        .trim_start_matches('/')
        .rsplit('/')
        .next()
        .unwrap_or(key)
        .to_ascii_lowercase();
    basename == "timetable_full.zip" || basename == "timetable_update.zip"
}

/// Builds the flat UTC-timestamped archive key for a mirrored reception object:
/// `{prefix}/cif/timetable_full-YYYYMMDD-HHMMSS.zip` or
/// `{prefix}/cif/timetable_update-YYYYMMDD-HHMMSS.zip`.
pub fn mirror_dest_key(prefix: &str, source_key: &str, last_modified: DateTime<Utc>) -> String {
    let prefix = prefix.trim_matches('/');
    let trimmed = source_key.trim_start_matches('/');
    let basename = trimmed.rsplit('/').next().unwrap_or(trimmed);
    let stem = basename
        .strip_suffix(".zip")
        .or_else(|| basename.strip_suffix(".ZIP"))
        .unwrap_or(basename);
    let ts = last_modified.format("%Y%m%d-%H%M%S");
    let rel = format!("cif/{stem}-{ts}.zip");
    if prefix.is_empty() {
        rel
    } else {
        format!("{prefix}/{rel}")
    }
}

/// Periodically mirrors incoming `.MCA` / `.CFA` / timetable zip files from
/// `reception_bucket` (`raildata-ingest-0701`) to `archive_bucket`.
///
/// Safe to enable immediately even while the frozen TS server is still live:
/// S3 mirroring has zero Kafka contention.
pub async fn run_mirror_loop(
    s3: S3Client,
    reception_bucket: String,
    archive_bucket: String,
    archive_prefix: String,
    state_file: PathBuf,
    interval_secs: u64,
    metrics: Arc<HealthMetrics>,
) {
    let mut state = match MirrorState::load(&state_file) {
        Ok(s) => s,
        Err(err) => {
            error!(%err, "failed loading mirror state; starting empty");
            MirrorState::default()
        }
    };

    let mut ticker = tokio::time::interval(Duration::from_secs(interval_secs.max(30)));
    loop {
        ticker.tick().await;
        match mirror_once(
            &s3,
            &reception_bucket,
            &archive_bucket,
            &archive_prefix,
            &mut state,
            &state_file,
        )
        .await
        {
            Ok(copied) => {
                metrics.record_mirror(Utc::now()).await;
                if copied > 0 {
                    info!(copied, "mirrored CIF/timetable objects to archive bucket");
                }
            }
            Err(err) => {
                metrics.mirror_errors.fetch_add(1, Ordering::Relaxed);
                error!(%err, "failed mirroring CIF files from reception bucket");
            }
        }
    }
}

async fn mirror_once(
    s3: &S3Client,
    reception_bucket: &str,
    archive_bucket: &str,
    archive_prefix: &str,
    state: &mut MirrorState,
    state_file: &Path,
) -> Result<usize> {
    let mut copied = 0usize;
    let mut continuation: Option<String> = None;
    let now = Utc::now();

    loop {
        let mut req = s3.list_objects_v2().bucket(reception_bucket);
        if let Some(token) = continuation.take() {
            req = req.continuation_token(token);
        }
        let resp = req
            .send()
            .await
            .with_context(|| format!("ListObjectsV2 failed for {reception_bucket}"))?;

        for obj in resp.contents() {
            let Some(key) = obj.key() else {
                continue;
            };
            if !should_mirror_key(key) {
                continue;
            }
            let etag = obj.e_tag().unwrap_or("").trim_matches('"').to_string();
            if !etag.is_empty() && state.mirrored_etags.get(key) == Some(&etag) {
                continue;
            }

            let last_modified = obj
                .last_modified()
                .and_then(|lm| DateTime::<Utc>::from_timestamp(lm.secs(), lm.subsec_nanos()))
                .unwrap_or(now);
            let dest_key = mirror_dest_key(archive_prefix, key, last_modified);
            let copy_source = format!("{reception_bucket}/{key}");
            s3.copy_object()
                .copy_source(&copy_source)
                .bucket(archive_bucket)
                .key(&dest_key)
                .send()
                .await
                .with_context(|| {
                    format!("CopyObject failed from {copy_source} to s3://{archive_bucket}/{dest_key}")
                })?;

            info!(source = %key, dest = %dest_key, etag = %etag, "mirrored feed file");
            state.mirrored_etags.insert(key.to_string(), etag);
            state.updated_at = Some(Utc::now());
            copied += 1;
        }

        if resp.is_truncated() == Some(true) {
            continuation = resp.next_continuation_token().map(str::to_string);
            if continuation.is_none() {
                break;
            }
        } else {
            break;
        }
    }

    if copied > 0 {
        state.save(state_file)?;
    }
    Ok(copied)
}

#[cfg(test)]
mod tests {
    use super::*;
    use chrono::TimeZone;

    #[test]
    fn filters_cif_and_timetable_keys() {
        assert!(should_mirror_key("/timetable/timetable_full.zip"));
        assert!(should_mirror_key("timetable/timetable_update.zip"));
        assert!(should_mirror_key("timetable_full.zip"));
        assert!(should_mirror_key("TIMETABLE_UPDATE.ZIP"));
        assert!(!should_mirror_key("timetable/RJTTF123.MCA"));
        assert!(!should_mirror_key("updates/RJTTF124.cfa"));
        assert!(!should_mirror_key("timetable/other_timetable.zip"));
        assert!(!should_mirror_key("README.txt"));
        assert!(!should_mirror_key("logs/access.log"));
    }

    #[test]
    fn builds_flat_timestamped_mirror_dest_key() {
        let lm = Utc.with_ymd_and_hms(2026, 12, 31, 6, 15, 42).unwrap();
        assert_eq!(
            mirror_dest_key("feed-archive", "/timetable/timetable_full.zip", lm),
            "feed-archive/cif/timetable_full-20261231-061542.zip"
        );
        assert_eq!(
            mirror_dest_key("feed-archive", "timetable/timetable_update.zip", lm),
            "feed-archive/cif/timetable_update-20261231-061542.zip"
        );
        assert_eq!(
            mirror_dest_key("", "timetable_full.zip", lm),
            "cif/timetable_full-20261231-061542.zip"
        );
    }
}
