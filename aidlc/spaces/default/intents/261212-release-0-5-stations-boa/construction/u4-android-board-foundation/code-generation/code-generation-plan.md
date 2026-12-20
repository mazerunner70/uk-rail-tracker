# Code generation plan: U4 `u4-android-board-foundation`

## Summary

- Builds: the Android board foundation — London service-day clock, pure projector and row model, additive `/board` decode, raw `BoardRepository`, and debug `BoardTimingRecorder` — while Home, the worker and Explore stay on the legacy path.
- Touches: `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/` (clock, projector, row models, timing), `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/` (client, DTOs, mapper, repository), `AppContainer.kt`, and new JUnit tests under both modules.
- Tests: about 70 new or extended JUnit 4 cases (clock and keys, projection and empty-state, 14 `android` fixture cases, one `explore` case on unchanged `StationVBoard`, decode and typed failures, repository load gate and calling points, timing allow-list and median, Home/worker characterisation) plus the existing Android suites kept green.

## Glossary

| Term | Meaning |
|---|---|
| Layer | One testable slice in the test-after order the team affirmed: data model, repository, business logic, API, then frontend. |
| Legacy path | `getBoard(crs, toCrs)`, `DepartureRepository`, `StationBoardProjector`, `StationVBoard`. Unchanged. |
| New path | `BoardRepository.board`, `BoardProjector`, `ServiceDayClock`. |
| Fixture driver | Domain tests that read `apps/local-timetable/contract/board/` through the `board.contract.dir` property and assert `expected.android` / `expected.explore`. |
| Unit command | The test command recorded in `unit-test-instructions.md`, run from the workspace root. |

## Ordering and approach

Test-after, one layer at a time (team Testing Posture): data model, then repository types, then business logic (`:domain` first), then the HTTP client, then `:app` wiring. "Green" means the layer's JUnit suite passes. The existing Android suite stays green at every layer. Kotlin `kotlin.code.style=official`. Pure rules live in `:domain`; HTTP, load gate and log sink live in `:app`. No UI file is changed (AC5.3.1). No Compose screen, cache, poll, or AWS deploy.

Sources: U4 `functional-spec.md`, `rules.md`, `entities.md`, NFR `security-design.md` and `logical-components.md`, C3, C4, C6, C8, C9, US5.3, US5.6, and the domain parts of US1.2, US1.4, US3.1 and US3.4. Advisory Functional Design findings R-01 to R-07 and NFR Design leftovers stay as recorded; this plan settles the build choices they named, without rewriting those design files.

**Build settlements (frozen design, implementable reading):**

| Topic | This build |
|---|---|
| Keep / drop | BR3.2 and AC3.1.1 stand: keep a call that has a scheduled or expected time of the active mode. Drop only when both are absent (strict mode). BR4.4 "missing sort time" means both mode times absent. When the public time is absent and a forecast is present, `scheduledHhmm` holds that forecast so the required field stays filled; `expectedHhmm` stays the forecast; display order uses the `scheduledHhmm` service-day key. |
| Empty state | Implement BR5.1 as written: empty `trains` and no `toCrs` → `NoData`; empty `trains` and `toCrs` set → `NoMatch`; rows exist and none upcoming → `NoMoreToday`. Map fixture token `no-data` to `NoData`. |
| `otherModeHasUpcoming` | Implement BR5.1 as written: project the same answer for the other mode. Fixture cases such as `strict-modes-client` still carry extra-mode rows. Live C1 answers are mode-filtered; a second request is U5/U7 if they need it. |
| Load-gate failure | Catch `TimetableLoadGate` throws. 503 reasons map to Missing / Deleted / Locked / OlderSchema; 401/403 → SignInRequired; timeout → Timeout; other transport → Network; other load failure → ServerError. Never a blank success and never a throw across the C6 seam. |
| Calling points | `callingPoints(serviceGuid, runDate)` sends C3 `guid` and `runDate`. Blank guid → `BadRequest`, no network. 404 → `NotFound`. Stops carry C3 `crs`, `publicArr`, `publicDep`, `forecastArr`, `forecastDep`, `platform`, `platformSuppressed`. Exactly one of Success, NotFound, Failure. |
| Debug flag | `AppContainer` binds `BoardTimingRecorder(enabled = BuildConfig.DEBUG, sink)`. Domain tests inject the flag and do not read `BuildConfig`. |
| Display order | CRS then platform then row key (D-U4-1). Catalogue names stay U5. |
| Fixture JSON in `:domain` | Add `testImplementation("org.json:json:20261213")` on `:domain` only (already used by `:app` tests). Runtime dependencies stay unchanged (NFR7.4). |

## C4 `android` and `explore` cases

Every current case whose scope names `android` is asserted (BR8.1; U4 skips none):

`midnight-order-client`, `past-cancelled-row-client`, `service-day-0330-client`, `no-platform-client`, `equal-time-tie-break-client`, `early-forecast-null-time-client`, `delayed-0355-at-0400-client`, `delayed-train-paging-client`, `strict-modes-client`, `strict-modes-arrivals-client`, `next-60-min-2350-client`, `clock-change-spring-client`, `clock-change-autumn-client`, `known-station-no-calls-client`.

