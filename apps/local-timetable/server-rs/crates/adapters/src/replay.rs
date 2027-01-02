//! Offline replay runner over `feed-recorder`'s CIF and Kafka archives (`E5-S2` / `SCRUM-143`).
//!
//! Supports both:
//! - Flattened UTC-timestamped CIF archive keys (`E5-S5` / `SCRUM-146`):
//!   `cif/timetable_full-YYYYMMDD-HHMMSS.zip`, `cif/timetable_update-YYYYMMDD-HHMMSS.zip`
//! - Legacy nested keys (`cif/YYYY/MM/DD/*.zip`) and raw `.MCA` / `.CFA` / `.gz` files
//! - Hourly Kafka archive files (`.jsonl` and `.jsonl.gz`)
//!
//! Replays every file through `decode_cif` / `apply_cif_file` and
//! `decode_darwin_message` / `apply_darwin_message`, then verifies:
//! - `0` dead letters (unless explicitly allowed)
//! - `PRAGMA integrity_check == "ok"`
//! - No `inv06` failure rows in `audit_events`

use crate::cif_decoder::decode_cif;
use crate::darwin_decoder::decode_darwin_message;
use crate::persist::{apply_cif_file, apply_darwin_message};
use crate::reference::load_tiploc_crs_map;
use crate::spool_reader::SpoolRecord;
use anyhow::{bail, Context, Result};
use aws_sdk_s3::Client as S3Client;
use flate2::read::{DeflateDecoder, GzDecoder};
use kernel::Disposition;
use rusqlite::Connection;
use serde::Serialize;
use std::collections::BTreeMap;
use std::fs;
use std::io::Read;
use std::path::{Path, PathBuf};

/// Summary of an offline replay run.
#[derive(Debug, Clone, Default, Serialize)]
pub struct ReplayReport {
    pub cif_files_seen: u64,
    pub cif_applied: u64,
    pub cif_ignored: u64,
    pub cif_refused: u64,
    pub kafka_files_seen: u64,
    pub darwin_messages_seen: u64,
    pub darwin_applied: u64,
    pub darwin_ignored: u64,
    pub darwin_refused: u64,
    pub dead_letter_count: u64,
    pub inv06_audit_failures: u64,
    pub integrity_ok: bool,
    pub journeys_count: u64,
    pub calling_points_count: u64,
    pub live_stops_count: u64,
    pub feed_receipts_count: u64,
}

/// Returns `true` if a filename or S3 key is a supported CIF archive or extract file.
///
/// Matches both the flattened `E5-S5` format (`timetable_full-YYYYMMDD-HHMMSS.zip`,
/// `timetable_update-YYYYMMDD-HHMMSS.zip`) and raw `.MCA`/`.CFA` (optionally `.gz`).
pub fn is_cif_archive_key(key: &str) -> bool {
    let lower = key.to_ascii_lowercase();
    let basename = lower.rsplit('/').next().unwrap_or(&lower);
    basename.ends_with(".mca")
        || basename.ends_with(".cfa")
        || basename.ends_with(".mca.gz")
        || basename.ends_with(".cfa.gz")
        || basename == "timetable_full.zip"
        || basename == "timetable_update.zip"
        || (basename.starts_with("timetable_full-") && basename.ends_with(".zip"))
        || (basename.starts_with("timetable_update-") && basename.ends_with(".zip"))
}

/// Sort key ensuring chronological replay across flattened and legacy CIF keys.
///
/// Extracts `YYYYMMDD-HHMMSS` from `timetable_full-YYYYMMDD-HHMMSS.zip` or
/// `timetable_update-YYYYMMDD-HHMMSS.zip` so full and update extracts replay in
/// exact wall-clock order (with `full` ordered before `update` on ties).
pub fn cif_chronological_sort_key(key: &str) -> (String, u8, String) {
    let lower = key.to_ascii_lowercase();
    let basename = lower.rsplit('/').next().unwrap_or(&lower);
    let (kind_order, ts) = if let Some(rest) = basename.strip_prefix("timetable_full-") {
        (0u8, rest.strip_suffix(".zip").unwrap_or(rest).to_string())
    } else if let Some(rest) = basename.strip_prefix("timetable_update-") {
        (1u8, rest.strip_suffix(".zip").unwrap_or(rest).to_string())
    } else {
        (2u8, lower.clone())
    };
    (ts, kind_order, key.to_string())
}

