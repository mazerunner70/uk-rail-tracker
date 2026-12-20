# Code generation plan: U5 `u5-board-first-page`

## Summary

- Builds: the Station page as a board — first load, dense rows, message panes, Station info sheet, and the `station/{crs}` route — replacing `StationDetailViewModel` while Home, the worker and Explore stay on the legacy board.
- Touches: `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/` (`BoardSession`, `RowPhraseBuilder`), `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/`, `ui/theme/`, `ui/navigation/AppNavHost.kt`, `AppContainer.kt`, string resources, and new JUnit tests under both modules.
- Tests: about 60 new or extended JUnit 4 cases (session and pane precedence, phrase builder, row mapping, view-model requests and 5 s Tick, contrast and strip width, route builder, query strings, Nearby/Search/Home characterisation) plus the existing Android suites kept green.

## Glossary

| Term | Meaning |
|---|---|
| Layer | One testable slice in the test-after order the team affirmed: data model, repository, business logic, API, then frontend. |
| Default request | `BoardRequest(crs, Departures)` with no `toCrs`, `after`, `before` or `limit`. |
| Session mode | The mode `BoardSession` currently holds. Open starts Departures. Show other mode changes it. |
| Other-mode ask | One `BoardRequest(crs, otherMode)` issued when the first answer has no upcoming rows and empty-state rules require it. |
| Legacy path | `getBoard(crs, toCrs)`, `DepartureRepository`, Home and the worker. Unchanged. |
| Unit command | The test command recorded in `unit-test-instructions.md`, run from the workspace root. |

## Ordering and approach

Test-after, one layer at a time (team Testing Posture): data model, then repository characterisation, then `:domain` session and phrase builder, then the view-model request edge, then Compose screens. "Green" means the layer's JUnit suite passes. The existing Android suite stays green at every layer. Kotlin `kotlin.code.style=official`. Pure rules live in `:domain`; the view model, screen and design system live in `:app`. No new Gradle runtime dependency. No cache, 15 s poll, mode switch drawing, chips, strip, pins, calling points, or AWS deploy.

Sources: U5 `functional-spec.md`, `frontend-components.md`, NFR `performance-design.md`, `security-design.md`, `logical-components.md`, C6, C7, C10, C11, US1.1 to US1.4, and `requirements.md` FR1, FR8, FR9.1. Advisory Functional Design findings R-01 to R-06 and NFR Design findings R-01 to R-06 stay as recorded; this plan settles the build choices they named, without rewriting those design files.

**Build settlements (frozen design, implementable reading):**

| Topic | This build |
|---|---|
| Owner of projection and other-mode load | `BoardSession.reduce` projects `BoardLoaded` with U4 `BoardProjector` and, when the empty-train rules require it, emits the other-mode `LoadBoard` with `otherModeRequestId`. `StationBoardViewModel` only executes `LoadBoard` and feeds `OtherModeLoaded` back. |
| Default request and 200-row ceiling | U5 sends no window and no limit. List every upcoming row the projector returns. Accept `ceilingCut`. U7 owns paging. |
| Pane while the other-mode ask is in flight | Keep Loading (placeholders, no empty message) until `OtherModeLoaded` arrives or fails. |
| Other-mode failure | Keep the successful active-mode answer. Never show NoData from that failure. If the first answer had data or paging flags, pane is NoMoreToday with `otherModeHasUpcoming` false. If the first answer was empty with no flags, pane is NoMoreToday with no other-mode mention (the Station is not proven empty). `hasGoodBoard` stays true after a successful first answer. |
| Request mode | Open asks Departures. Other-mode check and Show other mode ask that other mode. Refresh and Try again ask the session's current mode. Every U5 `/board` call sends `crs` and `mode` only (NFR7.1). |
| Screen events | `BoardSession` reduces only C7 `BoardEvent`. The screen keeps a second callback for back, overflow, Station info open/dismiss, Search stations and Open station map. The screen owns sheet state. The route starts only the stored `stationMapUrl`. `BoardSession` never sees an Android Intent. |
| Strip slot on NoMoreToday | Message state keeps `stripSlot` (false in U5) so U7 can fill it. |
| `tap_to_first_board` | View model starts the clock when the catalogue hit reduces `Opened`. When the first pane leaves Loading for content or a message, call `BoardTimingRecorder.recordTapToFirstBoard(ms, BoardTimingKind.Cold, crs)`. Every U5 visit is `cold` (no saved copy). Release writes nothing. |
| StationDetail replacement | Replace `StationDetailViewModel` and `StationDetailScreen` with `StationBoardViewModel` and `StationBoardScreen` (ADR-006). Keep `StationDetailRoute` as a thin host if callers still name it, wired to the new screen. |
| Dead controls | Do not draw pin, mode switch, chips, disruption or strip (D18). |

## Steps

### Project structure and production configuration

