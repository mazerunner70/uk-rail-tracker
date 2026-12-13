# Code Generation Plan — u1-foundations

**Target:** `apps/local-timetable/contract/` (new), `apps/local-timetable/fe` (type-check script), `apps/local-timetable/server` (type-check script), `apps/local-timetable/android` (`:domain` fixture read test, `:app` name mapper), `.github/workflows/`, `.editorconfig`, `docs/kdd/`
**Scope:** classic / Standard / brownfield. Unit U1 (Bolt B1), packaging, size L. Nothing is deployed.
**Stories:** US5.9 (SCRUM-35), US5.5 (SCRUM-31), US5.7 (SCRUM-33), and the contract and fixture part of US5.1 (SCRUM-27). The server part of US5.1 is U2's.
**Requirements:** FR7.2, FR9.1 to FR9.3, FR6.2 and FR6.6 (as the written contract), NFR6, NFR7.
**Design inputs:** `contract-summary.md` (C1 to C5, "Data rules"), `unit-of-work.md` (U1), `components.md`. Functional Design and the NFR stages are skipped for U1, so there are no other design files.

## Summary

- Builds: the shared board fixture with its loader, the written contract (KDD), `check:catalogue`, the web type-check, the CI workflow and the six trimmed station names.
- Touches: new `apps/local-timetable/contract/`, `docs/kdd/008-board-contract.md`, `.github/workflows/`, `.editorconfig`, `fe` and `server` `package.json`, Android `domain` and `app` Gradle and tests, `StationMappers.kt`.
- Tests: about 40 across three suites (contract package, `:domain`, `:app`): loader and fixture shape, comparator rules and CLI, workflow and editorconfig guard, fixture read from Android, the name mapper.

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

## Layers omitted as out of this unit

- **Data model / database behavior** — N/A. U1 has no SQLite, Room or schema change. The Room database stays version 2 and `STATIONS_ASSET_VERSION` stays 2 (ADR-014); a test pins the constant.
- **Repository / data access** — N/A. U1 adds no repository. The Android `BoardRepository` is U4's.
- **API / endpoint** — N/A. U1 adds no route. `/board` and `/service` are U2's; U1 only supplies the golden responses they will be checked against.

## Engineering locks for this pass

- **Branch.** Work on one short-lived branch named `u1-foundations` from `main`; one pull request at the end of the Unit, squash-merged. The pull request title carries SCRUM-27, SCRUM-31, SCRUM-33 and SCRUM-35.
- **No new runtime dependency.** The new `contract` package has dev dependencies only (`tsx`, `typescript`, `@types/node`, at the versions the server already uses). The loader and comparator use `node:fs`, `node:path` and `node:test`.
- **TypeScript style.** `strict`, ESM, NodeNext with `verbatimModuleSyntax`, `.js` import suffixes, `type` aliases and named exports only (no `interface`, `enum`, default export or `any`). A failed load is data (`{ ok: false, errors }`), not a throw.
- **No `schedule_poc` import; no SQLite file touched; no secrets added.** The tests never read the 54.7 MB `stations.xml`; they use small synthetic lists. The real lists are read only by `check:catalogue` itself.
- **Fixture first.** Case files and golden responses are written before any later Unit builds to them. Field names are fixed here (see Step 6) and written into the KDD.
- **Existing behaviour pinned before change.** The Android mapper has no test today, so a characterisation test goes in before the trim.
- **Quality targets.** No threshold is lowered. There is no coverage gate (team rule). No `@ts-ignore` and no `any` to quieten the web type-check.

## Implementation steps

### Step 1 — Project structure and production configuration skeleton