Compare projected `key`, `scheduledHhmm`, `expectedHhmm`, `effectiveKey`, `cancelled`, `upcoming` and `section` with `expected.android`. Clock-change cases keep the D15 note. The one `explore` case `midnight-order-client` is asserted against unchanged `StationVBoard`.

## Steps

### Project structure and production configuration

- [x] **Step 1: Skeleton.** Add no new package, lockfile, Docker, Compose or CI file. New sources live under the existing `:domain` and `:app` trees. Implements NFR6.1, NFR6.5, NFR7.4.
- [x] **Step 2: Test runner readiness.** Run `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` and record that it is green before any change; record the exact Unit command in `unit-test-instructions.md`. Implements NFR6.7, NFR6.9.

### Layer 1: data model (`:domain`)

- [x] **Step 3: Answer, train and C6 types.** In `BoardModels.kt` (and sibling files under `domain/.../model` as needed) add additive defaults on `BoardAnswer` (`serviceDate`, `cutover`, `hasMoreBefore`, `hasMoreAfter`, `earlierCount`, `appliedLimit`, `ceilingCut`) and on `BoardTrain` (`trainUid` required with empty default, `runDate`, `callIndex`, `nextCalls`). Add `NextCall`, `BoardRequest`, `BoardMode`, `BoardFailure`, `BoardResult`, `CallingPointsView`, `CallingPointsResult`, `BoardRowModel`, `BoardProjection`, `RowStatus` (including `Scheduled`), `EmptyState`. Existing fields keep today's meaning (D-U4-4). Implements BR2.1, NFR6.3, NFR5.2, C6, C9.
- [x] **Step 4: Data model tests.** New `domain/src/test/kotlin/.../model/BoardModelsDefaultsTest.kt`: missing additive fields take BR2.1 defaults; null and absent `serviceGuid` are the same; store names `trainUid`, `runDate`, `callIndex` stay. Run `:domain:test`. Verifies BR2.1, NFR5.2.

### Layer 2: repository types and characterisation seams

- [x] **Step 5: C6 repository interface.** Add `BoardRepository` in `:app` next to the existing repository interfaces (ADR-020): `board(request): BoardResult` and `callingPoints(serviceGuid, runDate): CallingPointsResult`. Do not change `DepartureRepository`. Implements BR6.1, BR6.2, C6.
- [x] **Step 6: Repository-type tests.** Compile-time and small unit checks that `BoardResult` holds exactly one of answer or kind, and `CallingPointsResult` holds exactly one of view, notFound, or kind. Run `:app:testDebugUnitTest`. Verifies C6.

### Layer 3: business logic (`:domain`)

- [x] **Step 7: Timing recorder first.** Add `BoardTimingSink`, `BoardTimingRecorder` (`enabled`, sink, `lastLoadMs`, `median` lower-middle). Lines match the NFR7.1 allow-list. Disabled: zero sink calls. Implements US5.6, BR7.1 to BR7.3, NFR1.1, NFR7.1, NFR8.1.
- [x] **Step 8: Timing tests.** New `BoardTimingRecorderTest`: three names, warm/cold, disabled writes nothing, allow-list drop, no `lat`/`lon` text, median odd/even/single. Run `:domain:test`. Verifies AC5.6.1 to AC5.6.4.
- [x] **Step 9: Service-day clock.** Add `ServiceDayClock` implementation with injected `Europe/London` now. `serviceDate`, `serviceDayKey`, `windowKey`, `effectiveKey`, `nowKey`. Leave existing `LondonClock` helpers unchanged. Implements BR1.1 to BR1.7, NFR6.2, C8.
- [x] **Step 10: Clock tests.** New `ServiceDayClockTest`: cutover 0400 and another cutover, key wrap before cutover, window end 1440, delay wrap, upcoming at equality, delayed 03:55 at 03:58. Repeat every case with JVM default zone `America/New_York`. Run `:domain:test`. Verifies AC5.3.2, AC5.3.4, AC3.4.5 to AC3.4.8.
- [x] **Step 11: Projector.** Add pure `BoardProjector.project(answer, mode, nowKey)`: strict mode, delay, status, platform dash, calling hint (at most 3 CRS), cancelled kept, no silent drop of a blank place, row key `identity:callIndex`, display order, upcoming/earlier, empty-state, paging fields copied. Does not window or limit. Implements BR3.x, BR4.x, BR5.1, NFR1.2, NFR9.1, NFR10.1.
- [x] **Step 12: Projector and fixture tests.** New `BoardProjectorTest` for delay wrap, Scheduled vs OnTime, platform dash, cancelled past row, blank dest CRS kept, empty-state classes, `otherModeHasUpcoming`. New `AndroidBoardFixtureTest` asserts every `android` case and the `explore` case. Run `:domain:test`. Verifies AC5.3.1, AC1.2.2 to AC1.2.4, AC1.2.6, AC1.2.7, AC1.2.9, AC1.4.5, AC3.1.1, AC3.1.2, AC3.1.6, BR8.1.