- [x] **Step 1: Skeleton.** Add no new package, lockfile, Docker, Compose or CI file. New sources live under existing `:domain` and `:app` trees. Implements NFR6.1, NFR6.2, NFR7.5.
- [x] **Step 2: Test runner readiness.** Run `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` and record that it is green before any change; record the exact Unit command in `unit-test-instructions.md`. Implements NFR6.7, NFR6.9.

### Layer 1: data model (`:domain` and C10 UI types)

- [x] **Step 3: C7 and C10 types.** Add `BoardSessionState`, `BoardEvent`, `BoardEffect`, `BoardStep`, `SessionLoad`, `SessionError`, `BoardPane` in `:domain` as completed in `functional-spec.md`. Add `StationBoardUiState`, `HeaderState`, `BoardRowUi`, `MessageKind`, `StationInfoState` in `:app`. Name every field the sketches name. Slots stay present and false/empty. Implements C7, C10, AC1.1.2, AC1.1.3.
- [x] **Step 4: Data model tests.** New `BoardSessionStateDefaultsTest` and `StationBoardUiStateTest`: open defaults (Departures, All, Loading, slots false); `BoardRowUi` keeps scheduled and expected apart; message kinds are the four W7 panes. Run `:domain:test` and `:app:testDebugUnitTest`. Verifies AC1.1.2, AC1.1.3, AC1.2.1.

### Layer 2: repository characterisation (before the Station page is reshaped)

- [x] **Step 5: Pin lists and legacy path.** Characterise Nearby and Search still listing a Station with no board data, Search still listing from the catalogue with no network, and Home / the worker still calling the legacy board. Do not change those lists. Implements NFR6.7, AC1.4.7, AC1.4.8, NFR4.1.
- [x] **Step 6: Characterisation tests.** New or extended tests: `NearbySearchCharacterisationTest`, plus keep `DepartureRepositoryCharacterisationTest` green. Run `:app:testDebugUnitTest`. Verifies AC1.4.7, AC1.4.8, AC5.3.3.

### Layer 3: business logic (`:domain`)

- [x] **Step 7: BoardSession.** Implement `reduce`: `Opened` emits default `LoadBoard`; `BoardLoaded` ignores a stale `requestId`, projects, chooses pane by the precedence table, and may emit one other-mode `LoadBoard`; `OtherModeLoaded` applies the other-mode settlements; `RefreshRequested` is ignored while in flight and otherwise loads the session mode, keeping a good board on failure; `Tick` sets "Still loading…" at or after 5 s of first load; `ModeChanged` loads the new mode. Never emit `LoadCallingPoints`. Inject clock values only from events. Implements W1 to W3, W7, AC1.4.1 to AC1.4.6, NFR1.3, NFR1.6, NFR3.1, NFR3.2, NFR10.1, NFR10.2.
- [x] **Step 8: Session tests.** New `BoardSessionTest`: stale id ignored; upcoming rows → Rows; empty first answer stays Loading until other-mode; NoData only after both modes empty and no paging flags; empty trains with paging flags → NoMoreToday; other-mode failure never NoData; 503 → NotReady; other first-load failure → FirstLoadError; refresh failure keeps last good board; in-flight refresh ignored; Tick under 5 s stays "Loading". Run `:domain:test`. Verifies AC1.4.1 to AC1.4.6, NFR3.1, NFR3.2.
- [x] **Step 9: RowPhraseBuilder.** Pure `RowPhraseBuilder.phrase(row, placeName)` with the W5 table. Never emit "—", `null` or `NaN`. One minute uses "minute"; any other count uses "minutes". Implements AC1.3.1 to AC1.3.4, FR1.8.
- [x] **Step 10: Phrase tests.** New `RowPhraseBuilderTest` covering every W5 case, Arrivals "from", cancelled, no platform, delayed 1 and 2, no forecast, and that no phrase contains "—" / `null` / `NaN`. Run `:domain:test`. Verifies AC1.3.2, AC1.3.3, AC1.3.4.

### Layer 4: view-model request edge (`:app`)

- [x] **Step 11: StationBoardViewModel.** Replace `StationDetailViewModel`. Catalogue miss → NotFound, no board request. Hit: reduce `Opened`, execute effects, map UI state, start distance off the first-board path (omit when no fix; never `0 m`), own the 5 s Tick job, record `tap_to_first_board` as settled. Query strings carry `crs` and `mode` only. Wire `AppContainer` clock, repository, catalogue, location and the U4 debug recorder. Implements W1, NFR1.1, NFR1.2, NFR1.4, NFR1.7, NFR6.5, NFR7.1, NFR7.2, NFR8.1, NFR4.2.
- [x] **Step 12: View-model tests.** New `StationBoardViewModelTest` with fakes and coroutines-test: `bhm` normalises; `ZZZ` is NotFound with no request; open Departures; Show other mode asks Arrivals; refresh after that asks Arrivals; other-mode query is `crs`+`mode` only; distance omitted without a fix; Tick at 5 s; timing kind `cold` and no `lat`/`lon`; disabled recorder writes nothing; first-load failure is FirstLoadError; 503 is NotReady. Run `:app:testDebugUnitTest`. Verifies AC1.1.6, AC1.1.2, AC1.4.2, AC1.4.3, AC1.4.6, NFR7.1, NFR7.2, NFR8.1.