- [ ] Create the branch `u1-foundations` from `main`. Move the Jira issues SCRUM-31, SCRUM-33 and SCRUM-35 to In Progress and SCRUM-27 gets a comment that U1 started (SCRUM-27 moves to done when U2 finishes the server part).
- [x] Create `apps/local-timetable/contract/` with `package.json` (private, `type: module`, `packageManager: pnpm@10.12.1`, scripts `test`, `typecheck`, `check:catalogue`), `tsconfig.json` (strict, NodeNext, `noEmit`, includes `src` and `test`), `src/`, `test/`, and `board/` holding `cases/` and `golden/`. Run `pnpm install` once to write `pnpm-lock.yaml`.
- [x] Add `.editorconfig` at the repository root: `root = true`, UTF-8, LF, final newline, trimmed trailing whitespace (not in `.md`), 2-space indent for TypeScript, JSON, YAML and Markdown, 4-space for Kotlin and Gradle. Editor and linting settings only; no linter is added.
- [x] Add `check:catalogue` and `test:contract` entries to `apps/local-timetable/package.json` that call the contract package.
- Trace: AC5.7.3, AC5.9.1 (folder), unit-of-work U1 "likely folders"

### Step 2 — Verify the test runners and record the unit-scoped commands

- [x] Record the baseline before any edit: run the server suite (`pnpm --dir apps/local-timetable/server test`), the web suite (`pnpm --dir apps/local-timetable/fe test`) and the Android suites (`:domain:test`, `:app:testDebugUnitTest`) once and note pass, fail and skip totals in `code-summary.md`. New failures later are regressions.
- [x] Confirm the contract package runs with zero tests (`pnpm --dir apps/local-timetable/contract test`), and write every command, run from the workspace root, into `unit-test-instructions.md`.
- Trace: Testing Contract runner step, NFR6

### Step 3 — Business logic (catalogue) — implement

- [x] `src/catalogueCheck.ts`: pure comparator `compareCatalogues({ stations, names, geo })` returning a list of disagreements (`{ crs, rule, message }`). Rules from C5: the code sets are equal in all three; names are equal after trimming leading and trailing spaces (internal spacing kept); latitude and longitude differ by at most 0.0100 degrees (0.0100 passes, 0.0101 fails; compared on values rounded to four decimals so float error cannot flip the boundary); the allow-list is `BUU` for the coordinate rule only, so a code or name disagreement for `BUU` still fails.
- [x] `src/checkCatalogue.ts`: the command line. Reads `stations.xml` (it is JSON), imports `fe/src/stationNames.ts` and reads `server/data/station-geo.json`, with `--stations`, `--names` and `--geo` path overrides so tests can point at synthetic files. Exit 0 when every rule holds; exit 1 with one line per disagreement.
- [x] `catalogue-known-issues.md` beside the package: the `BUU` longitude error, the six trailing-space names, and the source of `stations.xml` as you gave it (downloaded by hand from the Rail Data website, the same place the schedules come from, and expected to change very slowly), and what the file shows (a JSON station list of 2,612 entries). The licence terms are not in the repository; the file records them as "to be confirmed by William" (see "Decisions made in this plan").
- Trace: AC5.5.2, AC5.5.3, AC5.5.4, FR9.2, FR9.3

### Step 4 — Business logic (catalogue) — tests after implementation

- [x] `test/catalogueCheck.test.ts` (8 tests, synthetic three-entry lists): lists agree; a code missing from one list; a name mismatch after trimming; a trailing-space name that matches after trimming; internal spacing difference fails; coordinates 0.0100 apart pass; 0.0101 apart fail; `BUU` coordinate error is allowed but a `BUU` name or code mismatch still fails.
- [x] `test/checkCatalogueCli.test.ts` (3 tests): exit 0 on agreeing synthetic files; exit 1 with exactly one line per disagreement; a missing input file exits non-zero with a clear line. Run against the real lists once and record the result (AC5.5.3 is an `[E]` check). Any disagreement other than the `BUU` coordinate is **not** allow-listed: it is reported to the person, because FR9.1 says the web name map and the server geo file are not changed in this release.
- Trace: AC5.5.2, AC5.5.3

### Step 5 — Business logic (shared fixture loader) — implement

