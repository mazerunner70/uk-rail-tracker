# Code generation plan: U2 `u2-server-board`

## Summary

- Builds: the server side of the service-day station board (`/board` service-day mode and legacy mode, `/service` with `runDate`), the public-call filter, run-date-aware live values, and the board benchmark.
- Touches: `apps/local-timetable/server/src/` (new `board/` folder; `cif.ts`, `sqliteSchema.ts`, `overlayWriter.ts`, `trainViews.ts`, `httpServer.ts`, `main.ts`), `server/test/board/`, `server/package.json`, `.env.example`.
- Tests: about 75 new `node:test` cases (unit, one fixture driver covering every server-scope case and golden in the U1 contract, HTTP integration, hostile input, log silence) plus the existing suite kept green.

## Glossary

| Term | Meaning |
|---|---|
| Layer | One testable slice in the test-after order the team affirmed: data model, data access, business logic, API. Each is implemented, then its tests are written and run, before the next. |
| Fixture driver | `test/board/fixtureDriver.test.ts`: reads `apps/local-timetable/contract/board/` through U1's `loadBoardFixture` and asserts every case and golden whose scope includes `server`. |
| Classifier | The pure public-call classifier (BR1.1 to BR1.5), shared by the CIF loader and by the read. |
| `S1` to `S4` | The four board statements of the NFR design: day records, stops of candidate schedules, live columns of returned rows, recorded updates of returned rows. |
| Unit command | The test command recorded in `unit-test-instructions.md`, run from the workspace root. |

## Ordering and approach

Test-after, one layer at a time (team Testing Posture): the server's data model, then data access, then business logic, then the API, each followed by its tests. "Green" means the layer's tests pass and `pnpm typecheck` passes (`tsx` does not type-check). The existing suites (`mca-load`, `timetable-query`, `kafka-overlay`) stay green at every layer; changing a test that exists today is a step of its own and says why.

Source rules: TypeScript strict, NodeNext, `.js` import suffixes, `import type`, `type` aliases, named exports only, no `interface`, `enum`, default export or `any`; pure functions with I/O at the edges; the reader stays read-only (NFR6.1 to NFR6.3, NFR5.2). No new dependency (lockfile unchanged).

Requirement sources: rules `BRx.y` and entities in `functional-design/`, NFRs in `nfr-requirements/` and `nfr-design/`, acceptance criteria `AC` from the Unit's stories (US5.1, US5.2, US5.8 and the server parts of US1.2, US3.1, US3.4, US3.8). The fixture driver is the agreement between this Unit and U1's contract (KDD-008).

## Steps

### Project structure and production configuration

- [x] **Step 1: Skeleton and configuration.** Create `apps/local-timetable/server/src/board/` (new modules arrive in later steps) and `apps/local-timetable/server/test/board/`. Add to `apps/local-timetable/server/package.json`: the folder `test/board/*.test.ts` in `test`, a new `test:board` script, and a `bench:board` script for the benchmark helper (NFR6.4, NFR8.5). Add a commented `BOARD_CUTOVER=0400` line with one sentence to `/.env.example`; `compose.yaml`, the Dockerfile and `run-server.sh` stay as they are (infrastructure design). Implements NFR6.3, NFR6.4, NFR3.3 (configuration), infrastructure-specification.md change list.
- [x] **Step 2: Test runner readiness.** Run `pnpm --dir apps/local-timetable/server typecheck` and the existing `pnpm --dir apps/local-timetable/server test` and record that both are green before any change; record the exact Unit command in `unit-test-instructions.md`. Implements NFR6.7.

### Layer 1: data model and the loader

