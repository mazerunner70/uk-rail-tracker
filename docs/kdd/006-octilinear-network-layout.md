---
id: KDD-006
title: Octilinear network layout via PuLP + HiGHS
type: Architecture decision
status: accepted
date: 2026-11-15
app: local-timetable
related:
  - docs/kdd/002-terminology-map.md
  - docs/kdd/007-aws-deployment.md
source_of_truth:
  - apps/local-timetable/server/layout/README.md
  - apps/local-timetable/server/layout/metro_layout.py
  - apps/local-timetable/server/src/metroLayoutBridge.ts
  - apps/local-timetable/server/src/networkSchematicFile.ts
---

# KDD-006 — Octilinear network layout via PuLP + HiGHS

Why the network diagram is solved as an octilinear MILP in a Python child process spawned by the Node server. Migrated from Confluence ADR-001 (originally 2026-11-15); this repo file is now the canonical copy.

## Glossary

| Term | Meaning |
|------|---------|
| **Octilinear** | Schematic style where every edge is horizontal, vertical, or ±45° (8 directions, numbered 0–7) |
| **MILP / MIP** | Mixed-integer linear program; the layout formulation (Nöllenburg-style) |
| **PuLP** | Python modelling library used to express the MILP |
| **HiGHS / `highspy`** | Open-source solver (and its Python binding) used to solve it; no commercial licence |
| **MCA load** | Import of the timetable (MCA) file into SQLite; triggers layout afterwards |
| **`network-schematic.json`** | Layout output consumed by the screen; written beside `timetable.sqlite` |
| **`METRO_LAYOUT_ENGINE`** | `milp` (default, solver) or `geo` (in-process TypeScript schematic for tests) |
| **Degree** | Number of adjacent Stations; Junction ≥ 3 in [KDD-002](002-terminology-map.md); here ≤ 8 is the octilinear limit |

## Status

**Accepted** · 2026-11-15 · Scope: `apps/local-timetable` network diagram.

## Context

The local-timetable **screen** draws a network map from calling-point topology. A pure geographic plot is hard to read (uneven spacing, overlapping corridors). Classic transit maps use an **octilinear** schematic: every edge is horizontal, vertical, or ±45°, with topology preserved and geography only a soft guide.

After each MCA load the server must produce `network-schematic.json` for the UI. Layout is NP-hard; we need a reproducible solver path that runs in Docker without a commercial MIP licence, plus a fast fallback for tests.

> **Why this looks unusual.** Compose starts the Node HTTP server first. The MILP is *not* a separate container or pre-start job — it runs later, inside that already-running Node process, by spawning Python after the MCA write. That crosses a language boundary mid-load. We accept it because the mature libraries for this formulation (PuLP + HiGHS via `highspy`) are Python packages; there is no first-class Node solver stack we chose to adopt. A dedicated layout microservice would add deploy surface without removing the Python dependency.

## Decision

1. Model the network as a **Nöllenburg-style octilinear MILP** (directions 0–7; max Station degree ≤ 8).
2. Solve it with **PuLP + HiGHS** in Python (`apps/local-timetable/server/layout/metro_layout.py`), not Gurobi OptiMods — the free solvers are available as Python libraries.
3. Keep the Node server as orchestrator: build layout input from SQLite + station geo, spawn the Python script over stdin/stdout JSON after MCA load (not before Node listens), map coordinates into the diagram, and write `network-schematic.json` atomically (`metroLayoutBridge.ts` / `networkSchematicFile.ts`).
4. Default `METRO_LAYOUT_ENGINE=milp` in Compose. Allow `METRO_LAYOUT_ENGINE=geo` for the in-process TypeScript schematic used by unit tests and quick local runs.

## Consequences

### Positive

- Readable metro-style map aligned with published octilinear practice.
- No commercial solver licence (HiGHS via `highspy`).
- Clear language split: TypeScript owns I/O and diagram assembly; Python owns the MIP.
- The `geo` engine keeps tests fast without spawning a solver.

### Negative / trade-offs

- Architecturally awkward: a long-running Python child inside the Node service rather than a separate layout job/service.
- Server image must ship Python + PuLP + HiGHS (`/opt/metro-layout` in Docker).
- MILP can take minutes on larger graphs (default time limit 1200 s via `METRO_LAYOUT_TIME_LIMIT_SEC`), blocking load completion while Node stays up.
- Stations with degree > 8 cannot be laid out octilinearly as-is.
- Stdout must isolate the result JSON from any HiGHS banners (the bridge takes the last JSON object line).

## How it fits the stack

```text
docker compose up → Node listens on :8080
MCA load (e.g. mca-load.sh) → SQLite
    → buildLayoutInput (Node, geo seed)
    → spawn metro_layout.py (PuLP + HiGHS)  OR  layoutDiagram geo (tests)
    → network-schematic.json beside timetable.sqlite
    → screen reads schematic via server HTTP
```

## Key knobs

| Variable | Default | Meaning |
|----------|---------|---------|
| `METRO_LAYOUT_ENGINE` | `milp` | `milp` or `geo` (legacy `optimods` → `milp`) |
| `METRO_LAYOUT_TIME_LIMIT_SEC` | `1200` | HiGHS wall-clock limit |
| `METRO_LAYOUT_PYTHON` | `python3` | Interpreter with PuLP + `highspy` |

## References

- Code: `apps/local-timetable/server/layout/README.md`, `layout/metro_layout.py`, `src/metroLayoutBridge.ts`
- Nöllenburg & Wolff — MIP for high-quality metro maps (octilinear hard constraints)
- Earlier experiment used Gurobi OptiMods; superseded by PuLP + HiGHS for licensing
- Sibling decision: [KDD-007](007-aws-deployment.md)