- [x] `src/boardFixture.ts`: types and `loadBoardFixture(dir)` returning `{ ok: true, reasons, cases, golden } | { ok: false, errors }`. It validates the shape in C4: `caseId` unique, lowercase with hyphens, and equal to the file name; `description`; `scope` a non-empty list whose members are one of `server`, `android`, `web`, `explore` (any other value is rejected); `now` as `{ date: YYMMDD, time: HHMM }`; `cutover` as `HHMM`; `rows` holding exactly one of `services` or `answer`; optional `stations` and `simulate` (server scope only, `simulate.unavailable` must be one of `reasons.json`); `requests` as a sequence of `{ kind: board, … }` or `{ kind: service, … }`; and an `expected` entry for every scope the case names. Golden files are checked for `request`, `status`, `statusKind` and `body`, and an optional `simulate`, with `case` naming a real case or inline `{ now, cutover, rows }`.
- [x] Field names inside the case file, fixed here (C4 left them to U1): a synthetic service is `{ serviceGuid, trainUid, runDates, cancelledOn, deactivated, eventTags: [{ runDate, tag }], stops }`; a stop is `{ crs, kind: call | pass, publicArr, publicDep, platform, live? }`; `live` is `{ runDate, forecastArr, forecastDep, platform, trainLength }`; `rows.answer` is a raw board answer as in C1; `expected.server` is a list of full answers, one per request; `expected.android` is `{ rows: [{ key, scheduledHhmm, expectedHhmm, effectiveKey, cancelled, upcoming, section }], emptyState?, plan?, merged? }`; `expected.web` is `{ rows: [{ key, boardTime, cancelled, upcoming }] }`; `expected.explore` is `{ rows: [{ key, hhmm }] }`; the row `key` is `<serviceGuid or trainUid>:<callIndex>`.
- [x] Export `loadReasons(dir)` too, so the server, web and Android tests read the one shared 503 reason list.
- Trace: AC5.9.1, AC5.1.4, FR7.2, C4

### Step 6 — Business logic (shared fixture content) — implement

- [x] `board/reasons.json`: `["missing", "deleted", "locked", "older-schema"]`.
- [x] `board/cases/*.json`: the cases of AC5.9.1 first (midnight order, past cancelled row, equal-time tie-break, no platform, strict modes, `Next 60 min` at 23:50, the 03:30 service day, the clock-change days with the known divergence recorded (D15), the delayed-train paging case of AC5.2.4), then the rest of the C4 minimum list: `before` equal to the cutover and both equal to the cutover; a loop that calls here twice; one train that matches two favourites; a delayed 03:55 train at 04:00; a window cut by the row ceiling (`ceilingCut` true) and a limit above the ceiling clamped; a delayed call at or past `before`; a null-time stop and an early forecast that must not create a false rollover; a next-date instance; the date-selection cases; mode omitted, an unknown `crs`, `toCrs` equal to `crs`, and a known station with no calls; a pass-through stored with `0000` is not a row and does not change `callIndex`, `earlierCount` or `nextCalls`; the same schedule on two dates with a forecast for one date only; the same schedule deactivated on one run date only; one answer holding rows of two run dates; an intermediate stop with a `0000` in one field only; a train late at its origin and on time at this call; a `/service` answer that leaves a pass-through out of `stops`; a station outside the geo file with a public call (known) and the same code with the timetable unavailable (503); a crossing train and a next-day train in one service day; an update for run date D+1 after D; `/service` with no `runDate`.
- [x] `board/golden/*.json`: a normal service-day 200, the empty 200, a legacy-mode 200, one 400 per invalid-parameter kind, one 503 per reason, a `/service` 200 and its 404.
- [x] Each expected value is worked out by hand from the time rules in C1 and written beside a short `description` saying which rule it proves. They are the contract; U2, U3 and U4 assert them and any wrong value found then is fixed in the fixture by the Unit that finds it, with the owner rules of the contract.
- Trace: AC5.9.1, AC5.1.2 (golden responses), AC5.1.4, AC5.2.4, AC5.3.2 (fixture side), C4 minimum cases

### Step 7 — Business logic (shared fixture) — tests after implementation

- [x] `test/boardFixture.test.ts` (8 tests, synthetic fixture folders): a valid folder loads; an unknown scope is rejected; an empty scope list is rejected; a duplicate or badly formed `caseId` is rejected; `rows` with both or neither of `services` and `answer` is rejected; a `simulate.unavailable` value outside `reasons.json` is rejected; an `expected` entry missing for a named scope is rejected; a golden file naming a missing case is rejected.
- [x] `test/boardFixtureContent.test.ts` (6 tests, the real `board/` folder): it loads with no errors; every case named in AC5.9.1 is present; every case in the C4 minimum list is present (by `caseId`); `reasons.json` is the four reasons; every golden response kind in the C4 list is present; for every `android` and `web` case, a test-local reference of the service-day key (minutes since the cutover) and the effective key recomputes each expected `effectiveKey` and the order, so an arithmetic slip in the hand-written values fails here and not in a later Unit.
- Trace: AC5.9.1, AC5.9.3 (this Task proves the file, its shape and the Android read path only)

