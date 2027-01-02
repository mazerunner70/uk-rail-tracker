//! Standalone octilinear metro layout solver (`E5-S7` / `SCRUM-148`).
//!
//! Ports `apps/local-timetable/server/layout/metro_layout.py` to Rust using
//! `good_lp` + `highs`, with configurable TOC allow-list support (`LM` first).

pub mod seed;
pub mod solver;
pub mod types;

pub use seed::{
    degrees, dir_cost, dir_from_delta, edge_key, filter_input_by_toc, geo_sector, jitter_geo,
    result_from_positions, result_from_seed, seed_octilinear,
};
pub use solver::solve_layout;
pub use types::{InputEdge, InputLineHop, InputNode, LayoutInput, LayoutOutput, OutputEdge, OutputStation};

use anyhow::Result;
use std::collections::BTreeMap;

/// Runs layout once for each TOC in `tocs` (e.g. `["LM"]`).
pub fn solve_layout_by_toc(
    input: &LayoutInput,
    tocs: &[String],
    time_limit_sec: f64,
) -> Result<BTreeMap<String, LayoutOutput>> {
    let mut out = BTreeMap::new();
    for toc in tocs {
        let code = toc.trim().to_ascii_uppercase();
        if code.is_empty() {
            continue;
        }
        let filtered = filter_input_by_toc(input, &code);
        let result = solve_layout(&filtered, time_limit_sec)?;
        out.insert(code, result);
    }
    Ok(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn filters_by_toc_and_preserves_legacy_untagged_inputs() {
        let legacy = LayoutInput {
            nodes: vec![
                InputNode { crs: "BHM".into(), x: 0.0, y: 0.0, rank: 1, lane: 0, tocs: vec![] },
                InputNode { crs: "EUS".into(), x: 1.0, y: 1.0, rank: 1, lane: 0, tocs: vec![] },
            ],
            edges: vec![InputEdge { from: "BHM".into(), to: "EUS".into(), tocs: vec![] }],
            lines: vec![],
        };
        let filtered = filter_input_by_toc(&legacy, "LM");
        assert_eq!(filtered.nodes.len(), 2);
        assert_eq!(filtered.edges.len(), 1);

        let tagged = LayoutInput {
            nodes: vec![
                InputNode { crs: "BHM".into(), x: 0.0, y: 0.0, rank: 1, lane: 0, tocs: vec!["LM".into()] },
                InputNode { crs: "EUS".into(), x: 1.0, y: 1.0, rank: 1, lane: 0, tocs: vec!["LM".into(), "VT".into()] },
                InputNode { crs: "MAN".into(), x: 0.0, y: -1.0, rank: 1, lane: 0, tocs: vec!["VT".into()] },
            ],
            edges: vec![
                InputEdge { from: "BHM".into(), to: "EUS".into(), tocs: vec!["LM".into()] },
                InputEdge { from: "EUS".into(), to: "MAN".into(), tocs: vec!["VT".into()] },
            ],
            lines: vec![],
        };
        let lm = filter_input_by_toc(&tagged, "lm");
        assert_eq!(lm.nodes.len(), 2);
        assert_eq!(lm.edges.len(), 1);
        assert_eq!(lm.edges[0].from, "BHM");
    }

    #[test]
    fn seed_produces_feasible_distinct_octilinear_positions() {
        let stations = vec!["A".to_string(), "B".to_string(), "C".to_string()];
        let undirected = vec![
            ("A".to_string(), "B".to_string()),
            ("B".to_string(), "C".to_string()),
        ];
        let mut geo_raw = BTreeMap::new();
        geo_raw.insert("A".to_string(), (0.0, 0.0));
        geo_raw.insert("B".to_string(), (1.0, 0.0));
        geo_raw.insert("C".to_string(), (2.0, 1.0));
        let geo = jitter_geo(&geo_raw);
        let (pos, _dirs) = seed_octilinear(&stations, &undirected, &geo).unwrap();
        assert_eq!(pos.len(), 3);
        assert_ne!(pos["A"], pos["B"]);
        assert_ne!(pos["B"], pos["C"]);
    }

    #[test]
    fn direction_sector_and_cost_match_python() {
        assert_eq!(geo_sector(0.0, 0.0, 1.0, 0.0), 0); // E
        assert_eq!(geo_sector(0.0, 0.0, 1.0, 1.0), 1); // SE
        assert_eq!(geo_sector(0.0, 0.0, 0.0, 1.0), 2); // S
        assert_eq!(dir_cost(0, 0), 0.0);
        assert_eq!(dir_cost(0, 1), 1.0);
        assert_eq!(dir_cost(0, 2), 4.0);
        assert_eq!(dir_cost(0, 4), 8.0);
    }
}
