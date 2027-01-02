//! Geometry, TOC allow-list filtering, and constructive octilinear warm-start seed.
//!
//! Direct 1:1 port of the non-MILP helpers in `layout/metro_layout.py`.

use crate::types::{InputEdge, LayoutInput, LayoutOutput, OutputEdge, OutputStation};
use anyhow::{bail, Result};
use std::collections::{BTreeMap, BTreeSet, VecDeque};

pub const DIR_COUNT: usize = 8;
/// Unit steps for constructive warm-start (y-down screen):
/// 0 E, 1 SE, 2 S, 3 SW, 4 W, 5 NW, 6 N, 7 NE.
pub const DIR_DELTA: [(i32, i32); DIR_COUNT] = [
    (1, 0),
    (1, 1),
    (0, 1),
    (-1, 1),
    (-1, 0),
    (-1, -1),
    (0, -1),
    (1, -1),
];

#[derive(Debug, Clone, Copy)]
pub struct StationMeta {
    pub rank: i64,
    pub lane: i64,
}

pub fn edge_key(a: &str, b: &str) -> (String, String) {
    if a < b {
        (a.to_string(), b.to_string())
    } else {
        (b.to_string(), a.to_string())
    }
}

/// Separate coincident CRS so bearings are defined (stable micro-offsets).
pub fn jitter_geo(geo: &BTreeMap<String, (f64, f64)>) -> BTreeMap<String, (f64, f64)> {
    geo.iter()
        .enumerate()
        .map(|(index, (crs, &(x, y)))| {
            let jx = (index % 7) as f64 * 1e-3;
            let jy = (index % 11) as f64 * 1e-3;
            (crs.clone(), (x + jx, y + jy))
        })
        .collect()
}

pub fn geo_sector(ux: f64, uy: f64, vx: f64, vy: f64) -> usize {
    let dx = vx - ux;
    let dy = vy - uy;
    if dx.abs() < 1e-12 && dy.abs() < 1e-12 {
        return 0;
    }
    let ang = dy.atan2(dx);
    let raw = (ang / (std::f64::consts::FRAC_PI_4)).round() as i32;
    raw.rem_euclid(DIR_COUNT as i32) as usize
}

pub fn dir_cost(sector: usize, direction: usize) -> f64 {
    let d1 = (direction + DIR_COUNT - sector) % DIR_COUNT;
    let d2 = (sector + DIR_COUNT - direction) % DIR_COUNT;
    match d1.min(d2) {
        0 => 0.0,
        1 => 1.0,
        2 => 4.0,
        _ => 8.0,
    }
}

pub fn degrees(edges_raw: &[InputEdge]) -> BTreeMap<String, usize> {
    let mut deg: BTreeMap<String, usize> = BTreeMap::new();
    let mut seen: BTreeSet<(String, String)> = BTreeSet::new();
    for edge in edges_raw {
        let key = edge_key(&edge.from, &edge.to);
        if !seen.insert(key.clone()) {
            continue;
        }
        *deg.entry(key.0).or_insert(0) += 1;
        *deg.entry(key.1).or_insert(0) += 1;
    }
    deg
}

pub fn dir_from_delta(dx: i32, dy: i32) -> usize {
    if dx == 0 && dy == 0 {
        return 0;
    }
    let sx = dx.signum();
    let sy = dy.signum();
    if sx != 0 && sy != 0 && dx.abs() != dy.abs() {
        return geo_sector(0.0, 0.0, dx as f64, dy as f64);
    }
    for (r, &(tx, ty)) in DIR_DELTA.iter().enumerate() {
        if tx == sx && ty == sy {
            return r;
        }
    }
    geo_sector(0.0, 0.0, dx as f64, dy as f64)
}