### Step 8 — Business logic (written contract) — documentation

- [x] `docs/kdd/008-board-contract.md`: opens with a Glossary (board answer, service-day and legacy mode, service day and cutover, `serviceDate`, effective key, row ceiling, `appliedLimit`, `ceilingCut`, `callIndex`, `nextCalls`, public call, known station, run date, golden response, additive field, scope, case), then C1 to C5 and C12 in prose with their OpenAPI and shared-schema blocks copied from `contract-summary.md`, the Time rules, the Data rules, the case-file field names fixed in Step 5, the ownership and change rules, and the clock-change divergence (D15). From this document on the KDD is the one authoritative copy of C1 to C5 and C12; add it to `docs/kdd/README.md`.
- Trace: AC5.1.2, FR6.2, FR6.6

### Step 9 — API / endpoint — omit

- [x] No route is added or changed. The golden responses are data only.
- Trace: unit-of-work U1 / U2

### Step 10 — Frontend behavior (web type-check, server type-check) — implement and test

- [x] `apps/local-timetable/fe/package.json`: add `"typecheck": "tsc --noEmit"`. Run it once. The first-run error count is unknown: time-box this to one sitting. If the whole `fe` tree is noisy, add `tsconfig.typecheck.json` (extends `tsconfig.json`, narrower `include`) so the script passes on the code that does type-check, and record in `code-summary.md` the number of errors left outside the scope and why. No `@ts-ignore`, no `any`, no loosened `strict`.
- [x] `apps/local-timetable/server/package.json`: add `"typecheck": "tsc --noEmit"` (covers `src`, the same as the existing `build`) so CI does not emit a build.
- [x] Prove AC5.7.1: record in the test report that the web `typecheck` exits non-zero on a deliberate type error in a throwaway edit (reverted) and exits zero on the real tree.
- [x] Run the existing web suite (`pnpm --dir apps/local-timetable/fe test`) and server suite; they must stay green.
- Trace: AC5.7.1, NFR6

### Step 11 — Android `:domain` — implement and test

- [x] `apps/local-timetable/android/domain/build.gradle.kts`: set the system property `board.contract.dir` on `tasks.test` to the absolute path of `apps/local-timetable/contract/board` (resolved from the Gradle root, outside `android/`). No Gradle copy, so there is one copy of the fixture on disk; this is the system-property form AC5.9.2 allows.
- [x] `domain/src/test/kotlin/.../domain/contract/BoardContractFixtureReadTest.kt` (3 tests): the property is set and the directory exists (the test fails, never skips, when it is not); `reasons.json` holds exactly the four reasons; every file under `cases/` has a `caseId` equal to its file name and a `scope` list. No JSON library is added to `:domain`; the read is plain text, enough to prove the read path. Full decoding is U4's.
- Trace: AC5.9.2, AC5.9.3

### Step 12 — Android `:app` (station catalogue) — characterise, implement and test

- [x] First, a characterisation test of the current `StationEntity.toDomain()` in `app/src/test/java/.../data/mapper/StationMappersTest.kt` (3 tests, green on the unchanged code): address lines and postcode are read from `addressJson`; accessibility fields are read from `accessibilityJson`; a missing address and accessibility give empty defaults.
- [x] Then change `StationMappers.kt` so `toDomain()` sets `name = name.trim()` (leading and trailing spaces only; internal spacing is kept). No change to `StationsJsonParser`, the Room entity, `STATIONS_ASSET_VERSION` or the journey log.
- [x] Tests after (5 more in `StationMappersTest`, plus 1 in a new `StationsAssetVersionTest`): the six names (`East Croydon `, `Highbury & Islington `, `Motherwell `, `Scunthorpe `, `St Neots `, `Yatton `) come out trimmed; internal double spaces are kept; a list of mapped stations sorts by name in the right order; a search for `Motherwell` matches the mapped name; an already-trimmed name is unchanged; `STATIONS_ASSET_VERSION` is still 2. Residual stated in the report: the Room `ORDER BY` and search run in SQL and are not unit-tested here.
- Trace: AC5.5.1, FR9.1, ADR-014

