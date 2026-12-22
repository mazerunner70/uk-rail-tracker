# Code generation plan: U8 `u8-nearby`

## Summary

- Builds: "You're here" on the closest Nearby card and the Station board header, plus a one-line next-departure peek on that card (US4.1, US4.2 / SCRUM-25, SCRUM-26).
- Touches: `apps/local-timetable/android/domain/` (new pure `YouAreHereRule`), `apps/local-timetable/android/app/` (`ui/nearby/`, `ui/station/` header subtitle and distance, optional small `BoardDesignSystem` / copy helpers), and new JUnit tests under both modules.
- Tests: about 40–50 new or extended JUnit 4 cases (rule thresholds, Nearby peek lifecycle, header subtitle, MockWebServer privacy) plus the existing Android suites kept green.

Functional Design, NFR Requirements, NFR Design and Infrastructure Design were skipped for this Unit (Construction stage plan: the rule and peek are fully specified in US4.1 and US4.2). This plan builds from those stories, FR4.1–FR4.4, NFR3 / NFR7, C6–C10, and the landed U5–U7 board.

## Glossary

| Term | Meaning |
|---|---|
| Closest station | First row of `GetNearbyStations` success, after deterministic tie-break when distances equal. |
| You're here | Badge / subtitle fragment shown only when `YouAreHereRule` is true for that closest station. |
| Peek | One Departures `/board` ask with `after=now`, `limit=3`, upcoming window; shows the first non-cancelled upcoming departure as one line. |
| Good fix | Location with accuracy ≤ 100.0 m and age ≤ 2 minutes (`epochMs`). |
| Unit command | The test command recorded in `unit-test-instructions.md`, run from the workspace root. |

## Ordering and approach

Test-after, one layer at a time (team Testing Posture): pure rule in `:domain`, then characterisation of landed Nearby / header, then Nearby peek and badge, then board header wiring, then Compose. "Green" means the layer's JUnit suite passes. The existing Android suite stays green at every layer. Kotlin `kotlin.code.style=official`. Pure rules live in `:domain`; Nearby UI, peek request lifecycle and board header wiring live in `:app`. No new Gradle runtime dependency. No Robolectric UI tests (U9). No Home / worker / Explore board changes. No AWS deploy. Location stays on the device and is never sent on the wire (AC4.1.5, NFR7).

Sources: US4.1, US4.2, FR4.1–FR4.4, NFR3, NFR7, `unit-of-work.md` U8, C6 (`BoardRepository`), C7 youAreHere slot, C9 (peek uses projected rows), C10 header subtitle ownership, D11 / D16 (peek shape and no poll).

**Build settlements (frozen design, implementable reading):**