/// Replays one CIF payload (raw `.MCA`/`.CFA`, `.gz`, or `.zip`) into `conn`.
pub fn replay_cif_bytes(
    conn: &mut Connection,
    file_name: &str,
    bytes: &[u8],
    tiploc_crs: &BTreeMap<String, Option<String>>,
    report: &mut ReplayReport,
) -> Result<()> {
    report.cif_files_seen += 1;
    let lower = file_name.to_ascii_lowercase();

    let entries: Vec<(String, Vec<u8>)> = if lower.ends_with(".zip") {
        extract_cif_entries_from_zip(bytes)
            .with_context(|| format!("failed extracting CIF entries from zip {file_name}"))?
    } else if lower.ends_with(".gz") {
        let mut decoder = GzDecoder::new(bytes);
        let mut out = Vec::new();
        decoder
            .read_to_end(&mut out)
            .with_context(|| format!("failed gunzipping {file_name}"))?;
        vec![(file_name.to_string(), out)]
    } else {
        vec![(file_name.to_string(), bytes.to_vec())]
    };

    for (entry_name, raw) in entries {
        let file = decode_cif(&raw, tiploc_crs)
            .with_context(|| format!("failed decoding CIF {entry_name}"))?;
        match apply_cif_file(conn, &file, &entry_name)? {
            Disposition::Apply => report.cif_applied += 1,
            Disposition::Ignore => report.cif_ignored += 1,
            Disposition::Refuse => report.cif_refused += 1,
        }
    }
    Ok(())
}

/// Replays one Kafka JSONL (or `.jsonl.gz`) archive object into `conn`.
pub fn replay_kafka_bytes(
    conn: &mut Connection,
    file_name: &str,
    bytes: &[u8],
    report: &mut ReplayReport,
) -> Result<()> {
    report.kafka_files_seen += 1;
    let text = if file_name.to_ascii_lowercase().ends_with(".gz") {
        let mut decoder = GzDecoder::new(bytes);
        let mut out = String::new();
        decoder
            .read_to_string(&mut out)
            .with_context(|| format!("failed gunzipping Kafka archive {file_name}"))?;
        out
    } else {
        String::from_utf8(bytes.to_vec())
            .with_context(|| format!("Kafka archive {file_name} is not valid UTF-8"))?
    };

    for (idx, line) in text.lines().enumerate() {
        let trimmed = line.trim();
        if trimmed.is_empty() {
            continue;
        }
        let rec: SpoolRecord = serde_json::from_str(trimmed)
            .with_context(|| format!("bad JSONL record in {file_name}:{}", idx + 1))?;
        report.darwin_messages_seen += 1;
        let msg = decode_darwin_message(
            &rec.topic,
            rec.partition,
            rec.offset.saturating_add(1),
            rec.timestamp_ms.unwrap_or(0),
            &rec.raw,
        );
        match apply_darwin_message(conn, &rec, &msg)? {
            Disposition::Apply => report.darwin_applied += 1,
            Disposition::Ignore => report.darwin_ignored += 1,
            Disposition::Refuse => report.darwin_refused += 1,
        }
    }
    Ok(())
}

/// Runs full-table integrity and gate assertions against the replayed SQLite store.
pub fn verify_replay_store(conn: &Connection, report: &mut ReplayReport, allow_dead_letters: bool) -> Result<()> {
    let integrity: String = conn
        .query_row("PRAGMA integrity_check", [], |r| r.get(0))
        .context("failed running PRAGMA integrity_check")?;
    report.integrity_ok = integrity.eq_ignore_ascii_case("ok");

    report.dead_letter_count = conn
        .query_row("SELECT COUNT(*) FROM dead_letter", [], |r| r.get::<_, i64>(0))?
        .max(0) as u64;
    report.inv06_audit_failures = conn
        .query_row(
            "SELECT COUNT(*) FROM audit_events WHERE lower(reason) LIKE '%inv06%' OR lower(detail) LIKE '%inv-06%'",
            [],
            |r| r.get::<_, i64>(0),
        )
        .unwrap_or(0)
        .max(0) as u64;
    report.journeys_count = table_count(conn, "journeys")?;
    report.calling_points_count = table_count(conn, "calling_points")?;
    report.live_stops_count = table_count(conn, "live_stops")?;
    report.feed_receipts_count = table_count(conn, "feed_receipt")?;

    if !report.integrity_ok {
        bail!("SQLite integrity_check failed: {integrity}");
    }
    if report.inv06_audit_failures > 0 {
        bail!(
            "replay produced {} INV-06 audit failure(s)",
            report.inv06_audit_failures
        );
    }
    if !allow_dead_letters && report.dead_letter_count > 0 {
        bail!(
            "replay gate failed: {} dead_letter row(s) recorded",
            report.dead_letter_count
        );
    }
    Ok(())
}

