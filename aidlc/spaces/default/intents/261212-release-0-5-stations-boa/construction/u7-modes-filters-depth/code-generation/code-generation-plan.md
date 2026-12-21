# Code generation plan: U7 `u7-modes-filters-depth`

## Summary

- Builds: Departures and Arrivals, the filter chips, Show more depth, the Earlier strip, the pin star, expanded calling points, Track train, and the calling hint on the U6 Station board.
- Touches: `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/` (new `BoardPagePlanner`, changed `BoardSession`), `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/` (`ui/station/`, `ui/theme/BoardDesignSystem.kt`, `ui/navigation/AppNavHost.kt`, `ui/search/`, `data/local/datastore/FavouritesStore.kt`, `AppContainer.kt`), and new JUnit tests under both modules.
- Tests: about 90 new or extended JUnit 4 cases (planner windows and merge, session paging and filters, FavouritesStore order, view-model fan-out and calling points, MockWebServer one-`toCrs` privacy, mode/chip/strip/pin/expand models) plus the existing Android suites kept green.

## Glossary

| Term | Meaning |
|---|---|
| Page count `k` | How many upcoming pages of 10 the current view has asked for. Open starts at `k = 1`. |
| Strip page count `s` | How many 60-minute Earlier pages are open. Collapsed is `s = 0`. |
| Default view | Departures, filter `All`, the upcoming window, at any Show more depth. |
| Upcoming window | `after` is now at minute resolution, `limit` is `10 * k`. |
| Fan-out | One `/board` request per favourite, each with that favourite as `toCrs`. |
| Merged answer | The union of fan-out answers, de-duplicated by row key, in effective-time order. |
| Default cache write | A successful live default-view answer at any Show more depth. |
| Unit command | The test command recorded in `unit-test-instructions.md`, run from the workspace root. |

## Ordering and approach

Test-after, one layer at a time (team Testing Posture): data model, then FavouritesStore and request characterisation, then `:domain` planner and session, then the view-model edge, then Compose. "Green" means the layer's JUnit suite passes. The existing Android suite stays green at every layer. Kotlin `kotlin.code.style=official`. Pure rules live in `:domain`; FavouritesStore, the view model, screen, picker and design system live in `:app`. No new Gradle runtime dependency. No You're here, Nearby peek, Robolectric UI tests, Home / worker / Explore board changes, or AWS deploy. `BoardProjector`, `ServiceDayClock`, `BoardRepository`, `BoardCache` and `DeriveBoardDisruption` stay as landed. The API client already sends `mode`, `toCrs`, `after`, `before` and `limit`; this Unit uses that request shape rather than changing C1 to C4.

Sources: U7 `functional-spec.md` and `frontend-components.md`, C6, C7, C10, C11, C12, US3.1 to US3.8, FR2.1 to FR2.11, FR5.1 to FR5.3, FR6.3, and U5 / U6 functional specs for the landed board. Advisory Functional Design findings R-01 to R-08 stay as recorded; this plan settles the build choices they named, without rewriting those design files.

**Build settlements (frozen design, implementable reading):**

