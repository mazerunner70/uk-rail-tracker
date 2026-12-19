# Code generation plan: U3 `u3-web-board`

## Summary

- Builds: the web LED board keeps a future cancelled row, hides a past cancelled one, and stays on the legacy `/board` request.
- Touches: `apps/local-timetable/fe/src/stationBoard.ts`, `apps/local-timetable/fe/src/types.ts`, and new or extended tests under `apps/local-timetable/fe/test/`.
- Tests: about 35 new or extended `node:test` cases (cancelled-row projection, C2 compatibility, legacy URL, shared `web` fixture cases, `stopTime.ts` byte copy, `/service` characterisation) plus the existing `fe` suite kept green.

## Glossary

| Term | Meaning |
|---|---|
| Layer | One testable slice in the test-after order the team affirmed: data model, business logic, API, frontend. Repository and database layers are absent on this Unit. |
| LED projection | Today's `projectStationBoard`: scheduled clock, `isUpcomingHhmm` ±12 hours, order from now, slice to `BOARD_ROW_LIMIT` (4). |
| Fixture mapping | How each C4 case whose scope names `web` is asserted against that live LED projection. Field-for-field `expected.web` is asserted only where it matches the LED. |
| C2 additives | Optional `serviceDate`, `cutover` and per-row `runDate` on the legacy `/board` answer. |
| Unit command | The test command recorded in `unit-test-instructions.md`, run from the workspace root. |

## Ordering and approach

Test-after, one layer at a time (team Testing Posture): data model, then business logic, then the board request edge, then frontend characterisation, each followed by its tests. "Green" means the layer's tests pass and `pnpm --dir apps/local-timetable/fe typecheck` passes (`tsx` does not type-check). The existing `fe` suite stays green at every layer; changing a test that exists today is a step of its own and says why.

There is no `functional-spec` (functional design was skipped). Behavioural sources are C2, C3, C4, D12, D20, US5.4, the web part of US1.2 (AC1.2.7), `unit-of-work.md`, `requirements.md` FR7, and the U3 NFR requirements and NFR design. Advisory NFR Design findings R-01 to R-07 stay as recorded; this plan settles the build choices they named, without rewriting those design files.

Source rules: TypeScript strict as the web app already uses, ESM, named exports, `import type`, no new `any`. Pure projection receives London now and mode as arguments and does not read the clock itself. WebScreen (`controller.ts`, `dom.ts`, `main.ts`) stays unchanged (D20, NFR10.1). No new dependency (lockfile unchanged). `stopTime.ts` stays a byte copy of the server file.

Live screen stays on legacy `/board` and today's upcoming rule. A delayed train whose scheduled time has passed is hidden even when the fixture marks it upcoming on effective time. Service-day windowing, destination/platform tie-break, and listing earlier rows stay Android concerns.

## C4 `web` cases (Fixture mapping)

| Case | How U3 treats it |
|---|---|
| `midnight-order-client` | Assert live LED output against `expected.web`: three upcoming rows in that display order; `boardTime` equals the scheduled times on this case. |
| `past-cancelled-row-client` | Assert LED: hide the past cancelled 08:30 row, show the on-time 09:30 row and the future cancelled 09:40 row. Do not assert `expected.web` field-for-field: the fixture lists the past cancelled row with `upcoming: false`; the LED hides it (D12, AC1.2.7, AC5.4.1). |
| `service-day-0330-client` | Assert LED painted rows are 03:40 then 03:55. Skip listing 23:10 and 01:00: the fixture expected list includes earlier rows; the LED shows upcoming only. |
| `no-platform-client` | Assert all three 11:00 rows stay upcoming and a missing platform is kept. Skip `expected.web` display order (platform tie-break). |
| `equal-time-tie-break-client` | Assert all four 10:00 rows stay upcoming. Skip `expected.web` display order (destination then platform). |
| `early-forecast-null-time-client` | Skip `expected.web`: it orders and labels on `boardTime` 23:58; the LED uses scheduled 00:05. |
| `delayed-0355-at-0400-client` | Skip `expected.web`: at 03:58 the LED hides scheduled 03:55; the fixture expects upcoming on `boardTime` 04:05. |
| `delayed-train-paging-client` | Skip `expected.web`: the LED hides scheduled 18:30 at 18:45; the fixture expects that delayed row upcoming on `boardTime` 18:50. The web request also sends none of the case's `after` / `before` parameters. |

Goldens: decode `board-legacy-200.json` (C2 additives) and project it; decode an older answer that omits those additives (AC5.4.3). `/service` 200 with a public-call-only `stops` list stays readable. 400/404/503 goldens stay on the existing client tests.

## Steps

### Project structure and production configuration

- [x] **Step 1: Skeleton.** Add no new package, lockfile change, Docker, Compose or CI file. New tests live as top-level files under `apps/local-timetable/fe/test/` because `pnpm test` runs `test/*.test.ts`. Implements NFR6.3, NFR6.6, NFR6.9, NFR7.4.
- [x] **Step 2: Test runner readiness.** Run `pnpm --dir apps/local-timetable/fe typecheck` and `pnpm --dir apps/local-timetable/fe test` and record that both are green before any change; record the exact Unit command in `unit-test-instructions.md`. Implements NFR6.7, NFR4.2.