- [x] **Step 3: Public-call classifier (pure).** New `server/src/board/publicCall.ts`: `classifyPublicCall(arr, dep, role)` returns the public arrival and departure (or null) and whether the stop is a pass, for origin, destination and intermediate roles (Rule A, Rule B, "0000" kept at origin and destination, the 2358 and 2359 exception). Exports `PublicCallView` and `PublicStop` types per `entities.md`. Implements BR1.1, BR1.2, BR1.3, BR1.5, BR1.7; AC5.1.1 to AC5.1.5.
- [x] **Step 4: Loader and schema.** In `cif.ts` stop using the working time when a raw public time is "0000" (a blank column still falls back, D-U2-6) and store cleaned times through the classifier; a stop with no public time keeps the activity "pass". In `sqliteSchema.ts` add the two nullable text columns `calling_points.live_run_date` and `applied_updates.update_run_date` (YYMMDD, BR5.1, BR5.3) and the index `idx_applied_updates_guid_run` on `applied_updates(service_guid, update_run_date)` (NFR1.3, performance-design.md); a new load creates the file with no live values (BR5.8). `sqliteReplacer.ts` needs no change beyond what the schema constant gives it; the step checks that. Implements BR1.4, BR1.6, BR5.8, NFR4.2; AC5.1.1 to AC5.1.5.
- [x] **Step 5: Run-date columns on an existing file.** New `server/src/board/runDateColumns.ts`: `detectColumns(db)` (read-only, used by the reader) and `ensureRunDateColumns(db)` (used by the writer when it opens the file: `ALTER TABLE ... ADD COLUMN` when missing and `CREATE INDEX IF NOT EXISTS`). Implements NFR3.5, NFR3.7, NFR5.4.
- [x] **Step 6: Data model tests.** `test/board/publicCall.test.ts` (table test over Rule A, Rule B, origin, destination, 2358 and 2359, one-field "0000", and a property check that the classifier never returns a time the input lacked); `test/board/loaderPublicCalls.test.ts` (a synthetic CIF with intermediate stops, one with raw "0000", one blank column, checks stored times and the pass activity; a database loaded by the old code still opens); `test/board/runDateColumns.test.ts` (a file without the columns: `detectColumns` is false and the reader file is unchanged; `ensureRunDateColumns` adds them and the index twice with no error). Run the layer's tests and `typecheck`. Verifies BR1.1 to BR1.5, BR1.7, BR5.8, NFR3.5, NFR3.7, NFR4.2.

### Layer 2: repository and data access

- [x] **Step 7: Board statements and reader support.** New `server/src/board/statements.ts` holding S1 to S4 as constant SQL text (no text built from input, NFR7.1), each taking bound parameters only, run inside one read transaction through a `readBoardData` edge function that returns plain row objects. Reader (`sqliteReader.ts`) gains a `hasRunDateColumns` flag from `detectColumns`; `REQUIRED_COLUMNS` is not extended, so an old file stays readable (NFR3.5). Implements BR4.13, NFR1.3, NFR10.6, NFR7.1.
- [x] **Step 8: Known stations.** New `server/src/board/knownStations.ts`: `KnownStationRegistry` holds the geo set and the timetable set per generation (`feed_meta` `load_day`, `hd_sequence`, `loaded_at`), reading the distinct codes with a public call when the generation changes. Implements BR2.8, BR4.13, NFR1.4, NFR3.4.
- [x] **Step 9: Data access tests.** `test/board/statements.test.ts` (S1 to S4 against a small synthetic SQLite file: results, parameter binding with hostile text, statement count of one board request is at most four plus the generation lookup, and an old-schema file returns scheduled values only); `test/board/knownStations.test.ts` (set per generation, rebuild on a new generation, the geo-or-timetable rule). Run the layer's tests and `typecheck`. Verifies BR4.13, BR2.8, NFR1.3, NFR1.4, NFR7.1.

### Layer 3: business logic

