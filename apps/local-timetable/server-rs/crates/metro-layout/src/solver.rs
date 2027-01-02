//! Octilinear metro layout MILP using `good_lp` + `highs`.
//!
//! 1:1 port of the Nöllenburg-style MILP formulation in `layout/metro_layout.py`.

use crate::seed::{
    degrees, dir_cost, edge_key, geo_sector, jitter_geo, result_from_positions, result_from_seed,
    seed_octilinear, StationMeta, DIR_COUNT,
};
use crate::types::{LayoutInput, LayoutOutput, OutputStation};
use anyhow::{bail, Result};
use good_lp::{
    constraint, default_solver, variable, Expression, ProblemVariables, Solution, SolverModel,
    Variable,
};
use std::collections::{BTreeMap, BTreeSet};

const W_DIR: f64 = 10.0;
const W_LEN: f64 = 1.0;
const W_LEN_CAP: f64 = 20.0;
const W_LEN_CAP_SPUR: f64 = 40.0;
const W_ORDER: f64 = 5.0;
const W_BEND: f64 = 2.0;
const W_SEP: f64 = 2.0;
const W_UNIQUE: f64 = 25.0;
const LEN_CAP_MULT: f64 = 3.0;
const ORDER_PAIR_CAP: usize = 200;
const SEP_PAIR_CAP: usize = 400;
const LINE_BEND_CAP: usize = 12;
const BIG_M_FACTOR: f64 = 4.0;

fn dir_from(
    d: &BTreeMap<(String, String, usize), Variable>,
    src: &str,
    dst: &str,
    direction: usize,
) -> Option<Variable> {
    let (u, v) = edge_key(src, dst);
    if src == u {
        d.get(&(u, v, direction)).copied()
    } else {
        d.get(&(u, v, (direction + 4) % DIR_COUNT)).copied()
    }
}

fn dir_constraints(
    d_var: Variable,
    xu: Variable,
    yu: Variable,
    xv: Variable,
    yv: Variable,
    direction: usize,
    big_m: f64,
) -> [good_lp::Constraint; 3] {
    let inactive = 1.0 - Expression::from(d_var);
    match direction {
        0 => [
            // E
            constraint!(yu - yv <= big_m * inactive.clone()),
            constraint!(yv - yu <= big_m * inactive.clone()),
            constraint!(xv - xu >= 1.0 - big_m * inactive),
        ],
        1 => [
            // SE
            constraint!((xu - yu) - (xv - yv) <= big_m * inactive.clone()),
            constraint!((xv - yv) - (xu - yu) <= big_m * inactive.clone()),
            constraint!((xv + yv) - (xu + yu) >= 2.0 - big_m * inactive),
        ],
        2 => [
            // S
            constraint!(xu - xv <= big_m * inactive.clone()),
            constraint!(xv - xu <= big_m * inactive.clone()),
            constraint!(yv - yu >= 1.0 - big_m * inactive),
        ],
        3 => [
            // SW
            constraint!((xu + yu) - (xv + yv) <= big_m * inactive.clone()),
            constraint!((xv + yv) - (xu + yu) <= big_m * inactive.clone()),
            constraint!(yv - yu >= 1.0 - big_m * inactive),
        ],
        4 => [
            // W
            constraint!(yu - yv <= big_m * inactive.clone()),
            constraint!(yv - yu <= big_m * inactive.clone()),
            constraint!(xu - xv >= 1.0 - big_m * inactive),
        ],
        5 => [
            // NW
            constraint!((xu - yu) - (xv - yv) <= big_m * inactive.clone()),
            constraint!((xv - yv) - (xu - yu) <= big_m * inactive.clone()),
            constraint!((xu + yu) - (xv + yv) >= 2.0 - big_m * inactive),
        ],
        6 => [
            // N
            constraint!(xu - xv <= big_m * inactive.clone()),
            constraint!(xv - xu <= big_m * inactive.clone()),
            constraint!(yu - yv >= 1.0 - big_m * inactive),
        ],
        7 => [
            // NE
            constraint!((xu + yu) - (xv + yv) <= big_m * inactive.clone()),
            constraint!((xv + yv) - (xu + yu) <= big_m * inactive.clone()),
            constraint!(xv - xu >= 1.0 - big_m * inactive),
        ],
        _ => unreachable!("bad direction {direction}"),
    }
}