| Topic | This build |
|---|---|
| Mode-switch fill (R-01) | A held good answer for the new mode fills the current page when it has `10 * k` upcoming rows of that mode, or `hasMoreAfter` is false. Only then does the switch show it at once and skip the request. Otherwise one page is requested and held rows show meanwhile. |
| Toward ★ merge (R-02) | Draw the first `10 * k` unique rows of the merge. Show more when the merge is longer than `10 * k` or any contributing answer still has later rows. Hide Show more and show "Showing the first rows" when any contributing answer is ceiling-cut (`ceilingCut` or `appliedLimit` below the requested limit). The strip merge uses the same rule, with no `10 * k` draw cap: every unique strip row of the open window is drawn. |
| Calling at tap (R-03) | `CallingAtTapped` emits `OpenCallingAtPicker` and leaves the active filter unchanged. `StationBoardViewModel` publishes that one-shot; the route host navigates to the picker. `CallingAtPicked` is the only path that sets `Calling at <Station>`. Backing out leaves the previous filter. |
| Other-mode ask (R-04) | The NoMoreToday mention and the NoData check ask the planner's first upcoming page of the other mode: `after` now, `limit` 10, no `toCrs`. U5 `provenEmpty` still uses rows, `earlierCount` and the paging flags, so a first page with no upcoming rows is not treated as NoData when earlier rows or those flags exist. |
| Dimmed chips (R-05) | In Arrivals, dimmed `Toward ★` and `Calling at…` ignore taps and do not change the filter. Unavailable `Toward ★` in Departures stays tappable and only shows the pin hint. |
| Fan-out wait (R-06) | A Toward ★ plan waits until every request of that plan has succeeded or failed, then merges the successes and applies the partial-failure or all-fail rule. |
| Strip Hide (R-07) | Hide collapses the strip, sets `s = 0`, and drops the loaded strip rows from the painted list. The next refresh asks only the upcoming window. |
| Chip names (R-08) | Accessible names: `All, selected` / `All`; `Toward favourites` / `Toward favourites, selected`; idle `Calling at…`; plus the names already listed in `frontend-components.md`. |
| First live request | After the saved-copy read, the live load is the planner's first upcoming page: `BoardRequest(crs, Departures, after=now, limit=10)`. U5/U6 tests that expected an uncapped `crs`+`mode` request are updated to this shape. |
| Default view after paging | `isDefaultView` is Departures and `All` at any `k`. Arrivals, `Next 60 min`, `Toward ★`, `Calling at…` and every strip answer never write the saved copy. |
| Keep `filter` field | U5 `BoardSessionState.filter` stays `"All"` as the landed slot. U7 adds `filterKind`, `callingAtCrs` and the other C7 fields beside it. |
| `load()` helper | Every U7 `LoadBoard` carries a planned `BoardRequest`. The uncapped `BoardRequest(crs, mode)` helper is retired for this board. |
| Picker route | New route `calling-at/{fromCrs}` reuses Station search. A pick of `fromCrs` is refused. Any other pick writes `pending_calling_at_crs` on the Station back-stack entry and pops. Existing Search, Nearby and favourite pickers keep today's navigation. |
| Track train | Sets `board_reset_on_return` on the Station entry, then opens `explore/route/train/{serviceGuid}`. The next Station enter is a new visit. The picker never sets that flag. |
| Favourites migration | Until the first toggle writes the ordered key, the old set is read once alphabetically. Old `getFavourites` / `favouritesFlow` stay alphabetical. A new pin is newest-first on the ordered accessors only. `add` / `remove` / `replaceAll` keep both keys in step. |
| Placeholders | A chip, Show more, strip open or unfilled mode request that needs the network shows placeholder rows in the body and does not jump to FilterEmpty or NoMoreToday. |
| Ceiling copy | When the ceiling cuts a window, Show more hides and the board says "Showing the first rows". |
| Calling hint names | Format "via A, B" with catalogue names, or the CRS when the name is missing. Empty hint omitted. No `/service` fetch for the hint. |
| Expand identity | Expand and Track train use `serviceGuid` and `runDate`. A cancelled row has no chevron, does not expand, and Track train is disabled. |
| S107 | Adding `FavouritesStore` to `StationBoardViewModel` keeps the existing factory. The landed 8-parameter finding is not rewritten in this Unit. |

## Steps

### Project structure and production configuration

- [ ] **Step 1: Skeleton.** Add no new package, lockfile, Docker, Compose or CI file. New sources live under existing `:domain` (`BoardPagePlanner`) and `:app` trees, including `ui/search` for the Calling at picker. Implements FR5.1, NFR6.1, NFR6.2.
- [ ] **Step 2: Test runner readiness.** Run `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` and record that it is green before any change; record the exact Unit command in `unit-test-instructions.md`. Implements NFR6.7, NFR6.8.

### Layer 1: data model (`:domain` C7 and C10 UI types)