### Layer 4: API / endpoint (`:app` client)

- [x] **Step 13: Decode and requests.** Extend `BoardAnswerDto` / `BoardTrainDto` and the mapper with additive fields and defaults. Set board `Json` to `ignoreUnknownKeys = true` (already true). Add `getBoard(request: BoardRequest)` sending `crs`, `mode`, and optional `toCrs`, `after`, `before`, `limit`. Leave `getBoard(crs, toCrs)` unchanged. Add optional `runDate` on `getService`. Map HTTP outcomes to `BoardFailure` (BR2.3). Keep 15 s / 30 s and no retry. Compare the 503 reason list with C4 `reasons.json`. Implements BR2.1 to BR2.3, NFR4.1 to NFR4.3, NFR6.3, NFR6.4, NFR7.2, NFR7.3.
- [x] **Step 14: Client tests.** Extend `LocalTimetableApiClientTest` with MockWebServer: new URL parameters; legacy URL still `crs`/`toCrs` only; golden additive decode; older body without additives; extra unknown key; truncated body → Decode; four 503 reasons; 400, 401/403, timeout, transport, 500; `/service` with `runDate`; 404 stays mappable. Request query strings carry no location. Run `:app:testDebugUnitTest`. Verifies AC5.3.1, NFR7.2, NFR7.3, NFR4.1.

### Layer 5: repository implementation and legacy characterisation

- [x] **Step 15: BoardRepositoryImpl and wiring.** Implement `BoardRepositoryImpl`: load gate, then client, then typed result, no cache, no Room. Map load-gate failures as the settlement table. Blank guid refused. `AppContainer` constructs the repository, the clock, and `BoardTimingRecorder(BuildConfig.DEBUG, Android log sink)`. Home and the worker keep `DepartureRepositoryImpl`. Implements BR6.1, BR6.2, NFR3.1, NFR5.1, NFR7.5, NFR7.6, NFR8.1.
- [x] **Step 16: Repository and characterisation tests.** New `BoardRepositoryImplTest`: success returns raw answer; each failure kind is data; load-gate failure is typed; blank guid is `BadRequest` with no request; calling points send `runDate`; cancelled path is a caller duty plus repository blank check. Characterisation: `DepartureRepositoryImpl` and `StationBoardProjector` still project today's Home board from a legacy answer; `getBoard(crs, toCrs)` is unchanged. Diff review: no UI file, no `schedule_poc`, no SQLite open. Run `:app:testDebugUnitTest`. Verifies AC5.3.3, NFR4.2, NFR6.7.

### Frontend behaviour

Omitted. This Unit changes no screen. U5 owns StationBoardScreen.

### Environment, documentation and traceability

- [x] **Step 17: Gradle test JSON.** Add `:domain` `testImplementation("org.json:json:20261213")` so fixture tests can parse case files. No runtime dependency. Existing Android CI workflow already runs `:domain:test` and `:app:testDebugUnitTest` on android and contract paths. Implements NFR6.6, NFR7.4.
- [x] **Step 18: Existing Android suite.** After the layers, `:domain:test` and `:app:testDebugUnitTest` stay green (NFR6.9).
- [x] **Step 19: Documentation and traceability.** After the build, write `code-summary.md`, `source-manifest.json` and `traceability.json` for this Unit. NFR1 warm median is recorded in U6; this Unit only lands the recorder.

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
| US5.6 AC5.6.1 to AC5.6.4 timings, allow-list, median, debug flag | 7, 8, 15 |
| US5.3 AC5.3.1 domain assertions; no UI file changed | 3, 4, 11, 12 |
| US5.3 AC5.3.2 `serviceDayKey` pure; fixture; D15 | 9, 10, 12 |
| US5.3 AC5.3.3 raw-board call; Home and worker characterisation; no silent drops | 5, 11, 15, 16 |
| US5.3 AC5.3.4 injected London clock; other JVM default zone | 9, 10 |
| US1.2 domain: times apart, delay wrap, platform dash, cancelled kept, row key, CRS order | 11, 12 |
| US1.4 domain: empty-state class, upcoming at now | 11, 12 |
| US3.1 domain: strict modes, Arrivals times | 11, 12 |
| US3.4 domain: cutover, service-day keys, earlier partition | 9, 10, 11, 12 |
| NFR4 / NFR6 / NFR7 decode, timeouts, no new runtime dependency | 13, 14, 17 |

## Out of scope

Station board UI, last-good paint, saved copy, 15-second poll, mode switch and filters (U5 to U7), Nearby peek, Compose UI tests (U9), changing `StationVBoard` or `StationBoardProjector`, AWS deploy, and changing `docs/kdd/`. Jira and the Unit pull request wait until this Unit's code has landed; this plan does not commit.
