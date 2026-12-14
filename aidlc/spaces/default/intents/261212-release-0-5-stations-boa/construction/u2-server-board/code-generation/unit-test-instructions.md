# Unit test instructions: U2 `u2-server-board`

How to run this Unit's tests. Every command runs as written from the workspace root (`/home/william/code/personal/2025/uk-rail-tracker`).

## Glossary

| Term | Meaning |
|---|---|
| Board tests | The new tests under `apps/local-timetable/server/test/board/`. |
| Fixture driver | `test/board/fixtureDriver.test.ts`, which asserts every server-scope case and golden of U1's board contract. |
| Synthetic timetable | A small SQLite file the tests build in a temporary folder; no test opens the production MCA or the production station catalogue. |

## Framework and setup

| Item | Value |
|---|---|
| Runner | `node:test` through `tsx` (`node --import tsx --test`), as the server already uses. |
| Type check | `tsc --noEmit`; `tsx` does not type-check, so a layer is green only when its tests and the type check both pass. |
| New dependency | None; the lockfile must not change. |
| Environment | `METRO_LAYOUT_ENGINE=geo`, set by the scripts, so no Python is needed. |
| Scripts added by Step 1 | `test:board` (the board tests) and `bench:board` (the benchmark helper). `test` also lists `test/board/*.test.ts`. |

## Commands

| Purpose | Command |
|---|---|
| Runnable now (before Step 1): the existing suite of the touched areas | `pnpm --dir apps/local-timetable/server test` |
| This Unit's board tests | `pnpm --dir apps/local-timetable/server test:board` |
| Overlay writer tests, including the run-date additions | `pnpm --dir apps/local-timetable/server exec env METRO_LAYOUT_ENGINE=geo node --import tsx --test test/kafka-overlay/overlayWriter.test.ts` |
| Loader and schema tests (existing, kept green) | `pnpm --dir apps/local-timetable/server test:mca-load` |
| Legacy board and `/service` characterisation (existing, kept green) | `pnpm --dir apps/local-timetable/server test:timetable-query` |
| Type check | `pnpm --dir apps/local-timetable/server typecheck` |
| Coverage report for the new modules (read the `src/board/` rows; a report, not a gate) | `pnpm --dir apps/local-timetable/server exec env METRO_LAYOUT_ENGINE=geo node --import tsx --test --experimental-test-coverage test/board/*.test.ts` |
| Benchmark helper (not part of `test`) | `pnpm --dir apps/local-timetable/server bench:board` |

## What the tests cover

| Test file | Component | Cases |
|---|---|---|
| `publicCall.test.ts` | Public-call classifier: Rule A, Rule B, origin and destination keep "0000", the 2358 and 2359 exception, the never-invent-a-time check | about 8 |
| `loaderPublicCalls.test.ts` | CIF loader: raw "0000" kept off the working-time fallback, blank column still falls back, pass activity | about 5 |
| `runDateColumns.test.ts` | `detectColumns` and `ensureRunDateColumns` on an old and a new file | about 4 |
| `statements.test.ts` | S1 to S4 on a synthetic file; bound parameters only; at most four statements; old file returns scheduled values | about 6 |
| `knownStations.test.ts` | Geo set, timetable set per generation, rebuild on a new generation | about 5 |
| `serviceDay.test.ts` | `parseCutover` (invalid, empty, unset, with the warning count), service date, keys, window, physical time, delay, effective key, midnight and clock-change days | about 8 |
| `liveOverlay.test.ts` | Run-date check, date-checked values, deactivation per run date, service-wide delay | about 6 |
| `boardPipeline.test.ts` | Strict modes, calling-order filter, order and tie-break, limit and ceiling, paging counts, `nextCalls`, cancelled rows, a loop calling twice | about 8 |
| `validators.test.ts` | Every 400 of the contract, repeated and hostile parameters | about 8 |
| `httpBoard.test.ts` | Check order, 503 reasons, GET only, legacy answer unchanged, `/service` with and without `runDate` | about 6 |
| `hostileInput.test.ts`, `logSilence.test.ts` | No 500 and no SQL text from input; no log output from the handlers | about 4 |
| `fixtureDriver.test.ts` | Every server-scope case and golden of `apps/local-timetable/contract/board/` | one per case, about 45 |
| `test/kafka-overlay/overlayWriter.test.ts` (extended) | Run-date write, replace not merge, deactivation per run date | about 4 |

## Expected coverage targets

| Target | Value | Where it is judged |
|---|---|---|
| Every server-scope case and golden of the shared fixture passes | all | This Unit's `test:board`. |
| Existing suites (`mca-load`, `timetable-query`, `kafka-overlay`) | green and unchanged except the named additions | This Unit's commands above. |
| Line coverage of `server/src/board/` (NFR6.6) | 80 percent as a reported figure | Reported by the coverage command and recorded in `code-summary.md`. The project's Testing Posture carves out any coverage gate, so no threshold is set and nothing fails on the figure. Build and Test checks it on the full suite. |
| Performance (NFR1.1, NFR1.2) | median 60 ms and 95th percentile 150 ms for the busiest station (613 calls); 95th percentile 30 ms for a typical station | The benchmark helper's table, recorded in the Build and Test report. A miss is surfaced, never loosened. |

## Mocking and stubbing

| Rule | Detail |
|---|---|
| Database | A real SQLite file (better-sqlite3) in a temporary folder, built from the production `SCHEMA_SQL`; no mock of the database. |
| Clock | The pure modules take the clock as a value (`calendarDate`, `nowHhmm`); the HTTP tests inject a fixed clock. No fake timers. |
| Logging | `console.log`, `console.warn` and `console.error` are replaced by recorders in the log-silence and cutover tests and always restored. |
| Reader | Opened read-only by the code under test; a test checks the file's bytes are unchanged after a request (NFR5.2). |
| Kafka | Never used; the writer tests call `applyUpdate` style functions with prepared messages as the existing tests do. |

## Test data management

| Data | Source |
|---|---|
| Board contract cases and goldens | `apps/local-timetable/contract/board/`, read through U1's `loadBoardFixture`; not copied into the server. |
| Public-call and loader cases | Small synthetic `.mca` or CIF text built inside each test file, or the existing `test/fixtures/valid-lm.mca`. |
| Station sets | The `StationSets` of each fixture case; never `stations.xml` or the 54.7 MB catalogue. |
| Benchmark timetable | Generated by the helper, with a 613-call station; deleted after the run. |