/// Replays local CIF and Kafka directories into `conn` and verifies the store.
pub fn replay_local_dirs(
    conn: &mut Connection,
    cif_dir: Option<&Path>,
    kafka_dir: Option<&Path>,
    allow_dead_letters: bool,
) -> Result<ReplayReport> {
    let mut report = ReplayReport::default();
    let tiploc_crs = load_tiploc_crs_map(conn).unwrap_or_default();

    if let Some(dir) = cif_dir {
        let mut files = collect_files_recursive(dir)?;
        files.retain(|p| is_cif_archive_key(&p.to_string_lossy()));
        files.sort_by_key(|p| cif_chronological_sort_key(&p.to_string_lossy()));
        for path in files {
            let bytes = fs::read(&path)
                .with_context(|| format!("failed reading CIF file {}", path.display()))?;
            let name = path
                .file_name()
                .map(|n| n.to_string_lossy().to_string())
                .unwrap_or_else(|| path.to_string_lossy().to_string());
            replay_cif_bytes(conn, &name, &bytes, &tiploc_crs, &mut report)?;
        }
    }

    if let Some(dir) = kafka_dir {
        let mut files = collect_files_recursive(dir)?;
        files.retain(|p| {
            let s = p.to_string_lossy().to_ascii_lowercase();
            s.ends_with(".jsonl") || s.ends_with(".jsonl.gz")
        });
        files.sort();
        for path in files {
            let bytes = fs::read(&path)
                .with_context(|| format!("failed reading Kafka file {}", path.display()))?;
            let name = path
                .file_name()
                .map(|n| n.to_string_lossy().to_string())
                .unwrap_or_else(|| path.to_string_lossy().to_string());
            replay_kafka_bytes(conn, &name, &bytes, &mut report)?;
        }
    }

    verify_replay_store(conn, &mut report, allow_dead_letters)?;
    Ok(report)
}

/// Replays CIF and Kafka archive objects directly from an S3 archive bucket.
pub async fn replay_s3_archive(
    conn: &mut Connection,
    s3: &S3Client,
    bucket: &str,
    prefix: &str,
    allow_dead_letters: bool,
) -> Result<ReplayReport> {
    let mut report = ReplayReport::default();
    let tiploc_crs = load_tiploc_crs_map(conn).unwrap_or_default();
    let clean_prefix = prefix.trim_matches('/');

    let cif_prefix = if clean_prefix.is_empty() {
        "cif/".to_string()
    } else {
        format!("{clean_prefix}/cif/")
    };
    let kafka_prefix = if clean_prefix.is_empty() {
        "kafka/".to_string()
    } else {
        format!("{clean_prefix}/kafka/")
    };

    let mut cif_keys = list_s3_keys(s3, bucket, &cif_prefix).await?;
    cif_keys.retain(|k| is_cif_archive_key(k));
    cif_keys.sort_by_key(|k| cif_chronological_sort_key(k));
    for key in cif_keys {
        let bytes = get_s3_bytes(s3, bucket, &key).await?;
        let name = key.rsplit('/').next().unwrap_or(&key).to_string();
        replay_cif_bytes(conn, &name, &bytes, &tiploc_crs, &mut report)?;
    }

    let mut kafka_keys = list_s3_keys(s3, bucket, &kafka_prefix).await?;
    kafka_keys.retain(|k| {
        let l = k.to_ascii_lowercase();
        l.ends_with(".jsonl") || l.ends_with(".jsonl.gz")
    });
    kafka_keys.sort();
    for key in kafka_keys {
        let bytes = get_s3_bytes(s3, bucket, &key).await?;
        let name = key.rsplit('/').next().unwrap_or(&key).to_string();
        replay_kafka_bytes(conn, &name, &bytes, &mut report)?;
    }

    verify_replay_store(conn, &mut report, allow_dead_letters)?;
    Ok(report)
}

fn table_count(conn: &Connection, table: &str) -> Result<u64> {
    let sql = format!("SELECT COUNT(*) FROM {table}");
    let n: i64 = conn.query_row(&sql, [], |r| r.get(0))?;
    Ok(n.max(0) as u64)
}

