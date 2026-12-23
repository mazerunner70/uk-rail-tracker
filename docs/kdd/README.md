# KDD — design docs

This folder holds the **design document** for this app (Knowledge-Driven Development / design knowledge).

Put architecture, product/design decisions, and related KDD material here — not under other `docs/` trees.

### Conventions

- Each KDD starts with a **Glossary** of local terms used in that doc (constants, shorthand, project names). Include only terms that help quick readability.
- Project-wide place/path names are defined in **[KDD-002](002-terminology-map.md)** (diagrams are normative). Prefer those definitions in new prose and code; migrate older identifiers over time.

## Catalogue

| ID | Document |
|----|----------|
| [KDD-001](001-live-track-station-chart-window.md) | Live-track chart — historical Line spine + **train-tracking** windows |
| [KDD-002](002-terminology-map.md) | Project terminology map (Station → adjacent → Segment/Route → JunctionSegment → Journey; canon) |
| [KDD-003](003-journey-window-station-chart.md) | Live-track chart Stations — **implemented**: merge Journeys through S → ±5 + Junction side branches |
| [KDD-004](004-client-backend-data-needs.md) | Client UI data needs vs backend supply (volumes, fallbacks, cache/TTL) |
| [KDD-006](006-octilinear-network-layout.md) | Octilinear network layout via PuLP + HiGHS (moved from Confluence ADR-001) |
| [KDD-007](007-aws-deployment.md) | Least-cost AWS deployment for always-on server and Darwin Kafka client (moved from Confluence ADR-002) |
| [KDD-008](008-board-contract.md) | Board contract (Release 0.5): `GET /board` service-day and legacy modes, `GET /service`, shared fixture folder, catalogue check, saved board copy |
| [KDD-009](009-ci-cd.md) | CI/CD (Release 0.55): four outputs from GitHub Actions, localhost pull command, APK storage and signing |

### Moved to Confluence

Product planning material (competitor analysis, feature analysis, release scope and epics) is canonical in Confluence (space URT), not here. KDD-005 (competitor analysis) is now the Confluence page tree:

- [Competitor analysis (KDD-005)](https://mazer92.atlassian.net/wiki/spaces/URT/pages/5767169) with 11 dossiers as children
- [Release 1.0 scope](https://mazer92.atlassian.net/wiki/spaces/URT/pages/5537816) with [Feature analysis (F1-F18)](https://mazer92.atlassian.net/wiki/spaces/URT/pages/5472277) and [Release 0.5 — Stations & boards](https://mazer92.atlassian.net/wiki/spaces/URT/pages/5701634) (feature breakdown, UX deep dive, Jira epics)

KDD number 005 is retired in the repo; do not reuse it. The station-boards mock PNG lives at [`../assets/station-boards-mock.png`](../assets/station-boards-mock.png).