pub fn store_edge_dir(
    edge_dir: &mut BTreeMap<(String, String), usize>,
    src: &str,
    dst: &str,
    direction_from_src: usize,
) {
    let (u, v) = edge_key(src, dst);
    if src == u {
        edge_dir.insert((u, v), direction_from_src);
    } else {
        edge_dir.insert((u, v), (direction_from_src + 4) % DIR_COUNT);
    }
}

/// Filters a `LayoutInput` to a single TOC code when TOC metadata is present.
///
/// If an edge or node carries no `tocs` metadata at all, it is kept so legacy
/// `metro_layout.py` inputs (which omit `tocs`) continue to work unchanged.
pub fn filter_input_by_toc(input: &LayoutInput, toc: &str) -> LayoutInput {
    let toc_upper = toc.trim().to_ascii_uppercase();
    let has_edge_tocs = input.edges.iter().any(|e| !e.tocs.is_empty());
    let has_node_tocs = input.nodes.iter().any(|n| !n.tocs.is_empty());
    let has_line_tocs = input.lines.iter().any(|l| l.toc.is_some());

    let edges: Vec<_> = input
        .edges
        .iter()
        .filter(|e| {
            !has_edge_tocs
                || e.tocs
                    .iter()
                    .any(|t| t.trim().eq_ignore_ascii_case(&toc_upper))
        })
        .cloned()
        .collect();

    let edge_crs: BTreeSet<&str> = edges
        .iter()
        .flat_map(|e| [e.from.as_str(), e.to.as_str()])
        .collect();

    let nodes: Vec<_> = input
        .nodes
        .iter()
        .filter(|n| {
            if has_node_tocs {
                n.tocs
                    .iter()
                    .any(|t| t.trim().eq_ignore_ascii_case(&toc_upper))
            } else if has_edge_tocs {
                edge_crs.contains(n.crs.as_str())
            } else {
                true
            }
        })
        .cloned()
        .collect();

    let lines: Vec<_> = input
        .lines
        .iter()
        .filter(|l| {
            !has_line_tocs
                || l.toc
                    .as_deref()
                    .map(|t| t.trim().eq_ignore_ascii_case(&toc_upper))
                    .unwrap_or(false)
        })
        .cloned()
        .collect();

    LayoutInput {
        nodes,
        edges,
        lines,
    }
}