### Layer 1: data model

- [x] **Step 3: Board JSON types.** In `apps/local-timetable/fe/src/types.ts` add optional `serviceDate` and `cutover` on `BoardAnswer`, and optional `runDate` and `trainUid` on `BoardTrain` if `trainUid` is not already present. Runtime decode stays `JSON.parse` plus the existing cast; unknown keys already survive. `ServiceDetail` stays as today. Implements NFR7.1, NFR4.4, C2.
- [x] **Step 4: Data model tests.** New `test/boardCompatibility.test.ts`: the C2 golden `board-legacy-200.json` body casts to `BoardAnswer` and projects; an older body without additives still casts and projects; an extra unknown key does not fail; `service-200.json` stays a `ServiceDetail` when a pass-through is omitted from `stops`. Run the layer's tests and `typecheck`. Verifies NFR7.1, NFR4.2, AC5.4.3.

### Layer 2: repository and data access

Omitted. This Unit opens no database and adds no reader.

### Layer 3: business logic

- [x] **Step 5: Cancelled-row projection.** In `stationBoard.ts`, keep a cancelled or deactivated row when its scheduled sort time is still upcoming, and hide it when that time is past. Do not drop a cancelled row because `serviceGuid` is null. Keep `isUpcomingHhmm`, order from now, and the cap of 4. Do not switch upcoming to effective time or service-day keys. Implements AC5.4.1, AC1.2.7, D12, NFR1.1.
- [x] **Step 6: Business logic tests.** Extend `test/stationBoard.test.ts`: future cancelled shown as Cancelled; past cancelled hidden in Departures and Arrivals; cancelled with `serviceGuid` null still projects when upcoming; overnight wrap and the cap of 4 stay as today. New `test/webBoardFixture.test.ts` reads `apps/local-timetable/contract/board/` through U1's `loadBoardFixture` and applies the Fixture mapping table, with the skip reason in the test name. New `test/stopTimeCopy.test.ts` asserts `fe/src/stopTime.ts` bytes equal `server/src/stopTime.ts`. Run the layer's tests and `typecheck`. Verifies AC5.4.1, AC5.4.2, NFR6.4, NFR6.5.

### Layer 4: API / endpoint (client request)

- [x] **Step 7: Legacy board request.** Leave `getBoard` building `crs` and optional `toCrs` only. No `mode`, `after`, `before` or `limit`. Implements AC5.4.1, NFR4.1, NFR7.2.
- [x] **Step 8: API tests.** Extend `test/apiClient.test.ts`: the board URL has only `crs` (and `toCrs` when set); those four parameter names are absent; a C2 additive 200 body is accepted; existing 503 mapping stays green. Run the layer's tests and `typecheck`. Verifies NFR4.1, NFR7.2, NFR4.3, AC5.4.3.

### Layer 5: frontend behaviour

- [x] **Step 9: WebScreen unchanged.** Do not edit `controller.ts`, `dom.ts` or `main.ts`. Board paint stays `el(...)` with text children. `/service` stays on the route-train path in `loadServiceDetail` (`routeTrack.kind === "train"`). A cancelled board row is paint-only. Implements NFR10.1, NFR7.5, NFR7.6, D20.
- [x] **Step 10: Frontend characterisation tests.** Keep existing `controller.test.ts` and `dom.test.ts` green. Add a characterisation that `loadServiceDetail` asks `getService` only for a train track, and that projecting a cancelled board row does not call `getService`. Diff review: no new `innerHTML` of train fields on the board paint path. Run the layer's tests and `typecheck`. Verifies NFR7.5, NFR7.6, NFR1.2, NFR4.2.

### Environment, documentation and traceability

- [x] **Step 11: Build and CI stay as they are.** Existing esbuild bundle and the U1 web CI job. No new workflow. Implements NFR6.10, NFR6.9.
- [x] **Step 12: Existing `fe` suite.** After the layers, `pnpm --dir apps/local-timetable/fe test` and `typecheck` stay green (AC5.4.3, D20).
- [x] **Step 13: Documentation and traceability.** After the build, write `code-summary.md`, `source-manifest.json` and `traceability.json` for this Unit. The 613-train timed run of NFR1.1 is recorded in Build and Test as a local smoke check; missing 50 ms is recorded, and the merge gate is the correctness tests.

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
| US5.4 AC5.4.1 cancelled keep/hide; no window or limit | 5, 6, 7, 8 |
| US5.4 AC5.4.2 shared `web` cases; skipped case states why | 6 |
| US5.4 AC5.4.3 existing web tests and type-check against additive server answer | 2, 4, 8, 12 |
| US1.2 AC1.2.7 past cancelled hidden on the web | 5, 6 |
| FR7.1 / FR7.2 web parity and shared fixture | 5, 6 |
| D12, D20 | 5, 9, 12 |

## Out of scope

Android board, server `/board`, service-day windowing on the web, a second poll, Compose or AWS deploy, and changing `docs/kdd/`. Jira and the Unit pull request wait until this Unit's code has landed; this plan does not commit.
