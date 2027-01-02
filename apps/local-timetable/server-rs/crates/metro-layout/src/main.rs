//! CLI entry point for `metro-layout` (`E5-S7` / `SCRUM-148`).
//!
//! Examples:
//!   metro-layout --input layout-in.json --time-limit-sec 840 > network-schematic.json
//!   metro-layout --input layout-in.json --tocs LM,VT --output-dir ./out

use anyhow::{bail, Context, Result};
use metro_layout::{filter_input_by_toc, solve_layout, solve_layout_by_toc, LayoutInput};
use std::env;
use std::fs;
use std::io::{self, Read, Write};
use std::path::PathBuf;

fn main() -> Result<()> {
    let args: Vec<String> = env::args().collect();
    let mut input_path: Option<PathBuf> = None;
    let mut output_path: Option<PathBuf> = None;
    let mut output_dir: Option<PathBuf> = None;
    let mut tocs: Vec<String> = Vec::new();
    let mut time_limit_sec: f64 = 1200.0;

    let mut i = 1usize;
    while i < args.len() {
        match args[i].as_str() {
            "--input" => {
                i += 1;
                input_path = args.get(i).map(PathBuf::from);
            }
            "--output" => {
                i += 1;
                output_path = args.get(i).map(PathBuf::from);
            }
            "--output-dir" => {
                i += 1;
                output_dir = args.get(i).map(PathBuf::from);
            }
            "--tocs" => {
                i += 1;
                if let Some(raw) = args.get(i) {
                    tocs = raw
                        .split(',')
                        .map(|s| s.trim().to_ascii_uppercase())
                        .filter(|s| !s.is_empty())
                        .collect();
                }
            }
            "--time-limit-sec" => {
                i += 1;
                if let Some(raw) = args.get(i) {
                    time_limit_sec = raw
                        .parse()
                        .with_context(|| format!("invalid --time-limit-sec: {raw}"))?;
                }
            }
            other => bail!("unknown flag: {other}"),
        }
        i += 1;
    }

    let raw = if let Some(path) = input_path {
        fs::read_to_string(&path)
            .with_context(|| format!("failed reading input {}", path.display()))?
    } else {
        let mut buf = String::new();
        io::stdin().read_to_string(&mut buf)?;
        buf
    };
    let input: LayoutInput = serde_json::from_str(&raw).context("invalid layout-input JSON")?;

    if let Some(dir) = output_dir {
        let effective_tocs = if tocs.is_empty() {
            vec!["LM".to_string()]
        } else {
            tocs
        };
        fs::create_dir_all(&dir)?;
        let by_toc = solve_layout_by_toc(&input, &effective_tocs, time_limit_sec)?;
        for (toc, result) in by_toc {
            let path = dir.join(format!("network-schematic-{}.json", toc.to_ascii_lowercase()));
            let json = serde_json::to_string(&result)?;
            fs::write(&path, format!("{json}\n"))?;
        }
        return Ok(());
    }

    let effective_input = if tocs.len() == 1 {
        filter_input_by_toc(&input, &tocs[0])
    } else {
        input
    };
    let result = solve_layout(&effective_input, time_limit_sec)?;
    let json = serde_json::to_string(&result)?;

    if let Some(path) = output_path {
        fs::write(&path, format!("{json}\n"))?;
    } else {
        let mut stdout = io::stdout().lock();
        writeln!(stdout, "{json}")?;
    }
    Ok(())
}