| Topic | This build |
|---|---|
| YouAreHere thresholds | True only for the single closest station when distance ≤ 200.0 m, accuracy ≤ 100.0 m (present), and fix age ≤ 2 minutes. 200.1 m, 100.1 m, missing accuracy, or older fix → false. Two stations within 200 m → only the closest. |
| Distance tie-break | When two stations share the same distance metres, order by CRS ascending so the closest row is stable (today `getNearby` sorts by distance only). |
| Distance label | Metres as integer under 1 km; one decimal km from 1 km inclusive to under 10 km; whole km at 10 km+. Reuse / align with `GeoUtils.formatDistance`. Board header stops printing raw `"$distance m"` only. |
| Header subtitle | Closest + You're here → `CRS · <distance> · You're here`. Second-closest / other station with a fix → `CRS · <distance>` (no You're here). No fix / no permission → `CRS` only. Distance omitted when no good distance (never `"0 m"`). |
| Closest for the board | `StationBoardViewModel` decides You're here by ranking nearby stations the same way as Nearby (haversine + tie-break) against the opened CRS; it does not read a Nearby screen singleton. Landed `BoardSessionState.youAreHereSlot` stays unused this Unit (peek stays in `NearbyViewModel`). |
| Peek request | `BoardRequest(crs=closest, mode=Departures, after=nowHhmm, limit=3)`. No `toCrs`. Not written to `BoardCache`. |
| Peek lifecycle | Start when closest CRS becomes known or changes. Same closest CRS → no re-request. Closest change cancels the in-flight peek and starts one. Leave Nearby cancels. Failure / all cancelled / no data → omit peek; list unchanged. No timer poll (D16). |
| Peek line | Time, destination, platform of the first non-cancelled upcoming departure; `+N` when delayed. Catalogue name for destination when present, else CRS. |
| List independence | Nearby list paints from catalogue + location only; peek never blocks or rewrites list state (AC4.1.1, AC4.2.1). |
| Permissions | Denied / services off / approximate-only keep today's CTA / state models (`NeedsPermission`, `PermissionDenied`, `LocationUnavailable`). Characterise then preserve. |
| BoardSession | Do not add Nearby peek into `BoardSession` refresh. Fill C7 youAreHere by applying `YouAreHereRule` in the Station board view model / header mapper from the location provider. Peek stays in `NearbyViewModel`. |
| Privacy | MockWebServer asserts board asks carry no lat/lng/accuracy/distance query or body fields. |

## Steps

### Project structure and production configuration

- [ ] **Step 1: Skeleton.** Add no new package tree beyond `domain/.../nearby` (or `domain/.../location`) for `YouAreHereRule`, and no lockfile, Docker, Compose or CI file. New app sources stay under existing `ui/nearby` and `ui/station`. Implements FR4.1, NFR6.1.
- [ ] **Step 2: Test runner readiness.** Run `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` and record that it is green before any change; record the exact Unit command in `unit-test-instructions.md`. Implements NFR6.7, NFR6.8.

### Layer 1: business rule (`:domain`)

- [ ] **Step 3: YouAreHereRule.** New pure function / object: inputs closest flag, distance metres, accuracy metres (nullable), fix epoch ms, now epoch ms; output boolean. Constants 200.0 m, 100.0 m, 2 minutes. Deterministic; no Android types. Implements FR4.2, AC4.1.3, C7 youAreHere.
- [ ] **Step 4: YouAreHereRule tests.** New `YouAreHereRuleTest`: boundary 200.0 / 200.1, 100.0 / 100.1, missing accuracy, age 2:00 / 2:01, non-closest false, equal-distance closest only when marked closest. Run `:domain:test`. Verifies AC4.1.3.

### Layer 2: characterisation (`:app`)

- [ ] **Step 5: Characterise landed Nearby and header.** Pin: list still paints when the board client throws; permission / unavailable states; distance labels via `GeoUtils.formatDistance`; `HeaderState.youAreHere` is currently always false; header subtitle today is `CRS` or `CRS · N m`; Home / worker / Explore stay on the legacy board (existing NearbySearchCharacterisationTest). Implements AC4.1.1, AC1.4.7.
- [ ] **Step 6: Characterisation tests.** Extend `NearbySearchCharacterisationTest` and add `StationBoardHeaderCharacterisationTest` (or extend `StationBoardUiStateTest`) for the landed subtitle and `youAreHere = false`. Run `:app:testDebugUnitTest`. Verifies AC4.1.1.

### Layer 3: Nearby feature — badge and peek (`:app`)

- [ ] **Step 7: Nearby peek and You're here on the closest card.** Extend `NearbyStationRowUi` / `NearbyUiState.Content` with `youAreHere` (closest only) and optional `peek` line. On Success, apply `YouAreHereRule` with the success `UserLocation`. Start one `BoardRepository.board` peek for the closest CRS; cancel previous Job on closest change or `onCleared` / leave. Map answer through existing projector / upcoming filter to the first non-cancelled upcoming row. Same closest CRS on refresh does not re-request peek. List Content publishes before peek completes. Implements FR4.1–FR4.3, AC4.1.2, AC4.1.3, AC4.2.1–AC4.2.5, D11, D16.
- [ ] **Step 8: Nearby ViewModel tests.** New `NearbyViewModelTest` (fake location, fake catalogue, suspending / failing board repository, virtual time): list with throwing board client; distance labels; You're here boundaries via fakes; peek request shape `Departures` + `limit=3` + `after`; no second peek while closest unchanged across several minutes; closest change cancels and restarts; leave cancels; failure omits peek; all-cancelled omits peek; tie-break deterministic. Run `:app:testDebugUnitTest`. Verifies AC4.1.1–AC4.1.3, AC4.2.1–AC4.2.5.

### Layer 4: board header wiring (`:app`)

- [ ] **Step 9: Station board header subtitle.** When opening a station, resolve distance and You're here from the location provider + `YouAreHereRule` (You're here only if this CRS is the current closest under the rule). Update `subtitle(HeaderState)` to `CRS · distance · You're here` / `CRS · distance` / `CRS`. Use the shared distance formatter (no `"0 m"`). Does not send location on board requests. Implements AC4.1.4, AC4.1.5, FR4.2, FR4.4, C10.
- [ ] **Step 10: Header and privacy tests.** Extend `StationBoardViewModelTest` / `StationBoardUiStateTest`: closest station shows You're here subtitle; second-closest from Search shows distance without it; no fix → CRS only; MockWebServer (or request spy) asserts no lat/lng/accuracy/distance on board URLs. Run `:app:testDebugUnitTest`. Verifies AC4.1.4, AC4.1.5.

### Layer 5: frontend (`:app` Compose)