- [ ] **Step 3: C7 and C10 types.** Add, without renaming U5 or U6 members: `BoardFilter`, `PlanPurpose`, `ExpandStatus`, `ExpandState`, `ChipState`, `StripState`, `PinState`; events `FilterChanged`, `CallingAtTapped`, `CallingAtPicked`, `CallingAtCleared`, `ShowMore`, `StripToggled`, `ShowEarlier`, `PinToggled`, `FavouritesChanged`, `RowToggled`, `CallingPointsRetry`; effects `WriteFavourites`, `NavigateExplore`, `OpenCallingAtPicker`; session fields `filterKind`, `callingAtCrs`, `pageCount`, `stripPageCount`, `stripExpanded`, `lastGoodByMode`, `inFlightIds`, `planPurpose`, `expansions`, `favouriteNote`, `ceilingNote`, `pinned`, `orderedFavourites`. Add `Content` fields `mode`, `chips`, `strip`, `pin`, `showMore`, `expansions`, `favouriteNote`, `ceilingNote`; `Message` FilterEmpty kinds; `BoardRowUi` calling hint, chevron, expand and Arrivals line-one fields; `HeaderState` pin. Implements C7, C10, AC3.1.4, AC3.2.1, AC3.5.1.
- [ ] **Step 4: Data model tests.** New `BoardSessionU7DefaultsTest` and extend `BoardSessionStateDefaultsTest` / `StationBoardUiStateTest`: open defaults `filterKind = All`, `pageCount = 1`, `stripPageCount = 0`, strip collapsed, no expansion; `Content` can carry chips, strip, pin and notes; cancelled `BoardRowUi` has no chevron; FilterEmpty kinds exist beside NoMoreToday. Run `:domain:test` and `:app:testDebugUnitTest`. Verifies AC3.1.4, AC3.4.2, AC3.7.3.

### Layer 2: favourites store and request characterisation (`:app`)

- [ ] **Step 5: Characterise FavouritesStore and landed requests.** Pin today's alphabetical `favouritesFlow` / `getFavourites`, `toggle` add and remove, and Home / commute reads of that set. Pin that U6 live `LoadBoard` still sends `crs` and `mode` only, and that `CallingPointsLoaded` is a no-op. Do not change Home, the worker or Explore. Implements AC3.5.2, NFR6.6.
- [ ] **Step 6: Characterisation tests.** New `FavouritesStoreCharacterisationTest` and extend `StationBoardViewModelTest` / `BoardSessionTest` for the landed uncapped request and the no-op calling-points event. Keep Nearby / Search / Home characterisation green. Run `:app:testDebugUnitTest` and `:domain:test`. Verifies AC3.3.4, AC3.5.2.
- [ ] **Step 7: Ordered FavouritesStore.** Add `orderedFavouritesFlow` and `getOrderedFavourites()` newest-first. Write the ordered key on the first toggle. Until then read the old set once alphabetically. Keep old accessors alphabetical. Keep `add`, `remove` and `replaceAll` writing both keys. No second store. Implements W6, AC3.5.2, C11, ADR-010.
- [ ] **Step 8: FavouritesStore tests.** Extend or replace the characterisation suite with `FavouritesStoreTest`: old set loads with no loss alphabetically; first toggle writes newest-first; unpin keeps remaining order; old accessors stay alphabetical; `replaceAll` stays compatible with debug seeding. Run `:app:testDebugUnitTest`. Verifies AC3.5.1, AC3.5.2.

### Layer 3: business logic (`:domain`)