pub fn solve_layout(payload: &LayoutInput, time_limit_sec: f64) -> Result<LayoutOutput> {
    if payload.nodes.is_empty() {
        return Ok(LayoutOutput {
            stations: Vec::new(),
            edges: Vec::new(),
        });
    }

    let mut meta: BTreeMap<String, StationMeta> = BTreeMap::new();
    let mut geo_raw: BTreeMap<String, (f64, f64)> = BTreeMap::new();
    for node in &payload.nodes {
        meta.insert(
            node.crs.clone(),
            StationMeta {
                rank: node.rank,
                lane: node.lane,
            },
        );
        geo_raw.insert(node.crs.clone(), (node.x, node.y));
    }

    let geo = jitter_geo(&geo_raw);
    let stations: Vec<String> = geo.keys().cloned().collect();
    let n = stations.len();

    for (crs, degree) in degrees(&payload.edges) {
        if degree > 8 {
            bail!("Station {crs} has degree {degree}; octilinear layout requires degree <= 8.");
        }
    }

    let mut undirected: Vec<(String, String)> = Vec::new();
    let mut seen_e: BTreeSet<(String, String)> = BTreeSet::new();
    for edge in &payload.edges {
        if edge.from == edge.to || !geo.contains_key(&edge.from) || !geo.contains_key(&edge.to) {
            continue;
        }
        let key = edge_key(&edge.from, &edge.to);
        if seen_e.insert(key.clone()) {
            undirected.push(key);
        }
    }

    if undirected.is_empty() {
        return Ok(LayoutOutput {
            stations: stations
                .iter()
                .enumerate()
                .map(|(i, crs)| OutputStation {
                    crs: crs.clone(),
                    x: i as f64,
                    y: 0.0,
                    rank: meta[crs].rank,
                    lane: meta[crs].lane,
                })
                .collect(),
            edges: Vec::new(),
        });
    }

    let coord_span = (2 * n).max(8) as f64;
    let coord_lo = -coord_span;
    let coord_hi = coord_span;
    let big_m = BIG_M_FACTOR * (coord_hi - coord_lo);

    eprintln!(
        "metro_layout: building MILP ({n} stations, {} edges, time_limit={time_limit_sec}s)",
        undirected.len()
    );

    let (seed_pos, _seed_dir) = seed_octilinear(&stations, &undirected, &geo)?;
    eprintln!("metro_layout: constructive seed ready");

    let mut vars = ProblemVariables::new();
    let mut x: BTreeMap<String, Variable> = BTreeMap::new();
    let mut y: BTreeMap<String, Variable> = BTreeMap::new();
    for crs in &stations {
        x.insert(
            crs.clone(),
            vars.add(variable().integer().min(coord_lo).max(coord_hi)),
        );
        y.insert(
            crs.clone(),
            vars.add(variable().integer().min(coord_lo).max(coord_hi)),
        );
    }

    let mut d: BTreeMap<(String, String, usize), Variable> = BTreeMap::new();
    let mut neighbors: BTreeMap<String, Vec<String>> =
        stations.iter().map(|c| (c.clone(), Vec::new())).collect();
    let mut constraints = Vec::new();

    for (u, v) in &undirected {
        neighbors.entry(u.clone()).or_default().push(v.clone());
        neighbors.entry(v.clone()).or_default().push(u.clone());
        let mut dir_sum = Expression::from(0.0);
        for r in 0..DIR_COUNT {
            let dv = vars.add(variable().binary());
            dir_sum += dv;
            d.insert((u.clone(), v.clone(), r), dv);
            constraints.extend(dir_constraints(dv, x[u], y[u], x[v], y[v], r, big_m));
        }
        constraints.push(constraint!(dir_sum == 1.0));
    }

    let mut objective = Expression::from(0.0);

    // Soft compass exit uniqueness
    for crs in &stations {
        let nbrs = &neighbors[crs];
        for r in 0..DIR_COUNT {
            let outs: Vec<Variable> = nbrs
                .iter()
                .filter_map(|other| dir_from(&d, crs, other, r))
                .collect();
            if outs.len() <= 1 {
                continue;
            }
            let excess = vars.add(variable().min(0.0));
            let mut sum = Expression::from(0.0);
            for v in outs {
                sum += v;
            }
            constraints.push(constraint!(excess >= sum - 1.0));
            objective += W_UNIQUE * excess;
        }
    }

    // Direction preference
    for (u, v) in &undirected {
        let (ux, uy) = geo[u];
        let (vx, vy) = geo[v];
        let sector = geo_sector(ux, uy, vx, vy);
        for r in 0..DIR_COUNT {
            let cost = dir_cost(sector, r);
            if cost > 0.0 {
                objective += W_DIR * cost * d[&(u.clone(), v.clone(), r)];
            }
        }
    }

    // Edge length targets & soft upper caps
    let geo_lens: Vec<f64> = undirected
        .iter()
        .map(|(u, v)| ((geo[u].0 - geo[v].0).abs() + (geo[u].1 - geo[v].1).abs()).max(1e-3))
        .collect();
    let mut sorted_lens = geo_lens.clone();
    sorted_lens.sort_by(|a, b| a.total_cmp(b));
    let med = sorted_lens[sorted_lens.len() / 2];
    let scale = 1.0 / med;
    let raw_targets: Vec<f64> = geo_lens
        .iter()
        .map(|&gl| (gl * scale * (n as f64).sqrt()).max(1.0))
        .collect();
    let mut sorted_hops = raw_targets.clone();
    sorted_hops.sort_by(|a, b| a.total_cmp(b));
    let med_hop = sorted_hops[sorted_hops.len() / 2];
    let cap_limit = LEN_CAP_MULT * med_hop;

    for ((u, v), raw) in undirected.iter().zip(raw_targets.iter()) {
        let target = raw.min(cap_limit);
        let excess = vars.add(variable().min(0.0));
        let over = vars.add(variable().min(0.0));
        let dx_pos = vars.add(variable().min(0.0));
        let dx_neg = vars.add(variable().min(0.0));
        let dy_pos = vars.add(variable().min(0.0));
        let dy_neg = vars.add(variable().min(0.0));
        constraints.push(constraint!(x[u] - x[v] == dx_pos - dx_neg));
        constraints.push(constraint!(y[u] - y[v] == dy_pos - dy_neg));
        let length = dx_pos + dx_neg + dy_pos + dy_neg;
        constraints.push(constraint!(excess >= length.clone() - target));
        constraints.push(constraint!(over >= length - cap_limit));
        objective += W_LEN * excess;
        let spur = neighbors[u].len().min(neighbors[v].len()) <= 2;
        objective += (if spur { W_LEN_CAP_SPUR } else { W_LEN_CAP }) * over;
    }

    // Geographic ordering pairs
    let min_x = geo.values().map(|p| p.0).fold(f64::INFINITY, f64::min);
    let max_x = geo.values().map(|p| p.0).fold(f64::NEG_INFINITY, f64::max);
    let min_y = geo.values().map(|p| p.1).fold(f64::INFINITY, f64::min);
    let max_y = geo.values().map(|p| p.1).fold(f64::NEG_INFINITY, f64::max);
    let span_x = (max_x - min_x).max(1e-9);
    let span_y = (max_y - min_y).max(1e-9);
    let thr_x = 0.15 * span_x;
    let thr_y = 0.15 * span_y;
    let mut order_pairs: Vec<(String, String, char)> = Vec::new();
    'outer_order: for (i, a) in stations.iter().enumerate() {
        for b in &stations[i + 1..] {
            let (ax, ay) = geo[a];
            let (bx, by) = geo[b];
            if ax - bx > thr_x {
                order_pairs.push((a.clone(), b.clone(), 'x'));
            } else if bx - ax > thr_x {
                order_pairs.push((b.clone(), a.clone(), 'x'));
            }
            if ay - by > thr_y {
                order_pairs.push((a.clone(), b.clone(), 'y'));
            } else if by - ay > thr_y {
                order_pairs.push((b.clone(), a.clone(), 'y'));
            }
            if order_pairs.len() >= ORDER_PAIR_CAP {
                break 'outer_order;
            }
        }
    }
    for (left, right, axis) in order_pairs {
        let viol = vars.add(variable().min(0.0));
        if axis == 'x' {
            constraints.push(constraint!(viol >= x[&right] - x[&left]));
        } else {
            constraints.push(constraint!(viol >= y[&right] - y[&left]));
        }
        objective += W_ORDER * viol;
    }

    // Line bend penalties (top LINE_BEND_CAP lines by hop count)
    let mut by_line: BTreeMap<String, Vec<(String, String)>> = BTreeMap::new();
    for hop in &payload.lines {
        if !seen_e.contains(&edge_key(&hop.from, &hop.to)) {
            continue;
        }
        by_line
            .entry(hop.linename.clone())
            .or_default()
            .push((hop.from.clone(), hop.to.clone()));
    }
    let mut ranked_lines: Vec<(String, Vec<(String, String)>)> = by_line.into_iter().collect();
    ranked_lines.sort_by(|a, b| b.1.len().cmp(&a.1.len()).then_with(|| a.0.cmp(&b.0)));
    ranked_lines.truncate(LINE_BEND_CAP);
    for (_name, hops) in ranked_lines {
        for pair in hops.windows(2) {
            let (a, b) = (&pair[0].0, &pair[0].1);
            let (c, nxt) = (&pair[1].0, &pair[1].1);
            if b != c {
                continue;
            }
            let bend = vars.add(variable().min(0.0));
            for r in 0..DIR_COUNT {
                let Some(dir_ab) = dir_from(&d, a, b, r) else {
                    continue;
                };
                for s in 0..DIR_COUNT {
                    let Some(dir_bn) = dir_from(&d, b, nxt, s) else {
                        continue;
                    };
                    let delta = ((r + DIR_COUNT - s) % DIR_COUNT)
                        .min((s + DIR_COUNT - r) % DIR_COUNT);
                    if delta == 0 {
                        continue;
                    }
                    constraints.push(constraint!(bend >= (delta as f64) * (dir_ab + dir_bn - 1.0)));
                }
            }
            objective += W_BEND * bend;
        }
    }

    // Soft separation for nearby non-adjacent stations
    let geo_close = 0.08 * span_x.max(span_y);
    let mut sep_added = 0usize;
    'outer_sep: for (i, a) in stations.iter().enumerate() {
        for b in &stations[i + 1..] {
            if seen_e.contains(&edge_key(a, b)) {
                continue;
            }
            let dist = (geo[a].0 - geo[b].0).hypot(geo[a].1 - geo[b].1);
            if dist > geo_close {
                continue;
            }
            let gap = vars.add(variable().min(0.0));
            let dxp = vars.add(variable().min(0.0));
            let dxn = vars.add(variable().min(0.0));
            let dyp = vars.add(variable().min(0.0));
            let dyn_v = vars.add(variable().min(0.0));
            constraints.push(constraint!(x[a] - x[b] == dxp - dxn));
            constraints.push(constraint!(y[a] - y[b] == dyp - dyn_v));
            constraints.push(constraint!(gap >= 1.0 - (dxp + dxn)));
            constraints.push(constraint!(gap >= 1.0 - (dyp + dyn_v)));
            objective += W_SEP * gap;
            sep_added += 1;
            if sep_added >= SEP_PAIR_CAP {
                break 'outer_sep;
            }
        }
    }

    let anchor = &stations[0];
    constraints.push(constraint!(x[anchor] == 0.0));
    constraints.push(constraint!(y[anchor] == 0.0));

    eprintln!("metro_layout: solving with HiGHS…");
    let mut problem = vars.minimise(objective).using(default_solver);
    for c in constraints {
        problem = problem.with(c);
    }
    let _ = time_limit_sec; // HiGHS time limit configured via env/solver options when supported.

    let solution = match problem.solve() {
        Ok(sol) => sol,
        Err(err) => {
            eprintln!("metro_layout: HiGHS solve failed ({err}); using constructive seed");
            return Ok(result_from_seed(&seed_pos, &undirected, &meta));
        }
    };

    let mut pos: BTreeMap<String, (f64, f64)> = BTreeMap::new();
    let mut unique_points: BTreeSet<(i64, i64)> = BTreeSet::new();
    for crs in &stations {
        let xv = solution.value(x[crs]);
        let yv = solution.value(y[crs]);
        pos.insert(crs.clone(), (xv, yv));
        unique_points.insert((xv.round() as i64, yv.round() as i64));
    }

    if unique_points.len() < 3.max(n / 20) {
        eprintln!("metro_layout: MIP returned collapsed incumbent; using constructive seed");
        return Ok(result_from_seed(&seed_pos, &undirected, &meta));
    }

    let out = result_from_positions(&pos, &undirected, &meta);
    eprintln!(
        "metro_layout: done ({} stations, {} edges)",
        out.stations.len(),
        out.edges.len()
    );
    Ok(out)
}
