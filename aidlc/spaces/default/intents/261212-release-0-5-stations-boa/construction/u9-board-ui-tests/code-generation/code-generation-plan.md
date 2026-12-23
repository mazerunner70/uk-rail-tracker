# Code generation plan: U9 `u9-board-ui-tests`

## Summary

- Builds: JVM Robolectric Compose UI tests of the Station board (US5.10 / SCRUM-36): fake UI state, layout, 48 dp targets, merged row semantics, names and states, scroll kept on refresh, one Stale/Live announcement, and CI on `:app:testDebugUnitTest`.
- Touches: `apps/local-timetable/android/app/build.gradle.kts` (test-only Robolectric and Compose test deps), `apps/local-timetable/android/app/src/test/` (`BoardUiTestHarness` and UI tests), small semantics/`testTag` fixes on `BoardDesignSystem` / `StationBoardScreen` if the landed tree cannot satisfy AC5.10.3–AC5.10.5, and `.github/workflows/local-timetable-android.yml` only if the first CI-shaped run needs SDK packages.
- Tests: about 35–45 new Robolectric Compose cases covering AC5.10.1–AC5.10.5, plus the existing Android suites kept green. AC5.10.6 is the existing Android workflow still running those tests so a failure blocks the merge.

Functional Design, NFR Requirements, NFR Design and Infrastructure Design were skipped for this Unit (Construction stage plan: a test harness). This plan builds from US5.10, D21, ADR-008, `unit-of-work.md` U9, NFR1 / NFR2 / NFR6, and the landed U5–U8 board. The open point "AC5.10.3 to AC5.10.5 are vague on what the harness can assert" is settled in the table below.

## Glossary

| Term | Meaning |
|---|---|
| BoardUiTestHarness | Test-only helper: Robolectric + `createComposeRule`, theme wrapper, and a builder for a fake `StationBoardUiState`. |
| Fake UI state | A hand-built `StationBoardUiState.Content` (or Message / Loading / NotFound) passed to `StationBoardScreen` with no ViewModel and no network. |
| Merged element | One semantics node for a board row, so the accessibility tree exposes the spoken phrase once. |
| Font scale | `LocalDensity.fontScale`; 1.0 default and 1.5 for AC5.10.2. |
| Unit command | The test command recorded in `unit-test-instructions.md`, run from the workspace root. |

## Ordering and approach

Test-after, one layer at a time (team Testing Posture). This Unit has no data-model, repository, business-logic or API layer. The applicable layers are: test-runner readiness, then harness and production semantics needed for the tree, then frontend UI tests, then CI wiring. "Green" means the layer's JUnit suite passes. The existing Android suite stays green at every layer. Kotlin `kotlin.code.style=official`. Robolectric and Compose test stay `testImplementation` / `debugImplementation` only and must not leak into the app runtime. Instrumented tests stay disabled (`enableAndroidTest = false`). Tests run on the JVM, so NFR1's "the only on-device check" stays true. Home / worker / Explore boards, `BoardSession` poll / cache / chips / strip behaviour, Nearby, and AWS deploy stay unchanged. No server or web change.

Sources: US5.10 AC5.10.1–AC5.10.6, D21, ADR-008, `unit-of-work.md` U9 and the U9 Construction stage plan, NFR1, NFR2, NFR6, `stories.md` test levels `[I]` and `[E]`, the accessibility checklist `[I]` rows this Unit can prove, and landed `StationBoardScreen` / `BoardDesignSystem`.

**Build settlements (what the harness can prove):**