fn collect_files_recursive(dir: &Path) -> Result<Vec<PathBuf>> {
    let mut out = Vec::new();
    if !dir.exists() {
        return Ok(out);
    }
    for entry in fs::read_dir(dir).with_context(|| format!("failed reading {}", dir.display()))? {
        let entry = entry?;
        let path = entry.path();
        if path.is_dir() {
            out.extend(collect_files_recursive(&path)?);
        } else if path.is_file() {
            out.push(path);
        }
    }
    Ok(out)
}

async fn list_s3_keys(s3: &S3Client, bucket: &str, prefix: &str) -> Result<Vec<String>> {
    let mut keys = Vec::new();
    let mut continuation: Option<String> = None;
    loop {
        let mut req = s3.list_objects_v2().bucket(bucket).prefix(prefix);
        if let Some(tok) = continuation.take() {
            req = req.continuation_token(tok);
        }
        let resp = req
            .send()
            .await
            .with_context(|| format!("ListObjectsV2 failed for s3://{bucket}/{prefix}"))?;
        for obj in resp.contents() {
            if let Some(k) = obj.key() {
                keys.push(k.to_string());
            }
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
    Ok(keys)
}

async fn get_s3_bytes(s3: &S3Client, bucket: &str, key: &str) -> Result<Vec<u8>> {
    let resp = s3
        .get_object()
        .bucket(bucket)
        .key(key)
        .send()
        .await
        .with_context(|| format!("GetObject failed for s3://{bucket}/{key}"))?;
    let collected = resp
        .body
        .collect()
        .await
        .with_context(|| format!("failed reading body for s3://{bucket}/{key}"))?;
    Ok(collected.into_bytes().to_vec())
}

/// Minimal pure-Rust ZIP reader extracting `.MCA` / `.CFA` entries using only
/// `flate2` (stored method 0 and deflate method 8). Avoids adding a `zip` crate
/// dependency for offline/arm64 builds.
fn extract_cif_entries_from_zip(data: &[u8]) -> Result<Vec<(String, Vec<u8>)>> {
    let mut entries = Vec::new();
    let mut pos = 0usize;
    while pos + 30 <= data.len() {
        let sig = u32::from_le_bytes([data[pos], data[pos + 1], data[pos + 2], data[pos + 3]]);
        if sig == 0x0201_4b50 || sig == 0x0605_4b50 {
            break;
        }
        if sig != 0x0403_4b50 {
            bail!("unexpected ZIP local header signature 0x{sig:08x} at offset {pos}");
        }
        let flags = u16::from_le_bytes([data[pos + 6], data[pos + 7]]);
        let method = u16::from_le_bytes([data[pos + 8], data[pos + 9]]);
        let comp_size = u32::from_le_bytes([
            data[pos + 18],
            data[pos + 19],
            data[pos + 20],
            data[pos + 21],
        ]) as usize;
        let name_len = u16::from_le_bytes([data[pos + 26], data[pos + 27]]) as usize;
        let extra_len = u16::from_le_bytes([data[pos + 28], data[pos + 29]]) as usize;
        let name_start = pos + 30;
        let data_start = name_start + name_len + extra_len;
        if data_start > data.len() {
            bail!("truncated ZIP entry header at offset {pos}");
        }
        let name = String::from_utf8_lossy(&data[name_start..name_start + name_len]).to_string();
        let data_end = data_start
            .checked_add(comp_size)
            .filter(|&end| end <= data.len())
            .context("truncated ZIP entry payload")?;
        if flags & 0x08 != 0 && comp_size == 0 {
            bail!("ZIP entry {name} uses data descriptor with unknown compressed size");
        }
        let payload = &data[data_start..data_end];
        let lower = name.to_ascii_lowercase();
        if lower.ends_with(".mca") || lower.ends_with(".cfa") {
            let decoded = match method {
                0 => payload.to_vec(),
                8 => {
                    let mut dec = DeflateDecoder::new(payload);
                    let mut out = Vec::new();
                    dec.read_to_end(&mut out)
                        .with_context(|| format!("deflate decode failed for {name}"))?;
                    out
                }
                other => bail!("unsupported ZIP compression method {other} for {name}"),
            };
            entries.push((name, decoded));
        }
        pos = data_end;
    }
    Ok(entries)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::schema::init_db;
    use flate2::write::GzEncoder;
    use flate2::Compression;
    use std::io::Write;
    use tempfile::tempdir;

    #[test]
    fn matches_and_sorts_flattened_cif_keys() {
        assert!(is_cif_archive_key("feed-archive/cif/timetable_full-20261231-060000.zip"));
        assert!(is_cif_archive_key("feed-archive/cif/timetable_update-20261231-070000.zip"));
        assert!(is_cif_archive_key("cif/2026/12/31/RJTTF123.MCA"));
        assert!(!is_cif_archive_key("README.txt"));

        let mut keys = vec![
            "feed-archive/cif/timetable_update-20261231-060000.zip".to_string(),
            "feed-archive/cif/timetable_full-20261231-060000.zip".to_string(),
            "feed-archive/cif/timetable_update-20261230-050000.zip".to_string(),
        ];
        keys.sort_by_key(|k| cif_chronological_sort_key(k));
        assert_eq!(
            keys,
            vec![
                "feed-archive/cif/timetable_update-20261230-050000.zip",
                "feed-archive/cif/timetable_full-20261231-060000.zip",
                "feed-archive/cif/timetable_update-20261231-060000.zip",
            ]
        );
    }

    #[test]
    fn extracts_stored_cif_entry_from_zip() {
        let content = b"HDTPS.UDFIST.PD2612313112260600DF12345       FA\nZZ\n";
        let name = b"RJTTF001.MCA";
        let mut zip = Vec::new();
        zip.extend_from_slice(&0x0403_4b50u32.to_le_bytes()); // local header sig
        zip.extend_from_slice(&20u16.to_le_bytes()); // version needed
        zip.extend_from_slice(&0u16.to_le_bytes()); // flags
        zip.extend_from_slice(&0u16.to_le_bytes()); // stored
        zip.extend_from_slice(&0u16.to_le_bytes()); // mod time
        zip.extend_from_slice(&0u16.to_le_bytes()); // mod date
        zip.extend_from_slice(&0u32.to_le_bytes()); // crc
        zip.extend_from_slice(&(content.len() as u32).to_le_bytes());
        zip.extend_from_slice(&(content.len() as u32).to_le_bytes());
        zip.extend_from_slice(&(name.len() as u16).to_le_bytes());
        zip.extend_from_slice(&0u16.to_le_bytes()); // extra len
        zip.extend_from_slice(name);
        zip.extend_from_slice(content);
        zip.extend_from_slice(&0x0605_4b50u32.to_le_bytes()); // EOCD

        let entries = extract_cif_entries_from_zip(&zip).unwrap();
        assert_eq!(entries.len(), 1);
        assert_eq!(entries[0].0, "RJTTF001.MCA");
        assert_eq!(entries[0].1, content);
    }

    #[test]
    fn replays_local_cif_and_gzipped_kafka_with_zero_dead_letters() {
        let dir = tempdir().unwrap();
        let db_path = dir.path().join("replay.sqlite");
        let cif_dir = dir.path().join("cif");
        let kafka_dir = dir.path().join("kafka");
        fs::create_dir_all(&cif_dir).unwrap();
        fs::create_dir_all(&kafka_dir).unwrap();

        let mca = format!(
            "{:<80}\n{:<80}\n",
            "HDTPS.UDFIST.PD2612313112260600DF00001       FA",
            "ZZ"
        );
        fs::write(cif_dir.join("test.MCA"), mca).unwrap();

        let rec = SpoolRecord {
            topic: "darwin".to_string(),
            partition: 0,
            offset: 10,
            timestamp_ms: Some(1_767_160_800_000),
            raw: r#"<Pport ts="2026-12-31T06:00:00Z"><uR><TS rid="202612310000001" uid="A00001" ssd="2026-12-31"></TS></uR></Pport>"#.to_string(),
        };
        let line = format!("{}\n", serde_json::to_string(&rec).unwrap());
        let mut gz = GzEncoder::new(Vec::new(), Compression::default());
        gz.write_all(line.as_bytes()).unwrap();
        fs::write(kafka_dir.join("20261231-06.jsonl.gz"), gz.finish().unwrap()).unwrap();

        let mut conn = Connection::open(&db_path).unwrap();
        init_db(&conn).unwrap();
        let report = replay_local_dirs(&mut conn, Some(&cif_dir), Some(&kafka_dir), false).unwrap();
        assert_eq!(report.cif_files_seen, 1);
        assert_eq!(report.kafka_files_seen, 1);
        assert_eq!(report.darwin_messages_seen, 1);
        assert_eq!(report.dead_letter_count, 0);
        assert!(report.integrity_ok);
    }
}