/// Feasible octilinear placement via BFS along the graph (warm start / fallback).
pub fn seed_octilinear(
    stations: &[String],
    undirected: &[(String, String)],
    geo: &BTreeMap<String, (f64, f64)>,
) -> Result<(BTreeMap<String, (i32, i32)>, BTreeMap<(String, String), usize>)> {
    let mut adj: BTreeMap<String, Vec<String>> =
        stations.iter().map(|c| (c.clone(), Vec::new())).collect();
    for (u, v) in undirected {
        adj.entry(u.clone()).or_default().push(v.clone());
        adj.entry(v.clone()).or_default().push(u.clone());
    }

    let mut pos: BTreeMap<String, (i32, i32)> = BTreeMap::new();
    let mut edge_dir: BTreeMap<(String, String), usize> = BTreeMap::new();
    let mut occupied: BTreeSet<(i32, i32)> = BTreeSet::new();

    let place_free = |near: (i32, i32), prefer_sector: usize, occ: &BTreeSet<(i32, i32)>| {
        let (cx, cy) = near;
        let step0: &[i32] = &[0];
        let step_n: &[i32] = &[0, 1, -1, 2, -2, 3, -3, 4];
        for step in 0..80 {
            let deltas = if step == 0 { step0 } else { step_n };
            for &delta in deltas {
                let r = (prefer_sector as i32 + delta).rem_euclid(DIR_COUNT as i32) as usize;
                let (sx, sy) = DIR_DELTA[r];
                let (nx, ny) = if step == 0 {
                    (cx, cy)
                } else {
                    (cx + sx * step, cy + sy * step)
                };
                if !occ.contains(&(nx, ny)) {
                    return Ok((nx, ny));
                }
            }
        }
        bail!("metro_layout: seed grid exhausted")
    };

    for root in stations {
        if pos.contains_key(root) {
            continue;
        }
        let origin = if pos.is_empty() {
            (0, 0)
        } else {
            *occupied.iter().next().unwrap_or(&(0, 0))
        };
        let (rx, ry) = place_free(origin, 0, &occupied)?;
        pos.insert(root.clone(), (rx, ry));
        occupied.insert((rx, ry));

        let mut queue = VecDeque::new();
        queue.push_back(root.clone());
        while let Some(crs) = queue.pop_front() {
            let (cx, cy) = pos[&crs];
            let mut neighbors = adj.get(&crs).cloned().unwrap_or_default();
            neighbors.sort();
            for other in neighbors {
                if let Some(&(ox, oy)) = pos.get(&other) {
                    store_edge_dir(&mut edge_dir, &crs, &other, dir_from_delta(ox - cx, oy - cy));
                    continue;
                }
                let (ux, uy) = geo[&crs];
                let (vx, vy) = geo[&other];
                let sector = geo_sector(ux, uy, vx, vy);
                let mut placed = false;
                for step in 1..12 {
                    for delta in [0i32, 1, -1, 2, -2, 3, -3, 4] {
                        let r = (sector as i32 + delta).rem_euclid(DIR_COUNT as i32) as usize;
                        let (sx, sy) = DIR_DELTA[r];
                        let (nx, ny) = (cx + sx * step, cy + sy * step);
                        if occupied.contains(&(nx, ny)) {
                            continue;
                        }
                        pos.insert(other.clone(), (nx, ny));
                        occupied.insert((nx, ny));
                        store_edge_dir(&mut edge_dir, &crs, &other, r);
                        queue.push_back(other.clone());
                        placed = true;
                        break;
                    }
                    if placed {
                        break;
                    }
                }
                if !placed {
                    let (nx, ny) = place_free((cx, cy), sector, &occupied)?;
                    pos.insert(other.clone(), (nx, ny));
                    occupied.insert((nx, ny));
                    store_edge_dir(&mut edge_dir, &crs, &other, dir_from_delta(nx - cx, ny - cy));
                    queue.push_back(other);
                }
            }
        }
    }

    for (u, v) in undirected {
        if !edge_dir.contains_key(&(u.clone(), v.clone())) {
            let (ux, uy) = geo[u];
            let (vx, vy) = geo[v];
            edge_dir.insert((u.clone(), v.clone()), geo_sector(ux, uy, vx, vy));
        }
    }
    Ok((pos, edge_dir))
}

pub fn result_from_positions(
    pos: &BTreeMap<String, (f64, f64)>,
    undirected: &[(String, String)],
    meta: &BTreeMap<String, StationMeta>,
) -> LayoutOutput {
    let mut stations: Vec<OutputStation> = pos
        .iter()
        .map(|(crs, &(x, y))| OutputStation {
            crs: crs.clone(),
            x,
            y,
            rank: meta[crs].rank,
            lane: meta[crs].lane,
        })
        .collect();
    stations.sort_by(|a, b| a.crs.cmp(&b.crs));

    let mut edges: Vec<OutputEdge> = undirected
        .iter()
        .map(|(a, b)| OutputEdge {
            from: a.clone(),
            to: b.clone(),
        })
        .collect();
    edges.sort_by(|a, b| (&a.from, &a.to).cmp(&(&b.from, &b.to)));

    LayoutOutput { stations, edges }
}

pub fn result_from_seed(
    pos: &BTreeMap<String, (i32, i32)>,
    undirected: &[(String, String)],
    meta: &BTreeMap<String, StationMeta>,
) -> LayoutOutput {
    let as_f64: BTreeMap<String, (f64, f64)> = pos
        .iter()
        .map(|(crs, &(x, y))| (crs.clone(), (x as f64, y as f64)))
        .collect();
    result_from_positions(&as_f64, undirected, meta)
}
