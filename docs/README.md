# UK Rail Tracker — Documentation

Product and engineering documentation for the UK Rail Tracker Android app.

## Product docs

| Document | Description |
|----------|-------------|
| [Product vision](product-vision.md) | Goals, audience, design principles, and future backlog |
| [Milestone roadmap](milestone-roadmap.md) | Phased delivery plan (M0–M9) with acceptance criteria |
| [M0 + M1 Nearby plan](m0-m1-nearby-plan.md) | Stations + GPS closest-station slice; emulator & phone deploy |
| [Data sources](data-sources.md) | Live rail APIs, credentials, and endpoint mapping |
| [Architecture](architecture.md) | App layers, commute session design, local storage, offline, privacy |
| [State model](state-model.md) | Walk-up → boarding → on-train → finish (geofence to journey_log) |
| [Commute state machine](commute-state-machine.md) | Session variants, priority event reduction, loop, and effects |
| [Commute session slices](commute-session-slices.md) | Vertical-slice progress: reduce / effects / HomeViewModel |
| [Simulated test journey](simulated-journey.md) | In-app GPS sim + live Darwin Refresh (`includeSimulator`) |
| [Compensation guide](compensation-guide.md) | UK Delay Repay rules by operator (M7 support) |

## Android build docs

Toolchain setup, Gradle scaffold, and emulator/phone workflows live under [android/docs/](../android/docs/):

- [Android native app plan](../android/docs/android-native-app-plan.md) — runbook
- [Android native app implementation](../android/docs/android-native-app-impl.md) — Hello World spec

## Design docs (KDD)

App design documentation lives under **[kdd/](kdd/)** — that is the home for the design doc for this app.

## Product planning (Confluence)

Release scope, feature analysis, release epics and competitor analysis are canonical in Confluence (space URT), not in this repo:

- [Release 1.0 scope](https://mazer92.atlassian.net/wiki/spaces/URT/pages/5537816) (releases 0.5 to 1.0), with [Feature analysis (F1-F18)](https://mazer92.atlassian.net/wiki/spaces/URT/pages/5472277) and [Release 0.5 — Stations & boards](https://mazer92.atlassian.net/wiki/spaces/URT/pages/5701634)
- [Competitor analysis (KDD-005)](https://mazer92.atlassian.net/wiki/spaces/URT/pages/5767169) and its 11 dossiers
- [Ways of working — Jira](https://mazer92.atlassian.net/wiki/spaces/URT/pages/5341186) (includes the "Where documents live" rule)

## Release 0.5 mockups (Stations & boards)

Station board mockups (draft design, from the AI-DLC Refined Mockups stage). Source and full spec: `aidlc/spaces/default/intents/261212-release-0-5-stations-boa/inception/refined-mockups/`.

| Image | Shows |
|-------|-------|
| [Core layout](assets/release-0-5/01-board-core.png) | Live board, expanded row, station info sheet |
| [States](assets/release-0-5/02-board-states.png) | Loading, error, no data, no more today |
| [Modes and filters](assets/release-0-5/03-board-modes.png) | Arrivals, Next 60 min with Earlier strip, Calling at |
| [Freshness, scale, Nearby](assets/release-0-5/04-board-freshness-scale-nearby.png) | Stale, 1.5x text, Nearby peek |
| [First draft](assets/release-0-5/00-station-page-draft.png) | Early sketch, superseded by the four above |

## Implementation plans

Phased build plans live under **[impl/](impl/)**:

- [Local timetable — native Android](impl/local-timetable-android.md) — new app under `apps/local-timetable/android/` (not an update to root `android/`)
- [Release 0.55 — CI/CD build plan](impl/v0.55/README.md) — function contracts and build order; decisions in [KDD-009](kdd/009-ci-cd.md), scope in [Confluence](https://mazer92.atlassian.net/wiki/spaces/URT/pages/8060930)

## Project layout

```text
uk-rail-tracker/
├── docs/                  # product docs (this directory)
│   ├── kdd/               # design doc / KDD (canonical location)
│   └── impl/              # implementation plans
├── android/               # Kotlin + Compose commute app (UK Rail Tracker)
├── apps/local-timetable/  # local timetable server + web (+ planned Android)
├── stations.xml           # static National Rail station directory (JSON)
└── README.md
```

## Current status

- **Android app**: v0.7.0 — Nearby, Home (M4–M6 walk-up → boarding → on-train), Journeys (M3 v1), Settings
- **Station data**: 2,612 stations bundled at repo root (`stations.xml`)
- **Live rail APIs**: OpenLDBWS `GetArrDepBoardWithDetails` only
- **Next milestone**: [M7 — Disruption history + compensation](milestone-roadmap.md#m7--disruption-history--compensation)