### Step 13 — Environment / build configuration (CI and repository settings)

- [x] `.github/workflows/local-timetable-ci.yml` (new): path-limited to `apps/local-timetable/server/**`, `apps/local-timetable/fe/**`, `apps/local-timetable/contract/**`, `stations.xml` and the workflow file itself. Jobs: `server` (Node 22, pnpm, frozen install, `typecheck`, `test`), `web` (frozen install, `typecheck`, `test`) and `contract` (frozen install, `typecheck`, `test`, `check:catalogue`). Run the existing `pnpm test` of each package; `test:metro-layout` stays out (it needs Python).
- [x] `.github/workflows/local-timetable-android.yml`: add `apps/local-timetable/contract/**` to both `push` and `pull_request` paths.
- [x] `test/guardrails.test.ts` in the contract package (3 tests): the Android workflow lists the contract folder under both triggers; the new workflow runs `check:catalogue`; `.editorconfig` exists at the repository root.
- [ ] Read secret scanning and dependency alerts with `gh api` and paste the output into `code-summary.md` (AC5.7.4). You have asked for both to be on, so when either is off I turn it on with `gh api`, then read the state again and paste that output too.
- [x] Check that this Unit adds no secret: the diff holds no key, token or `.env` content (AC5.7.5).
- Trace: AC5.7.2, AC5.7.4, AC5.7.5, AC5.5.3 (CI runs the check), NFR7

### Step 14 — Documentation, delivery and traceability

- [x] `apps/local-timetable/contract/README.md`: how to run the tests and `check:catalogue`, what the fixture folder holds, and who may change what (the contract ownership rules).
- [ ] Open the pull request from `u1-foundations` to `main`: title `[SCRUM-27][SCRUM-31][SCRUM-33][SCRUM-35] U1 foundations: board fixture, catalogue check, CI`; the body lists the stories touched. Read the Sonar result after it opens; fix findings in this Unit, or record each one left open with a reason in the pull request.
- [ ] Update Jira, story by story: a comment on each of SCRUM-27, SCRUM-31, SCRUM-33 and SCRUM-35 saying what was built, the Unit and the pull request; SCRUM-31, SCRUM-33 and SCRUM-35 move to the status that follows "In Progress" in that project's workflow; SCRUM-27 stays open until U2 finishes the server part.
- [ ] `code-summary.md`, `traceability.json` and `source-manifest.json` listing every application path this Unit created, modified or deleted.
- Trace: AC5.1.2, AC5.9.3, delivery rhythm in `unit-of-work.md`

## Decisions made in this plan

These are my own calls where the design left a gap. Say if you want any of them different.

| Decision | Why |
|---|---|
| A new package `apps/local-timetable/contract/` with its own `package.json` and `pnpm-lock.yaml` holds the loader, the comparator and the fixture folder. | The server and the web app both import the loader, so it cannot live in either; a third package keeps one copy. It adds no runtime dependency. |
| The Android build reads the fixture through a Gradle system property, not a copy. | AC5.9.2 allows either; one copy cannot drift. The contract text says "copies"; the KDD will say "reads". |
| A `typecheck` script is also added to the server. | Not asked for by AC5.7.1 (web only). It lets the CI job type-check without writing `dist`. |
| All the C4 minimum cases and golden responses are written in U1, not only the nine of AC5.9.1. | The Unit's "done" says "the minimum case set"; U2, U3 and U4 build to these. This is the largest part of the Unit. |
| Source of `stations.xml`: answered. Licence: still open. | You said it is downloaded by hand from the Rail Data website, as the schedules are, and changes very slowly. That goes in the known-issues file. The licence terms are not in the repository and I will not guess them, so that one line stays "to be confirmed by William" and AC5.5.4 is met except for it. |
| GitHub secret scanning and dependency alerts: answered, on. | You asked for both on. Step 13 turns on whichever is off and pastes the before and after `gh api` output. |