| Topic | This build |
|---|---|
| Runner | JVM Robolectric with the Compose test rule in `app/src/test`. No device, emulator or instrumented test. |
| Screen under test | `StationBoardScreen(state, …)` driven by a fake UI state. `StationDetailRoute` / ViewModel / Room / location are out of this harness. |
| Fake state | At least 6 upcoming Departures rows, including a long destination and a Delayed status word; chips All / Next 60 minutes / Toward favourites (including unavailable); collapsed Earlier strip; pin star; Live pill. A second state updates rows and freshness. |
| Layout (AC5.10.1, AC5.10.2) | Rows, chips and the Earlier strip are displayed. Line one (time, destination, platform) and line two (operator, status word) are both displayed and their bounds do not overlap, at font scale 1.0 and 1.5. |
| Touch targets (AC5.10.2) | Star, overflow, refresh, mode switch, chips, strip Show/Hide, a board row, and Show more (when present) report a size of at least 48 dp. |
| Merged rows (AC5.10.3) | Each displayed board row is one merged semantics node whose content description is the row's spoken phrase (plus collapsed/expanded when the chevron shows). Child texts are not extra focus stops. Landed `BoardRow` sets a content description and does **not** merge descendants; if the first run shows that, this Unit adds `mergeDescendants = true` (or equivalent `clearAndSetSemantics`) on the row only. |
| Names and states (AC5.10.3) | Pin star "Pin <station>" / "Unpin <station>"; chips "Next 60 minutes" and "Toward favourites, unavailable: pin a station first"; strip "Earlier, N trains, collapsed"; mode "Departures, selected"; expandable row "collapsed" / "expanded". |
| Scroll (AC5.10.4) | Scroll so a named row is first visible, replace the fake state with updated row text and the same keys, assert that row stays first visible. Landed `LazyColumn` uses `key = { it.key }`. If refresh resets scroll because list state is not remembered, this Unit lifts `rememberLazyListState` so the test can pass without changing paging or projection. |
| Focus (AC5.10.4) | The harness asserts the focused semantics node does not move across a refresh. A real TalkBack focus move is a stated residual. |
| Announcements (AC5.10.5) | Drive `FreshnessView.announce`: Stale once, Live once, and a later poll with `announce = null` does not arm a live region. Landed `FreshnessPill` already sets `LiveRegionMode.Polite` when `announce != null`. Real spoken TalkBack output is a stated residual. |
| Semantics tags | Interactive board controls get `testTag` values so the tests can find them. This is test wiring, not a new product control. |
| CI (AC5.10.6) | The existing workflow already runs `./gradlew :domain:test :app:testDebugUnitTest`. New tests join that task. Change the workflow only if Robolectric needs extra Android SDK packages on `ubuntu-latest`. A failing UI test fails that job. |
| Practices (D21) | ADR-008 already chose JVM Robolectric. The affirmed `team.md` line still says "Robolectric is not used". This Unit does not silently rewrite that file. The amendment (Robolectric for board UI tests only; instrumented tests stay off) is offered through the learnings step at the Code Generation gate. The build follows D21 and ADR-008. |
| Residual | Real font rendering, a real TalkBack run, landscape, and 2.0 font scale stay residual. Contrast stays a unit test (AC1.1.8). |

## Steps

### Project structure and production configuration

- [ ] **Step 1: Skeleton.** Add test sources only under `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/`. No new runtime package, Docker, Compose stack, or lockfile. Keep `androidTest` variants disabled. Implements US5.10, ADR-008, NFR6.
- [ ] **Step 2: Test runner readiness.** Run `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` and record that the existing suite is green before any change; record the exact Unit command in `unit-test-instructions.md`. Implements NFR6.

### Layer: harness and the semantics the tree needs (`:app` test + smallest production fix)

- [ ] **Step 3: Robolectric and Compose test dependencies.** In `app/build.gradle.kts`, add `testOptions.unitTests.isIncludeAndroidResources = true`, `testImplementation` Robolectric (SDK 35-capable pin, start at 4.14.1 and raise only if the first run requires it), Compose UI test (`ui-test-junit4` from the existing BOM), and `debugImplementation` `ui-test-manifest`. Do not add a runtime dependency. Run the existing `:app:testDebugUnitTest` so current JVM tests stay green. Implements AC5.10.1, ADR-008.
- [ ] **Step 4: Existing-suite tests after the dependency change.** Re-run the full Android unit command and record pass counts. No new product test yet; this step proves the runner change does not break landed tests. Implements NFR6.