- [ ] **Step 9: BoardPagePlanner.** New pure `BoardPagePlanner.plan` and `merge`. Windows follow the request table: `All` / `Calling at` / `Toward ★` use `after` now and `limit` `10 * k`; `Next 60 min` uses `after` now and exclusive `before` now+61, or the cutover when earlier, with no `limit`; strip pages use `after` now−60s clamped to the service-day start and `before` now. Fan-out is one request per chosen favourite, this Station excluded, at most 5, ordered newest-first. Cap is 5 per window and up to 10 per refresh with the strip open. `merge` de-duplicates by row key, orders by effective time, draws the first `10 * k` upcoming unique rows, and combines `hasMoreAfter`, `ceilingCut` and `appliedLimit` as the settlement table. Clock values come from `ServiceDayClock` wall-clock minutes. Implements W1, W3, W5, W7, AC3.2.2, AC3.2.3, AC3.4.3, AC3.6.2, AC3.6.3, AC3.6.5, ADR-019.
- [ ] **Step 10: Planner tests.** New `BoardPagePlannerTest`: first page `limit` 10; Show more `limit` 20; Next 60 now+60 in and now+61 out; cutover caps Next 60; strip `[now−60, now)`; second strip page widens the same request; Toward ★ at most 5 and this Station excluded; merge de-dup and first 10 of union; ceiling cut hides Show more; request cap 5 / 10; fixture cases for AC3.1.1, AC3.1.6, AC3.2.3, AC3.4.5 to AC3.4.8. Run `:domain:test`. Verifies those ACs and ADR-019.
- [ ] **Step 11: BoardSession U7.** Fill paging and pins slots. `Opened` still reads cache first; the live load is a planner plan. `ModeChanged` keeps `All` or `Next 60 min`, resets Toward ★ / Calling at on Arrivals, collapses the strip, and uses the fill test of `10 * k` or `hasMoreAfter` false. Filter, Show more, strip Show / Hide / Show earlier, pin, Calling at pick / clear, expand and calling-points retry reduce as W2 to W8. A chip, Show more, strip or unfilled mode plan shows Loading placeholders. Toward ★ waits for every in-flight id. Partial fan-out failure merges the others, marks Stale and sets the failed-count note; all fail keeps the last good board. Filter-empty panes never show No more today. Cache write stays default Departures / `All` at any `k`. Refresh re-asks current `k`, filter, mode and strip `s`, keeps expansions and does not re-fetch loaded calling points. A cancelled expanded row collapses. Inject clock values only from events. Keep U6 poll, freshness, cache and chip members. Implements W1 to W10, AC3.1.1 to AC3.8.2, FR2.11, C12.
- [ ] **Step 12: Session tests.** Extend `BoardSessionTest`: first live request is `after` now `limit` 10; filled other-mode page skips the request; unfilled switch requests one page; Arrivals resets Departures-only filters; Next 60 stays across mode switch and collapses the strip; Show more raises `k`; Next 60 has no Show more; Calling at tap does not change the filter; same-Station pick is refused; Hide resets `s`; Toward ★ merge wait and partial failure; FilterEmpty copy; default-view cache write after Show more; expand loading / fail / retry / second tap while loading; refresh keeps depth, strip and expansions; return-reset defaults. Run `:domain:test`. Verifies AC3.1.3 to AC3.1.8, AC3.2.1 to AC3.2.6, AC3.3.1, AC3.4.2 to AC3.4.4, AC3.4.9, AC3.6.1 to AC3.6.4, AC3.7.1 to AC3.7.3, AC3.7.5.

### Layer 4: view-model request edge (`:app`)

- [ ] **Step 13: StationBoardViewModel, picker and Track train.** Execute every planned `LoadBoard`, including fan-out, and feed each result as `BoardLoaded`. Read ordered favourites on open and on store change. Execute `WriteFavourites`, `LoadCallingPoints`, `OpenCallingAtPicker` and `NavigateExplore`. Apply `pending_calling_at_crs` on resume and clear it. On `board_reset_on_return`, reset the session to a new visit and clear the flag. Catalogue miss stays NotFound. Keep U6 cache, poll, 1 s Tick, hide-stop and dismissal. Wire `AppContainer` `FavouritesStore`. Add picker route `calling-at/{fromCrs}`; refuse this Station; existing Search entries stay unchanged. Track train sets the reset flag then opens the existing explore train route. Implements W1, W4, W6, W8, W10, AC3.3.1, AC3.3.4, AC3.5.1, AC3.7.4, AC3.7.6, C11.
- [ ] **Step 14: View-model tests.** Extend `StationBoardViewModelTest` with a fake FavouritesStore, suspending repository and virtual time: first live request carries `after` and `limit` 10; chip and Show more send the planned window; Toward ★ issues one request per favourite with one `toCrs` each; strip open adds the strip plan; poll re-issues the current plan; calling-points load on first expand and not on refresh of a loaded row; picker result sets Calling at; back without a pick keeps the previous filter; pin toggles once; reset-on-return restores Departures / `All`. New MockWebServer cases assert no request carries more than one favourite and no favourites body. Update landed U5/U6 tests that expected an uncapped board request. Run `:app:testDebugUnitTest`. Verifies AC3.2.4, AC3.3.1, AC3.3.4, AC3.5.1, AC3.5.3, AC3.6.5, AC3.7.2, AC3.7.5, AC3.7.6.

### Layer 5: frontend (`:app` Compose)