- [x] **Step 10: Service day (pure).** New `server/src/board/serviceDay.ts`: `parseCutover(raw, warn)`, `serviceDateOf`, `serviceDayKey`, `windowKeys`, `physicalTime` (run date plus one day per backward step), `inServiceDay`, `delayAtCall` (max(0, expected − scheduled), short way round midnight, zero for a cancelled call or no date-checked forecast), `effectiveKey`. Implements BR3.1 to BR3.6, BR3.8, BR4.2, BR4.3; AC5.2.1 to AC5.2.4.
- [x] **Step 11: Live overlay (pure).** New `server/src/board/liveOverlay.ts`: the run-date check of a call's stored live values (BR5.4), the date-checked platform, length, forecasts and tags (BR5.5), and the service-wide delay and status including deactivation read from recorded updates (BR5.6). Implements BR5.4 to BR5.6; AC5.8.1 to AC5.8.3.
- [x] **Step 12: Board pipeline (pure).** New `server/src/board/boardPipeline.ts`: calls, `callIndex`, strict modes, the calling-order filter for `toCrs`, effective key, window, order (effective key, scheduled key, `destCrs`, platform with null last, `serviceGuid` else `trainUid`, `callIndex`), the limit with the 200 ceiling (`appliedLimit`, `ceilingCut`), `earlierCount`, `hasMoreBefore`, `hasMoreAfter`, `nextCalls`, cancelled rows with `serviceGuid` null, and the row builder. Implements BR4.1, BR4.4 to BR4.12, BR4.14, BR4.15, BR3.7; AC1.2.7, AC3.1.1, AC3.4.2, AC3.4.5 to AC3.4.8, AC3.8.2, AC5.1.x, AC5.2.1 to AC5.2.4, AC5.8.1 to AC5.8.3.
- [x] **Step 13: Validators (pure).** New `server/src/board/validators.ts`: `validateBoardParams` (first value of a repeated parameter, mode choice, `crs`, `toCrs` shape and not equal to `crs`, `mode`, `after` and `before` as HH:MM or HHMM, `after` not later than `before` on the effective key, `limit` integer from 1), `validateServiceParams` (`guid` required, `runDate` six digits), and `toErrorBody`. Implements BR2.1 to BR2.6, BR7.1, NFR7.2 to NFR7.5.
- [x] **Step 14: Business logic tests.** `test/board/serviceDay.test.ts`, `test/board/liveOverlay.test.ts`, `test/board/boardPipeline.test.ts`, `test/board/validators.test.ts`: table tests for each rule, edge cases of the functional spec (midnight, the cutover boundary, a clock change, a delayed train past `before`, a loop calling twice, equal-time tie-break, ceiling cut), and a hostile-input list for the validators (NFR7). Run the layer's tests and `typecheck`. Verifies BR1.1 to BR1.3, BR2.2 to BR2.6, BR3.1 to BR3.8, BR4.1 to BR4.12, BR4.14, BR4.15, BR5.4 to BR5.6, BR7.1, NFR7.2 to NFR7.5, NFR3.3, NFR8.1.

### Layer 4: API and the writer

- [x] **Step 15: Writer.** In `overlayWriter.ts` compute the update's run date (`ssd`, else the first eight digits of `rid`, BR5.1) and write it to `live_run_date` and `update_run_date`; a different run date replaces the stored live values instead of merging (BR5.2); deactivation is read from recorded updates and `journeys.status` is left as today (BR5.3); `openOverlayWriter` calls `ensureRunDateColumns` once on open. Implements BR5.1 to BR5.3, NFR3.6, NFR3.7, NFR5.4, NFR7.8; AC5.8.1 to AC5.8.3.
- [x] **Step 16: Board answers and `/service`.** Rewrite the service-day path of `trainViews.ts` to call `readBoardData` and the pipeline; keep the legacy path (one row per service by calendar date, `serviceDate`, `cutover` and `runDate` added, no ceiling) as BR6.1 to BR6.3 say; give `/service` the optional `runDate` (live values, updates and tags filtered by run date, public calls only) as BR7.2 to BR7.4 say; both use `PublicCallView`. Implements BR4.4, BR6.1 to BR6.4, BR7.2 to BR7.4, BR8.2, NFR4.4, NFR4.5.
- [x] **Step 17: Routes and start-up.** In `httpServer.ts` apply the check order (validate 400, open 503 with the shared reason list, known-station 400, query), the fixed error bodies, GET only, and the `/service` parameters; in `main.ts` read `BOARD_CUTOVER` once and pass it and `console.warn` to `parseCutover`; the board and `/service` handlers log nothing. The `/pair` and `/network` routes are not changed (D-U2-1). Implements BR2.1, BR2.7, BR2.9, BR2.10, BR7.1, NFR3.1, NFR3.2, NFR3.3, NFR7.1, NFR8.1, NFR8.2; AC5.1.1 to AC5.1.5.
- [x] **Step 18: API tests.** `test/board/fixtureDriver.test.ts` (every server-scope case and golden of `contract/board/`, including `reasons.json`; one test per case, built from the loader's result; BR8.1); `test/board/httpBoard.test.ts` (parameter validation order, 503 per reason, GET only, legacy answer unchanged against a saved characterisation of today's shape, `/service` with and without `runDate`); `test/board/hostileInput.test.ts` (long, encoded and repeated parameters never reach the SQL text and never give a 500); `test/board/logSilence.test.ts` (the board and `/service` handlers write nothing to `console`, even on error); extend `test/kafka-overlay/overlayWriter.test.ts` with run-date write, replace-not-merge and `ensureRunDateColumns`. Run the layer's tests and `typecheck`. Verifies BR2.x, BR4.x, BR5.1 to BR5.3, BR6.x, BR7.x, NFR3.1, NFR3.2, NFR3.6, NFR4.4, NFR4.5, NFR7.x, NFR8.2, NFR5.2 (a request never changes the file), and every AC listed above.