- [ ] **Step 11: Nearby card UI.** Closest card shows You're here when flagged; peek one-liner when present; omitted when absent. Touch targets stay ≥ 48 dp. Accessible names for the badge and peek. No ticket / fare copy. Implements AC4.1.2, AC4.2.2, AC1.1.4, AC1.1.7.
- [ ] **Step 12: Frontend tests.** New `NearbyCardCopyTest` / extend Compose model tests without Robolectric: badge text, peek line formatting (`+N`, platform), omitted peek. Run `:app:testDebugUnitTest`. Verifies AC4.1.2, AC4.2.2.

### Environment, documentation and traceability

- [ ] **Step 13: Existing Android suite.** After the layers, `:domain:test` and `:app:testDebugUnitTest` stay green. Existing CI already runs those tasks on android paths. Implements NFR6.5, NFR6.7, NFR6.8.
- [ ] **Step 14: Documentation and traceability.** After the build, write `code-summary.md`, `source-manifest.json` and `traceability.json` for this Unit. Jira SCRUM-25 / SCRUM-26 and the Unit pull request wait until this Unit's code has landed.

## Testing Contract

```json
{
  "version": 1,
  "methodology": "test-after",
  "source": "project",
  "ordering": "Implement each testable layer, then write and run that layer's tests.",
  "scope": "classic",
  "test_strategy": "standard",
  "project_type": "brownfield",
  "applicable_notes": [
    {
      "layer": "org",
      "text": "We treat tests as a first-class deliverable in every Bolt. The specific\nmethodology (TDD, BDD, ATDD, or classic test-after) is affirmed at\npractices-discovery and recorded in `team.md` under this heading with explicit\n`Methodology` and `Ordering` fields; Code Generation resolves those fields\nindependently from coverage, tooling, and scope notes.\n\nWhen no posture has been affirmed, our default per scope is:\n- **Methodology**: test-after\n- **Ordering**: implement each applicable testable layer, then write and run\n  that layer's tests.\n- `mvp`, `enterprise`, `feature`, `infra`, `classic` add an 80% line-coverage\n  floor and CI execution before merge.\n- `bugfix`, `security-patch` add a targeted regression for the specific\n  bug/vulnerability and require the existing suite to remain green.\n- `express` uses the Minimal strategy: requirement-driven unit tests (one per\n  requirement, with a happy-path floor per component); existing tests remain\n  green.\n- `poc`, `refactor`, `workshop` add no extra new-test floor and require the\n  existing suite to remain green.\n\nThe active `Test Strategy` still applies in every scope and determines test\nvolume/types. Scope floors are additive; they never reduce or replace the\nselected strategy.\n\nBuild and Test verifies defined coverage floors and affirmed quality targets;\nthey may not be weakened to make a step pass.\n\nAffirm a stricter posture in `team.md` if the team commits to one."
    },
    {
      "layer": "team",
      "text": "- **Methodology**: test-after\n- **Ordering**: Implement each applicable testable layer (station catalogue and server first, then web, then Android `:domain`, then Android `:app`), then write and run that layer's tests before the next layer starts.\n- **Green means**: the layer's tests pass and, for TypeScript layers, the type-check passes. `tsx` and esbuild do not type-check, so a passing `pnpm test` alone is not green. The server has `tsc` inside `pnpm build` (it covers `src` only, not the tests). The web app has a `noEmit` TypeScript config but no script; release 0.5 adds a type-check script for `fe`.\n- **Coverage**: There is no line-coverage gate and no coverage tool (no JaCoCo, Kover, coverage.py, pytest-cov, c8 or nyc). The bar is that each suite we touch is green and that changed behaviour has tests. Counts of existing tests come from the code knowledge base, not from running the suites.\n- **Android**: every changed behaviour gets a new or characterisation test, tied to the acceptance criteria of its story. Much of what 0.5 touches (the station DAO and search, repositories, the Station Detail board, ViewModels) has no tests today, so a green run on an empty suite proves nothing. Where the old behaviour is untested, pin it with a characterisation test, then change it. JUnit 4 with coroutines-test and MockWebServer runs `:domain:test` and `:app:testDebugUnitTest`. Robolectric is not used in this app. Instrumented tests stay off, so a device-only check is a recorded manual check.\n- **Server (TypeScript)**: `node:test` run through `tsx` with `pnpm test` in `apps/local-timetable/server` (`mca-load`, `timetable-query`, `kafka-overlay`). Tests use synthetic `.mca` fixtures and never open the multi-GB production MCA or a live broker. Tests do not read the 54.7 MB production station catalogue; use a small synthetic station fixture. `test:metro-layout` is a separate script and is not part of `pnpm test`.\n- **Web screen (TypeScript)**: `node:test` with happy-dom in `apps/local-timetable/fe/test`. Run it when `fe` changes.\n- **Live-sched (Python)**: pytest 8 from a project-local `.venv`. Run `.venv/bin/pytest tests/ -q` and record pass, fail, and skip totals before and after any edit under `server/poc/live-sched`; treat new failures as regressions. It only runs when that package changes.\n- **Cross-client board parity**: the board logic (`stationBoard`, `StationVBoard`, `isUpcomingHhmm`, stop time) is hand-ported across the web screen, the server and Android `:domain`, with \"FE parity\" comments only. We add one shared board-logic fixture (same input, expected output) asserted by each client's implementation.\n- **Station catalogue**: the three copies (`stations.xml`, `stationNames.ts`, `station-geo.json`) and the Android `stations.json` asset have no test today. We add a catalogue agreement test that the three station lists agree, and any station-identity change in 0.5 carries a check.\n- **Failure contract**: nothing tests that the three hand-mirrored 503 `{reason}` definitions agree (see Code Style). A change to the reason set updates all three and their client tests in the same Bolt.\n- Reader tests must not change the SQLite file.\n- Given/When/Then on Inception stories is the story format. We do not switch to TDD or BDD, and we add no Gherkin or feature files."
    },
    {
      "layer": "project",
      "text": "- venv should be built correctly when needed so dependency install does not pollute the system (learned 2026-10-11)\n\n- Kept the classic 80% coverage floor carved out because Q4 chose suite-green until CI exists; that is an explicit team carve-out, not silence. (learned 2026-10-20)\n\n- Kept the prior test-lock table instead of deleting locks for modules this run did not open. A rebuild from only the four opened modules would drop CFA and service-day behaviour the 2026-10-20 scan recorded. (learned 2026-10-25)"
    }
  ],
  "obligations": {
    "strategy": "standard",
    "strategy_volume": [
      "Five to eight tests per component.",
      "Unit tests plus integration tests for key boundaries.",
      "Add E2E, performance, or security tests when requirements demand them."
    ],
    "scope_floor": [
      "Keep the existing test suite green.",
      "This scope adds no extra new-test floor beyond the selected test strategy."
    ],
    "combination_rule": "Apply every selected-strategy obligation and every scope-floor obligation; neither replaces the other, and a targeted scope regression may add the narrowest necessary test type beyond the strategy default."
  },
  "plan_profile": {
    "methodology": "test-after",
    "runner_step": "Verify the existing test runner/configuration and record the exact unit-scoped command.",
    "runner_ready_before_first_test": true,
    "testable_layers": [
      "Data model / database behavior",
      "Repository / data access",
      "Business logic",
      "API / endpoint",
      "Frontend behavior"
    ],
    "steps": [
      "Project structure and production configuration skeleton.",
      "Verify the existing test runner/configuration and record the exact unit-scoped command.",
      "Data model / database behavior - implement.",
      "Data model / database behavior - write and run its tests after implementation.",
      "Repository / data access - implement.",
      "Repository / data access - write and run its tests after implementation.",
      "Business logic - implement.",
      "Business logic - write and run its tests after implementation.",
      "API / endpoint - implement.",
      "API / endpoint - write and run its tests after implementation.",
      "Frontend behavior - implement.",
      "Frontend behavior - write and run its tests after implementation.",
      "Environment/build configuration.",
      "Documentation and traceability."
    ]
  },
  "input_sha256": "sha256:0d914722e20b2ed54beb263c1d5d3953f3da0018d58c0bf251131128581b9f1c",
  "contract_sha256": "sha256:4d5a5b2d249af2dd838dcc7ead80c514ef95ef975e86d1d7474c49d7b04e828c"
}
```

## Story to step

| Story / criterion | Steps |
|---|---|
| US4.1 AC4.1.1 list without network / board; permission CTAs | 5, 6, 7, 8 |
| US4.1 AC4.1.2 distance labels and tie-break | 7, 8, 11, 12 |
| US4.1 AC4.1.3 You're here thresholds | 3, 4, 7, 8 |
| US4.1 AC4.1.4 board header subtitle | 9, 10 |
| US4.1 AC4.1.5 no location on board requests | 9, 10 |
| US4.2 AC4.2.1–AC4.2.5 peek request, line, cancel, failure, no poll | 7, 8, 11, 12 |
| FR4.4 entry paths still open the reshaped board | 9 (header only; navigation already U5) |

## Out of scope

Robolectric / Compose UI tests (U9), changing Home / worker / Explore boards, changing `BoardSession` poll / cache / chips / strip, changing `GetNearbyStations` catalogue query beyond what You're here needs, AWS deploy, and editing `docs/kdd/`. Jira and the Unit pull request wait until this Unit's code has landed; this plan does not commit.