- [ ] **Step 15: Mode switch, chips, strip, pin, expand and hint.** Draw `ModeSwitch`, `ChipRow`, `EarlierStrip` and the header pin star in `BoardDesignSystem`. Section order stays Header, ModeControl, Chips, Freshness, DisruptionChip, strip, rows. Dimmed Departures-only chips ignore taps. Unavailable Toward ★ shows the pin hint. Calling at active label and close mark. Collapsed strip count rules, Show earlier, empty hour and cutover copy. Show more and ceiling note. Filter-empty panes with Show all or Clear filter. Row calling hint, chevron, expansion, Loading stops, Couldn't load stops, Track train and disabled Alert. Arrivals line one uses arrival time, expected delay, "from …" and platform. NoData still hides mode, chips and freshness. Placeholders while a filter, Show more, strip or mode request runs. Controls at least 48 dp. Accessible names include the R-08 chip names. Implements W2 to W9, AC1.1.2, AC1.3.5, AC1.4.4, AC3.1.2, AC3.2.5, AC3.4.1 to AC3.4.4, AC3.5.1, AC3.7.1 to AC3.7.4, AC3.8.1, AC3.8.2.
- [ ] **Step 16: Frontend tests.** New `ModeSwitchTest` / `ChipRowTest` / `EarlierStripTest` / `PinStarTest` / `CallingPointsPaneTest` and extend `BoardDesignSystemTest` / `StationBoardUiStateTest` / `BoardRowMapperTest` / `StationBoardRouteTest`: mode names and selected state; chip names including All, Toward ★ and idle Calling at; dimmed chips do not change the filter; Next 60 name `Next 60 minutes`; unavailable Toward ★ name; strip collapsed counts and Toward ★ no-count; Now divider model; pin names and messages; calling hint "via A, B" and omitted when empty; cancelled row has no chevron; FilterEmpty copy; NoData hides mode and chips; picker route builder and Search characterisation. No Robolectric. Run `:app:testDebugUnitTest`. Verifies AC1.3.5, AC3.1.2, AC3.2.5, AC3.3.4, AC3.4.2, AC3.5.1, AC3.6.1, AC3.7.3, AC3.8.1, AC3.8.2.

### Environment, documentation and traceability

- [ ] **Step 17: Existing Android suite.** After the layers, `:domain:test` and `:app:testDebugUnitTest` stay green. Existing CI already runs those tasks on android paths. No new dependency. Home, the worker and Explore stay on the legacy board. Implements NFR6.5, NFR6.7, NFR6.8.
- [ ] **Step 18: Documentation and traceability.** After the build, write `code-summary.md`, `source-manifest.json` and `traceability.json` for this Unit. TalkBack names, 48 dp targets and scroll anchoring stay residual or U9. U7 does not take a new NFR1 emulator record. Jira and the Unit pull request wait until this Unit's code has landed.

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
| US3.1 AC3.1.1 to AC3.1.8 mode switch, Arrivals rows, fill, reset, midnight upcoming | 3, 4, 9, 10, 11, 12, 15, 16 |
| US3.2 AC3.2.1 to AC3.2.6 chips, Show more, Next 60, placeholders, filter-empty | 3, 4, 9, 10, 11, 12, 13, 14, 15, 16 |
| US3.3 AC3.3.1 to AC3.3.4 Calling at picker, public calls, persist, result contract | 3, 5, 6, 11, 12, 13, 14, 15, 16 |
| US3.4 AC3.4.1 to AC3.4.9 Earlier strip, midnight, cutover, refresh | 3, 4, 9, 10, 11, 12, 15, 16 |
| US3.5 AC3.5.1 to AC3.5.3 pin star, ordered store, no upload | 3, 5, 6, 7, 8, 11, 12, 13, 14, 15, 16 |
| US3.6 AC3.6.1 to AC3.6.5 Toward ★, five latest, merge, partial fail, poll cap | 9, 10, 11, 12, 13, 14, 15, 16 |
| US3.7 AC3.7.1 to AC3.7.6 expand, calling points, Track train, reset on return | 3, 4, 11, 12, 13, 14, 15, 16 |
| US3.8 AC3.8.1 to AC3.8.2 calling hint | 15, 16 |
| FR2.11 / C12 keep depth and default-view cache write | 11, 12, 13, 14 |

## Out of scope

You're here, Nearby peek, Robolectric UI tests, Compose UI tests (U9), changing Home / worker / Explore, changing `DeriveBoardDisruption`, changing `BoardProjector` / `ServiceDayClock` / `BoardRepository` / `BoardCache`, AWS deploy, and changing `docs/kdd/`. Jira and the Unit pull request wait until this Unit's code has landed; this plan does not commit.