### Benchmark, documentation and completion

- [x] **Step 19: Benchmark helper.** New `server/test/board/benchmark.ts` (test-only, not in `pnpm test`): builds a synthetic timetable with a 613-call station, times the board over repeated requests in the Unit's modes, counts statements, and prints the Markdown table of NFR8.5 (statement, station, median, 95th percentile, statements run, date, database size). Implements NFR1.1 to NFR1.3, NFR8.5, NFR10.1 to NFR10.3.
- [x] **Step 20: Full verification and summary files.** Run the Unit command, the full `pnpm test`, `pnpm typecheck`, `pnpm build` and the benchmark helper; record coverage of `src/board/` with `--experimental-test-coverage`; write `code-summary.md`, `source-manifest.json` and `traceability.json` (Step 5 of the stage). A figure that misses NFR1.1 or NFR1.2 is surfaced, never loosened; the optional candidate memo of the performance design is built only then.

## Test plan by component

| Component | Tests (about) | File |
|---|---|---|
| Public-call classifier | 8 | `publicCall.test.ts` |
| CIF loader (public times) | 5 | `loaderPublicCalls.test.ts` |
| Run-date columns | 4 | `runDateColumns.test.ts` |
| Statements and reader | 6 | `statements.test.ts` |
| Known stations | 5 | `knownStations.test.ts` |
| Service day | 8 | `serviceDay.test.ts` |
| Live overlay | 6 | `liveOverlay.test.ts` |
| Board pipeline | 8 | `boardPipeline.test.ts` |
| Validators | 8 | `validators.test.ts` |
| Overlay writer additions | 4 | `test/kafka-overlay/overlayWriter.test.ts` |
| HTTP answers | 6 | `httpBoard.test.ts` |
| Hostile input and log silence | 4 | `hostileInput.test.ts`, `logSilence.test.ts` |
| Fixture driver | one per server-scope case and golden (about 45) | `fixtureDriver.test.ts` |

## Notes for the person approving

- **Coverage floor.** The NFR requirements (NFR6.6) ask for 80 percent line coverage on the new board modules; the project's own Testing Posture records a carve-out with no coverage gate and no coverage tool. This plan reports the figure by hand with Node's built-in coverage (no new tool, no CI gate) and states it in `code-summary.md`; it does not set a failing threshold. Say if you want a different treatment.
- **Out of scope here.** The Android and web screens (U3 to U7), the hand-mirrored 503 reason lists in the apps, and Jira updates. This Unit hands those over in its traceability file.
- **Not run here.** The benchmark helper runs on a synthetic timetable on this machine; the figure is a guide for NFR1 and is repeated on the reference timetable before release (outside this stage).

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
