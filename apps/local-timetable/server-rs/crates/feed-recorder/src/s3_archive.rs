use crate::health::HealthMetrics;
use crate::offset_store::OffsetStore;
use crate::spool::{
    archive_key_for_spool_file, list_completed_spool_files, prune_expired_spool_files,
    spool_dir_bytes,
};
use anyhow::{Context, Result};
use aws_sdk_s3::primitives::ByteStream;
use aws_sdk_s3::Client as S3Client;
use chrono::Utc;
use flate2::write::GzEncoder;
use flate2::Compression;
use std::fs::File;
use std::io::{self, BufReader};
use std::path::Path;
use std::sync::atomic::Ordering;
use std::sync::Arc;
use std::time::Duration;
use tokio::sync::Mutex;
use tracing::{error, info, warn};

/// Gzip-compresses a file into memory buffer (hourly spool files on `t4g.micro`
/// compress ~8–10x; streaming to a temp `.gz` file avoids holding large buffers).
pub fn gzip_file_to_path(src: &Path, dest: &Path) -> Result<u64> {
    let input = File::open(src)
        .with_context(|| format!("failed opening spool file {}", src.display()))?;
    let output = File::create(dest)
        .with_context(|| format!("failed creating gzip temp file {}", dest.display()))?;
    let mut reader = BufReader::new(input);
    let mut encoder = GzEncoder::new(output, Compression::default());
    io::copy(&mut reader, &mut encoder)?;
    let output = encoder.finish()?;
    Ok(output.metadata()?.len())
}

pub async fn run_archive_loop(
    s3: Option<S3Client>,
    archive_bucket: Option<String>,
    archive_prefix: String,
    spool_dir: std::path::PathBuf,
    retention_hours: u64,
    spool_alert_bytes: u64,
    interval_secs: u64,
    offsets: Arc<Mutex<OffsetStore>>,
    metrics: Arc<HealthMetrics>,
) {
    let mut ticker = tokio::time::interval(Duration::from_secs(interval_secs.max(10)));
    loop {
        ticker.tick().await;
        let now = Utc::now();

        if let (Some(client), Some(bucket)) = (s3.as_ref(), archive_bucket.as_deref()) {
            match list_completed_spool_files(&spool_dir, now) {
                Ok(files) => {
                    for (name, path) in files {
                        let already_uploaded = {
                            let guard = offsets.lock().await;
                            guard.is_hour_uploaded(&name)
                        };
                        if already_uploaded {
                            continue;
                        }
                        let Some(key) = archive_key_for_spool_file(&archive_prefix, &name) else {
                            continue;
                        };
                        if let Err(err) = upload_one_spool_file(client, bucket, &key, &path).await {
                            metrics.s3_upload_errors.fetch_add(1, Ordering::Relaxed);
                            error!(%err, file = %name, key = %key, "failed uploading hourly spool to S3; will retry");
                            continue;
                        }
                        let mut guard = offsets.lock().await;
                        guard.mark_hour_uploaded(name.clone());
                        if let Err(err) = guard.save() {
                            error!(%err, "failed saving offset state after S3 upload");
                        }
                        info!(file = %name, bucket = %bucket, key = %key, "archived hourly spool to S3");
                    }
                }
                Err(err) => error!(%err, "failed listing completed spool files"),
            }
        }

        // Only prune files older than retention_hours.
        match prune_expired_spool_files(&spool_dir, now, retention_hours) {
            Ok(removed) if !removed.is_empty() => {
                info!(count = removed.len(), "pruned expired local spool files");
            }
            Ok(_) => {}
            Err(err) => error!(%err, "failed pruning expired local spool files"),
        }

        match spool_dir_bytes(&spool_dir) {
            Ok(bytes) => {
                metrics.spool_bytes.store(bytes, Ordering::Relaxed);
                if bytes > spool_alert_bytes {
                    warn!(bytes, limit = spool_alert_bytes, "local spool exceeded alert threshold");
                }
            }
            Err(err) => error!(%err, "failed measuring spool directory size"),
        }
    }
}

async fn upload_one_spool_file(
    client: &S3Client,
    bucket: &str,
    key: &str,
    src_path: &Path,
) -> Result<()> {
    let gz_path = src_path.with_extension("jsonl.gz.tmp");
    let compressed_bytes = gzip_file_to_path(src_path, &gz_path)?;
    let body = ByteStream::from_path(&gz_path)
        .await
        .with_context(|| format!("failed opening {}", gz_path.display()))?;

    let put_res = client
        .put_object()
        .bucket(bucket)
        .key(key)
        .content_type("application/gzip")
        .body(body)
        .send()
        .await;

    let _ = std::fs::remove_file(&gz_path);
    put_res.with_context(|| format!("s3 PutObject failed for s3://{bucket}/{key}"))?;
    info!(key = %key, compressed_bytes, "uploaded gzipped spool object");
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use flate2::read::GzDecoder;
    use std::io::Read;
    use std::time::{SystemTime, UNIX_EPOCH};

    #[test]
    fn gzip_roundtrips_spool_file() {
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let src = std::env::temp_dir().join(format!("urt-gz-src-{nanos}.jsonl"));
        let dst = std::env::temp_dir().join(format!("urt-gz-dst-{nanos}.jsonl.gz"));
        let content = "{\"offset\":1,\"raw\":\"hello\"}\n";
        std::fs::write(&src, content).unwrap();

        let size = gzip_file_to_path(&src, &dst).unwrap();
        assert!(size > 0);

        let f = File::open(&dst).unwrap();
        let mut decoder = GzDecoder::new(f);
        let mut decoded = String::new();
        decoder.read_to_string(&mut decoded).unwrap();
        assert_eq!(decoded, content);

        let _ = std::fs::remove_file(src);
        let _ = std::fs::remove_file(dst);
    }
}
