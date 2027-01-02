//! CLI entry point for offline replay gate (`E5-S2` / `SCRUM-143`).
//!
//! Examples:
//!   replay --db /tmp/replay.sqlite --cif-dir ./cif --kafka-dir ./kafka
//!   replay --db /tmp/replay.sqlite --s3-bucket my-archive --s3-prefix feed-archive

use adapters::replay::{replay_local_dirs, replay_s3_archive};
use adapters::schema::init_db;
use anyhow::{bail, Result};
use rusqlite::Connection;
use std::env;
use std::path::PathBuf;

#[tokio::main]
async fn main() -> Result<()> {
    let args: Vec<String> = env::args().collect();
    let mut db_path: Option<PathBuf> = None;
    let mut cif_dir: Option<PathBuf> = None;
    let mut kafka_dir: Option<PathBuf> = None;
    let mut s3_bucket: Option<String> = None;
    let mut s3_prefix = "feed-archive".to_string();
    let mut allow_dead_letters = false;

    let mut i = 1usize;
    while i < args.len() {
        match args[i].as_str() {
            "--db" => {
                i += 1;
                db_path = args.get(i).map(PathBuf::from);
            }
            "--cif-dir" => {
                i += 1;
                cif_dir = args.get(i).map(PathBuf::from);
            }
            "--kafka-dir" => {
                i += 1;
                kafka_dir = args.get(i).map(PathBuf::from);
            }
            "--s3-bucket" => {
                i += 1;
                s3_bucket = args.get(i).cloned();
            }
            "--s3-prefix" => {
                i += 1;
                if let Some(p) = args.get(i) {
                    s3_prefix = p.clone();
                }
            }
            "--allow-dead-letters" => {
                allow_dead_letters = true;
            }
            other => bail!("unknown flag: {other}"),
        }
        i += 1;
    }

    let db_path = db_path.unwrap_or_else(|| PathBuf::from("/tmp/replay.sqlite"));
    let mut conn = Connection::open(&db_path)?;
    init_db(&conn)?;

    let report = if let Some(bucket) = s3_bucket {
        let cfg = aws_config::load_from_env().await;
        let s3 = aws_sdk_s3::Client::new(&cfg);
        replay_s3_archive(&mut conn, &s3, &bucket, &s3_prefix, allow_dead_letters).await?
    } else {
        replay_local_dirs(
            &mut conn,
            cif_dir.as_deref(),
            kafka_dir.as_deref(),
            allow_dead_letters,
        )?
    };

    println!("{}", serde_json::to_string_pretty(&report)?);
    Ok(())
}