### Layer: frontend UI tests (`:app`)

- [ ] **Step 5: BoardUiTestHarness and semantics tags.** New harness that wraps `StationBoardScreen` in the app theme and a fake state builder. Add `testTag` on board rows, chips, strip, pin star, mode switch, refresh, overflow and Show more. If the accessibility tree does not merge each row, add the merge on `BoardRow` only. If a refresh drops scroll, remember the lazy list state. Do not change board request, projection, cache or Nearby. Implements AC5.10.1, AC5.10.3, AC5.10.4, NFR2.
- [ ] **Step 6: Layout and 48 dp tests.** New `BoardUiLayoutTest` (Robolectric): fake state shows rows, chips and strip; a long destination plus a status word keeps line one and line two visible with non-overlapping bounds at font scale 1.0 and 1.5; named controls are at least 48 dp. About 8 cases. Run the Unit app command. Verifies AC5.10.1, AC5.10.2.
- [ ] **Step 7: Semantics, names and states tests.** New `BoardUiSemanticsTest`: each visible row is one merged node with the spoken phrase; pin, chips and strip names and states from AC3.5.1, AC3.6.1 and AC1.3.5. About 8 cases. Run the Unit app command. Verifies AC5.10.3.
- [ ] **Step 8: Refresh, scroll, focus and announcement tests.** New `BoardUiRefreshTest`: after scrolling, a state update that changes row text keeps the first-visible row; the focused node does not move; Stale then Live each arm a polite live region once; a poll with `announce = null` does not. About 8 cases. Run the Unit app command. Verifies AC5.10.4, AC5.10.5.

### Environment, documentation and traceability

- [ ] **Step 9: CI.** Confirm `.github/workflows/local-timetable-android.yml` still runs `:app:testDebugUnitTest` on `android/` pull requests. If Robolectric fails on the runner for a missing SDK package, add that package to the existing setup-android step. Do not add a second job. Implements AC5.10.6.
- [ ] **Step 10: Existing Android suite.** After the UI tests, `:domain:test` and `:app:testDebugUnitTest` stay green. Implements NFR6.
- [ ] **Step 11: Documentation and traceability.** After the build, write `code-summary.md`, `source-manifest.json` and `traceability.json` for this Unit. Real font rendering and a real TalkBack run stay residual in the summary. Jira SCRUM-36 and the Unit pull request wait until this Unit's code has landed.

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

The team note above is the affirmed text as loaded for this stage. This Unit follows D21 and ADR-008 for board UI tests even while that note still says Robolectric is not used. Data-model, repository, business-logic and API layers are omitted because this Unit does not change them.

## Story to step

| Story / criterion | Steps |
|---|---|
| US5.10 AC5.10.1 fake state, rows, chips, strip, CI without a device | 3, 5, 6, 9 |
| US5.10 AC5.10.2 both lines at 1.0 and 1.5 font scale; 48 dp targets | 5, 6 |
| US5.10 AC5.10.3 merged row; pin, chips and strip names and states | 5, 7 |
| US5.10 AC5.10.4 scroll and focus kept on refresh | 5, 8 |
| US5.10 AC5.10.5 Stale and Live announced once | 8 |
| US5.10 AC5.10.6 Android workflow runs the UI tests; a failure blocks the merge | 9, 10 |
| NFR1 only on-device check stays the timing record | 3 (JVM only) |
| NFR2 one spoken phrase per row | 5, 7 |
| NFR6 Android tests in CI | 2, 4, 9, 10 |

## Out of scope

New board features, changing Home / worker / Explore, changing `BoardSession` poll / cache / chips / strip behaviour, Nearby You're here or peek, instrumented or emulator UI tests, a real TalkBack run, font scale 2.0, AWS deploy, and editing `docs/kdd/`. Jira and the Unit pull request wait until this Unit's code has landed; this plan does not commit.