### Layer 5: frontend (`:app` Compose)

- [x] **Step 13: Row mapping and design system.** Map `BoardRowModel` plus catalogue into `BoardRowUi` (trimmed name else CRS; platform dash; `+N` only when Delayed; cancelled strip). Add `NeonOutlineStrong`, `NeonRow` (3 px strip), keep existing neon tokens. `BoardRow` is two lines, not tappable. 48 dp constants on back, overflow, refresh, Try again, Search stations. Implements W4, AC1.2.1 to AC1.2.9, AC1.1.7, AC1.1.8, NFR9.1 to NFR9.3.
- [x] **Step 14: Mapping, contrast and chrome tests.** New `BoardRowMapperTest`, `BoardDesignSystemTest`: times separate; no forecast → Scheduled; platform dash; delay `+N` only on Delayed; cancelled `isCancelled`; place never blank; contrast of cyan, amber, magenta, `NeonOnBackground` and `NeonMuted` on `NeonBackground` at 4.5:1; strip width 3; forbidden tokens `ticket`, `fare`, `advert`, `railcard`, `upgrade` absent from strings and board models; 48 dp constants. Map-plus-phrase harness: synthetic 200-row list, 30 runs, median recorded in test notes (NFR1.5). Run `:app:testDebugUnitTest`. Verifies AC1.2.1 to AC1.2.8, AC1.1.4, AC1.1.7, AC1.1.8, NFR1.5.
- [x] **Step 15: Screen, sheet and navigation.** Stateless `StationBoardScreen(state, onEvent, actions)`. Header, empty slots, placeholders, `BoardRow` list, `MessagePane` with exact W7 copy, Station info sheet (code, operator, address, accessibility, map when URL present), NotFound. One `station/{crs}` builder; Nearby, Search, Home and Explore taps keep calling it. Search stations navigates to Search. Map intent uses only `stationMapUrl`; missing URL hides the control. Accessible names: More options, Refresh board, Try again, Search stations; row semantics are the one phrase. Remove the old Station Detail layout. Implements W6, W7, C11, AC1.1.1, AC1.1.3, AC1.1.4, AC1.3.5, NFR7.3, NFR7.4, NFR6.2.
- [x] **Step 16: Screen-model and route tests.** New `StationBoardRouteTest` / `StationInfoSheetTest`: one builder for `station/BHM`; sheet holds code, operator, address, accessibility, map URL; first-view model has none of those three; map action absent when URL missing; names for controls U5 draws. No Robolectric. Run `:app:testDebugUnitTest`. Verifies AC1.1.1, AC1.1.3, AC1.3.5, NFR7.4.

### Environment, documentation and traceability

- [x] **Step 17: Existing Android suite.** After the layers, `:domain:test` and `:app:testDebugUnitTest` stay green. Existing CI already runs those tasks on android paths. No new dependency. Implements NFR6.6, NFR6.8, NFR6.9.
- [x] **Step 18: Documentation and traceability.** After the build, write `code-summary.md`, `source-manifest.json` and `traceability.json` for this Unit. AC1.1.5 density count is a residual emulator note, not a JVM test. AC1.3.6 stays U6. Home/worker/Explore stay legacy.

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
| US1.1 AC1.1.1 to AC1.1.4, AC1.1.6 to AC1.1.8 route, header, sheet, chrome, CRS, 48 dp, contrast | 3, 4, 11, 12, 13, 14, 15, 16 |
| US1.2 AC1.2.1 to AC1.2.9 row lines, times, platform, delay, colour word, cancelled, place, key | 13, 14 |
| US1.3 AC1.3.1 to AC1.3.5 one phrase, wording, names | 9, 10, 15, 16 |
| US1.4 AC1.4.1 to AC1.4.8 panes, loading copy, empty actions, characterisation | 5, 6, 7, 8, 11, 12, 15 |
| NFR1 / NFR3 / NFR7 / NFR10 first paint, last good board, query strings, default request | 7, 8, 11, 12, 14 |

## Out of scope

Saved copy, 15-second poll, Live / Cached / Stale pill, disruption chip, drawing the mode switch and chips, Show more, Earlier strip, pin star, expand row, calling hint, Track train, You're here, Nearby peek, Robolectric UI tests, Compose UI tests (U9), changing Home / worker / Explore, AWS deploy, and changing `docs/kdd/`. Jira and the Unit pull request wait until this Unit's code has landed; this plan does not commit.
