# Unit Dependencies: Release 0.5 "Stations & boards"

Which Unit needs which. This is the shape only: it gives no build order and names no critical path, because Delivery Planning chooses the order. Inputs: `components.md` (the catalogue edges), `decisions.md` (ADR-001 to ADR-020), `requirements.md` and `stories.md` (the stories' Jira "blocks" links).

## Glossary

| Term | Meaning |
|---|---|
| Depends on | A Unit needs another Unit's code, or its tests need it, to build or pass. A Jira "blocks" link is a delivery order and is not by itself a dependency. |
| Independent | No path between two Units either way. They can be built in any order, or at the same time in separate copies of the project. |
| Fixture | The shared folder `apps/local-timetable/contract/board/` owned by U1. Server, web and Android assert it. |

## The graph

```mermaid
graph TD
  U1["U1 u1-foundations"]
  U2["U2 u2-server-board"]
  U3["U3 u3-web-board"]
  U4["U4 u4-android-board-foundation"]
  U5["U5 u5-board-first-page"]
  U6["U6 u6-freshness-disruption"]
  U7["U7 u7-modes-filters-depth"]
  U8["U8 u8-nearby"]
  U9["U9 u9-board-ui-tests"]
  U2 --> U1
  U3 --> U1
  U4 --> U1
  U5 --> U4
  U6 --> U5
  U7 --> U6
  U8 --> U7
  U9 --> U1
  U9 --> U7
```

Text fallback: U1 depends on nothing. U2, U3 and U4 each depend on U1. U5 depends on U4, U6 on U5, U7 on U6 and U8 on U7. U9 depends on U1 and U7. An arrow reads "depends on".

```yaml
units:
  - name: u1-foundations
    kind: packaging
    depends_on: []
  - name: u2-server-board
    kind: service
    depends_on: [u1-foundations]
  - name: u3-web-board
    kind: ui
    depends_on: [u1-foundations]
  - name: u4-android-board-foundation
    kind: library
    depends_on: [u1-foundations]
  - name: u5-board-first-page
    kind: ui
    depends_on: [u4-android-board-foundation]
  - name: u6-freshness-disruption
    kind: ui
    depends_on: [u5-board-first-page]
  - name: u7-modes-filters-depth
    kind: ui
    depends_on: [u6-freshness-disruption]
  - name: u8-nearby
    kind: ui
    depends_on: [u7-modes-filters-depth]
  - name: u9-board-ui-tests
    kind: library
    depends_on: [u1-foundations, u7-modes-filters-depth]
```

## Why each edge exists

| Edge | Reason |
|---|---|
| U2 to U1 | The server asserts the fixture cases whose scope is `server` and writes to the written contract (AC5.9.3, US5.2 and US5.8 dependencies). |
| U3 to U1 | The web mapper asserts the cases whose scope is `web` (AC5.4.2). |
| U4 to U1 | The Android client decodes the golden responses and the domain tests assert the `android` and `explore` cases; the Android build copies the fixture in (AC5.9.2). |
| U5 to U4 | The first board page projects rows with `BoardProjector`, reads the answer through `BoardRepository` and uses `ServiceDayClock`. |
| U6 to U5 | It extends the view model, the reducer and the screen that U5 creates, and fills U5's freshness and disruption slots. |
| U7 to U6 | It extends the same reducer, view model, screen and navigation, and builds on the saved copy and the refresh behaviour. Two Units that edit the same files are not independent. |
| U8 to U7 | It fills the board header's "You're here" in the view model and screen, and reuses the repository, projector and design system. |
| U9 to U1 | The Android workflow that runs the UI tests, and the CI settings, come from U1 (US5.7 blocks US5.10). |
| U9 to U7 | The tests drive the finished board screen, with its chips, strip and pin star (AC5.10.3 names AC3.5.1 and AC3.6.1). |

## Integration points

| Between | Point | Shape |
|---|---|---|
| Server (U2) and every client (U3, U4) | `GET /board` and `GET /service` | Additive JSON; `503 {reason}` and `400 {error}` bodies. Held to the fixture's golden responses. No unit imports another codebase's code. |
| U1 and U2, U3, U4 | The fixture folder and the written contract KDD | Files. The server and web read the folder directly; the Android build copies it. |
| U4 and U5 to U8 | `BoardRepository`, the board answer model, `BoardProjector` | Kotlin types in `:domain` and `:app`. |
| U5 and U6, U7, U8 | The reducer's event and effect lists and the screen's UI state | Extension slots in U5's components (see "Catalogue edges that run against Unit edges" in `unit-of-work.md`). |
| U7 and the existing Search screen and explore route | The Calling at picker result and the Track train route | The saved-state pick result and the existing explore route. |
| U1 and U4 | The shared 503 reason list | One list, read by the server, web and Kotlin tests. |

The two HTTP edges in the catalogue, `LocalTimetableApiClient` (U4) to `TimetableHttpApi` (U2) and `WebScreen` (U3) to `TimetableHttpApi`, are satisfied by the U1 golden responses, not by U2 code. The web and client tests (including AC5.4.3) read those golden responses, so U3 and U4 do not need U2 to be built first. The check against the real server is a Build and Test activity (Q5 A).

Nothing crosses a Unit boundary by a shared database table or an event. The Room database is not changed.

## Parallel development opportunities

All of these have no path between them; Delivery Planning decides which to use. Construction is serial from this one session, so they matter for sequencing choices, not for concurrency.

- After U1: U2, U3 and U4 are independent of one another.
- The server and web Units (U2, U3) are independent of the whole Android chain (U4 to U8).
- After U7: U8 and U9 are independent of one another.
- U1 alone must precede everything else.

## What this document does not say

It does not pick an order and it names no critical path. The team practice orders the layers (catalogue and server, then web, then Android `:domain`, then `:app`) and D20 puts the app first with the web lowest priority; Delivery Planning weighs those.
