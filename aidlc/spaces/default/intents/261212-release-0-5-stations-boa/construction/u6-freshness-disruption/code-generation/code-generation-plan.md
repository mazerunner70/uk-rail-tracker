# Code generation plan: U6 `u6-freshness-disruption`

## Summary

- Builds: saved-copy first paint, Live / Cached / Stale pill, 15-second poll, last-good-board keep, and a dismissible disruption chip on the U5 Station board.
- Adds: `BoardCacheEntry` (C12 fields `formatVersion`, `crs`, `serviceDate`, `cutover`, `fetchedAt`, `lastOpenedAt`, `answer`); C7 members `Freshness`, `FreshnessView`, `BoardDisruption`, `CacheHit`, `CacheMiss`, `ScreenStarted`, `ScreenStopped`, `ChipDismissed`, `ReadCache`, `WriteCache`, `TouchCache`; session fields `lastGoodAnswer`, `receivedAt`, `fromCache`, `lastRefreshFailed`, `freshness`, `disruption`, `chipVisible`, `screenStarted`, `lastPollAt`; C10 fields `Content.freshness`, `Content.chip`, `Message.freshness`, `Message.chip`, `DisruptionChipState.text`, `DisruptionChipState.closeName`; process-scoped `ChipDismissalStore`; cache files `board-cache/<CRS>.json`.
- Touches: `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/` (`BoardSession`, new `BoardFreshnessPolicy`, new `BoardDisruptionRule`), `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/cache/`, `ui/station/`, `ui/theme/`, `AppContainer.kt`, and new JUnit tests under both modules.
- Tests: about 70 new or extended JUnit 4 cases (policy, disruption agreement, session cache and poll, cache files, view-model timer and first paint, pill and chip models, contrast) plus the existing Android suites kept green.

## Glossary

| Term | Meaning |
|---|---|
| Saved copy | One JSON file per Station under app private files / `board-cache` (C12). |
| Default view | Departures, filter `All`, no window, no second Station. U6 writes only this successful live answer. |
| Default request | `BoardRequest(crs, Departures)` with no `toCrs`, `after`, `before` or `limit`. |
| Live / Cached / Stale | Freshness states. Cached lasts until the first live refresh of this visit completes. |
| ChipDismissalStore | Process-scoped set of Station codes whose chip was closed. Survives leaving and returning to the Station. |
| Unit command | The test command recorded in `unit-test-instructions.md`, run from the workspace root. |

## Ordering and approach

Test-after, one layer at a time (team Testing Posture): data model, then cache and characterisation, then `:domain` policy, disruption rule and session, then the view-model edge, then Compose. "Green" means the layer's JUnit suite passes. The existing Android suite stays green at every layer. Kotlin `kotlin.code.style=official`. Pure rules live in `:domain`; cache files, view model, screen and design system live in `:app`. No new Gradle runtime dependency. No Show more, mode switch, filter chips, Earlier strip, pins, calling points, or AWS deploy. Home, the worker and Explore stay on the legacy board. `DeriveBoardDisruption` stays unchanged.

Sources: U6 `functional-spec.md`, `frontend-components.md`, NFR `performance-design.md`, `security-design.md`, `logical-components.md`, C6, C7, C10, C12, US2.1 to US2.3, AC1.3.6, FR3, and `requirements.md` NFR1, NFR3, NFR5, NFR7. Advisory Functional Design findings R-01 to R-08, NFR Requirements findings R-01 to R-06 and NFR Design findings R-01 to R-03 stay as recorded; this plan settles the build choices they named, without rewriting those design files.

**Build settlements (frozen design, implementable reading):**

| Topic | This build |
|---|---|
| Empty or upcoming-empty saved copy | A valid copy always paints Cached first (AC2.2.2). After projecting the copy against the clock, U5 pane and other-mode rules run on that projection. An empty copy can therefore show NoData or NoMoreToday with the Cached pill until the live answer arrives. |
| NoMoreToday pill and chip | `Message` gains `freshness: FreshnessView?` and `chip: DisruptionChipState?`. NoMoreToday with a good answer keeps the pill and the chip when present. NoData, FirstLoadError and NotReady with no good board show no pill. |
| Chip on cache paint | `BoardDisruptionRule` runs whenever upcoming rows of the active mode are painted: cache hit, first live success, first live failure after a copy, and later refresh. Green means no chip. Dismiss rules stay W7. |
| Dismissal owner | `ChipDismissalStore` lives on `AppContainer` for the process. `ChipDismissed` adds the Station code. A later open of the same Station reads the store. Leaving the Station does not clear it. A new process starts empty. |
| Tick cadence | While the screen is started and a board exists, the view model emits `Tick` every 1 s for age and the 90 s crossing, and the reducer re-projects the last good answer at least once a minute. U5's 5 s "Still loading…" tick stays the first-load case with no copy. |
| Cutover on open | If `board-cache/<CRS>.json` exists, read it first. Use the copy's `cutover` when present to compute current `serviceDate`. Use `0400` only when no answer and no copy supply a cutover. A copy whose `serviceDate` differs is a miss and is deleted. |
| Return within 15 s | Hide stops poll, age and re-project jobs at once. Return within 15 s of the last refresh issues no immediate refresh and restarts the poll timer. Return after more than 15 s starts one refresh at once. Manual refresh starts one refresh and restarts the timer. |
| Cache write | Write a successful live default Departures / `All` answer, including an empty success. Arrivals, other-mode, failure and not-ready never overwrite a good copy. U7 later writes the same default view at any Show more depth. |
| Temp files | Atomic write uses `<CRS>.json.tmp` then rename. The 10-file bound counts only completed `<CRS>.json` copies. A leftover temp file is deleted on the next open or write and is never read as a Station copy. |
| NeonGreen | Reuse the existing `Color.kt` token `NeonGreen` (`0xFF3DDC97`). Live uses it. Cached uses `NeonMuted`. Stale uses `NeonAmber`. Contrast of `NeonGreen` on `NeonBackground` stays at least 4.5:1. |
| Backup residual | Leave the existing `backup_rules.xml` and `data_extraction_rules.xml` as they are. The saved copy is the same timetable payload already shown on the board, with no location. |
| Warm timing | A first paint from a saved copy records `BoardTimingKind.Warm`. A first paint with no copy records `Cold`. NFR1 warm taps need a running process, a saved copy for that Station, and first paint from that copy. |
| Timing types | U4 `BoardTimingRecorder` writes through C8 `BoardTimingSink`. |

## Assumptions

- Step 7 names cache temp files `<CRS>.json.tmp`: C12 requires write-then-rename, and the leftover-temp settlement needs one sibling name that the LRU count ignores.
- Step 11 names process-scoped `ChipDismissalStore` on `AppContainer`: AC2.3.2 keeps dismissal for the process, and a per-visit ViewModel would show the chip again after leaving the Station.

## Steps

### Project structure and production configuration

- [x] **Step 1: Skeleton.** Add no new package, lockfile, Docker, Compose or CI file. New sources live under existing `:domain` and `:app` trees, including `data/cache` for `BoardCache`. Implements NFR6.1, NFR6.2, NFR7.3.
- [x] **Step 2: Test runner readiness.** Run `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` and record that it is green before any change; record the exact Unit command in `unit-test-instructions.md`. Implements NFR6.7, NFR6.8.

### Layer 1: data model (`:domain` C7/C12 and C10 UI types)

- [x] **Step 3: C7, C10 and C12 types.** Add, without renaming U5 members: `Freshness`, `FreshnessView` (`state`, `shortAge`, `spokenAge`, `announce`); `BoardDisruption` (`crs`, `severity`, `cancelledCount`, `delayedCount`, `maxDelayMinutes`); `BoardCacheEntry` (`formatVersion` constant `1`, `crs`, `serviceDate`, `cutover`, `fetchedAt`, `lastOpenedAt`, `answer`); events `CacheHit`, `CacheMiss`, `ScreenStarted`, `ScreenStopped`, `ChipDismissed`; effects `ReadCache`, `WriteCache`, `TouchCache`; session fields `lastGoodAnswer`, `receivedAt`, `fromCache`, `lastRefreshFailed`, `freshness`, `disruption`, `chipVisible`, `screenStarted`, `lastPollAt`. Add `Content.freshness`, `Content.chip`, `Message.freshness`, `Message.chip`, and `DisruptionChipState` (`text`, `closeName`). Implements C7, C10, C12, AC2.1.3, AC2.2.1, AC2.3.1.
- [x] **Step 4: Data model tests.** New `BoardCacheEntryTest` and extend `BoardSessionStateDefaultsTest` / `StationBoardUiStateTest`: format version `1`; open defaults keep U5 slots and leave freshness null until a board exists; `Message` can carry pill and chip for NoMoreToday; `DisruptionChipState` close name is `Dismiss disruption`. Run `:domain:test` and `:app:testDebugUnitTest`. Verifies AC2.2.3, AC2.3.1, AC1.3.6.

### Layer 2: cache files and disruption characterisation (`:app`)

- [x] **Step 5: Characterise DeriveBoardDisruption.** Pin today's thresholds before `BoardDisruptionRule` is written: empty is green; any cancellation is red; max delay ≥ 15 is red; `delayedCount * 2 >= upcomingCount` is red; any delay is amber. Do not change Home's derivation. Implements AC2.3.1, NFR6.6, ADR-011.
- [x] **Step 6: Characterisation tests.** New `DeriveBoardDisruptionCharacterisationTest` covering those thresholds, plus keep existing Home/worker/Explore characterisation green. Run `:app:testDebugUnitTest`. Verifies AC2.3.1, NFR4.1.
- [x] **Step 7: BoardCache.** New `BoardCache` taking a storage directory under app private files / `board-cache`, with no Room type. Read, write, miss-delete, touch, and LRU of 10. Write temp `<CRS>.json.tmp` then rename. Corrupt, truncated, old-format, CRS mismatch or other-service-day file is a miss and is deleted. Stored JSON keys are the C12 set only. Implements W6, AC2.2.1, AC2.2.3, AC2.2.5, AC2.2.6, NFR5.1, NFR5.2, NFR5.4, NFR7.1.
- [x] **Step 8: Cache tests.** New `BoardCacheTest`: round-trip; empty success overwrite; failure leaves previous file; corrupt/truncated/old-format/other-day miss and delete; directory is not the Room database directory; JSON keys are C12 only; 11th Station evicts least recently opened; rewrite of the same Station keeps the count; leftover temp is deleted and ignored by LRU; disk-full rename keeps the previous file. Timed read-plus-project of a synthetic default-view answer of up to 200 trains, 30 runs, median under 50 ms, recorded in test notes. Run `:app:testDebugUnitTest`. Verifies AC2.2.1, AC2.2.3, AC2.2.5, AC2.2.6, NFR1.6, NFR3.4, NFR7.1.

### Layer 3: business logic (`:domain`)

- [x] **Step 9: Policy, disruption rule and BoardSession.** Implement `BoardFreshnessPolicy.choose` (Cached, then Stale, else Live; exactly 90 s is Live; 90 s + 1 ms is Stale; negative age clamps to 0; short and spoken age). Implement `BoardDisruptionRule` over upcoming `BoardRowModel` rows of the active mode; Deactivated counts as cancelled. Extend `BoardSession.reduce`: `Opened` emits `ReadCache`; `CacheHit` paints Cached, projects against the clock, applies U5 pane and other-mode rules, derives the chip, emits `LoadBoard` and `TouchCache`; `CacheMiss` emits `LoadBoard` and Loading; first live success replaces the copy, writes default-view cache, derives the chip, chooses Live unless age exceeds 90 s; first live failure after a copy keeps rows, Stale, age from `fetchedAt`, and still derives the chip; refresh failure keeps last good board; `Tick` updates age, crosses 90 s, and re-projects at least once a minute; `ChipDismissed` hides the chip; `ScreenStarted` / `ScreenStopped` set `screenStarted` and `lastPollAt`. Keep a new board's rows, pill, chip and dismissed flag. Inject clock values only from events. Implements W1 to W8, AC2.1.2 to AC2.1.9, AC2.2.2, AC2.2.4, AC2.3.1, AC2.3.2, NFR1.4, NFR3.1 to NFR3.3, NFR10.1.
- [x] **Step 10: Domain tests.** New `BoardFreshnessPolicyTest` (90 s Live, 90 s + 1 ms Stale, age units, clamp), `BoardDisruptionRuleTest` (agreement with characterised thresholds, Deactivated as cancelled, empty green), and extended `BoardSessionTest` (cache hit paints Cached before live completes; miss is Loading; first live fail after copy is Stale with rows; empty copy follows U5 panes with Cached pill; chip derived on cache paint; Tick re-projects a past train after 60 s; dismiss hides chip; keep-across-refresh drops a gone key). Run `:domain:test`. Verifies AC2.1.3 to AC2.1.6, AC2.1.8, AC2.1.9, AC2.2.2, AC2.2.4, AC2.3.1, AC2.3.2.

### Layer 4: view-model request edge (`:app`)

- [x] **Step 11: StationBoardViewModel and wiring.** Catalogue miss stays NotFound with no cache read and no board request. Hit: reduce `Opened`, execute `ReadCache` / `LoadBoard` / `WriteCache` / `TouchCache`. Cache write, chip derivation and location lookup never hold first paint. Own the 1 s age Tick, 15 s poll, and hide-stop. Return within 15 s: no immediate refresh. Return after more than 15 s: one refresh. Manual refresh: one request and timer restart. In-flight skip. Poll and refresh send `crs` and `mode` only. Wire `AppContainer` cache directory (`filesDir/board-cache`, outside the Room database directory) and `ChipDismissalStore`. Record warm or cold `tap_to_first_board`. Implements W1 to W3, NFR1.1, NFR1.3 to NFR1.5, NFR1.7, NFR6.3, NFR6.4, NFR7.2, NFR8.1.
- [x] **Step 12: View-model tests.** Extend `StationBoardViewModelTest` with a fake cache, suspending repository, fake dismissal store and virtual time: copy paints Cached and one repository call before the repository finishes; no copy is Loading; delayed cache write still paints; delayed location lookup still paints; poll interval in 12–18 s; after 120 s hidden, repository call count stays put; in-flight skip; failed tick marks Stale and next due tick retries; return within 15 s issues no immediate refresh; return after more than 15 s starts one refresh; query strings carry `crs` and `mode` only; dismissal survives a new ViewModel for the same process; disabled recorder writes nothing; no `lat` / `lon` on the query or cache JSON. Run `:app:testDebugUnitTest`. Verifies AC2.1.1, AC2.1.2, AC2.1.7, AC2.2.2, AC2.3.2, NFR1.1, NFR1.3 to NFR1.5, NFR1.7, NFR7.2, NFR8.1.

### Layer 5: frontend (`:app` Compose)

- [x] **Step 13: Pill, chip and screen.** Draw `FreshnessPill` in the header row: `Live · 12 s` / `Cached · 2 h` / `Stale · 3 min`. Accessible names keep "ago". `DisruptionChip` copy `Disruption affecting <catalogue name or CRS>`, close name `Dismiss disruption`, 48 dp close target. Pill on Content and on NoMoreToday with a good answer. Subtitle ellipsises. Late chip does not move the first visible row (row keys stay stable). Screen reports started/stopped so poll stops when hidden. Implements W4, W7, W8, AC1.3.6, AC2.1.8, AC2.3.1 to AC2.3.3, NFR2.1, NFR2.2, NFR9.1.
- [x] **Step 14: Frontend tests.** New `FreshnessPillTest` / `DisruptionChipTest` and extend `BoardDesignSystemTest` / `StationBoardUiStateTest`: visible text includes the state word; spoken age keeps "ago"; close name; NoData hides the pill; NoMoreToday with a good answer keeps the pill; `NeonGreen` contrast on `NeonBackground` at 4.5:1; announcement event on Stale and on Live; poll does not emit a focus-move event. No Robolectric. Run `:app:testDebugUnitTest`. Verifies AC1.3.6, AC2.1.8, AC2.3.1, AC2.3.2, NFR2.1, NFR2.2, NFR9.1.

### Environment, documentation and traceability

- [x] **Step 15: Existing Android suite.** After the layers, `:domain:test` and `:app:testDebugUnitTest` stay green. Existing CI already runs those tasks on android paths. No new dependency. Implements NFR6.5, NFR6.7, NFR6.8.
- [x] **Step 16: Documentation, NFR1 record and traceability.** After the build, write `code-summary.md`, `source-manifest.json` and `traceability.json` for this Unit. Take the one-off NFR1 emulator record: process already running, saved copy present, at least 5 warm taps, median ≤ 1000 ms from `BoardTiming`, with AVD, API level and Logcat excerpt. Cold numbers informational. Visible 3-to-6 row count is noted with that record. AC2.3.3 rendering and TalkBack focus stay residuals. Jira and the Unit pull request wait until this Unit's code has landed.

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
| US2.1 AC2.1.1 to AC2.1.9 poll, freshness, last good board, keep, age, clock re-projection | 3, 4, 9, 10, 11, 12, 13, 14 |
| US2.2 AC2.2.1 to AC2.2.6 saved copy write, first paint, miss-delete, clock project, LRU, isolation | 3, 4, 7, 8, 9, 10, 11, 12 |
| US2.2 AC2.2.7 warm median | 16 |
| US2.3 AC2.3.1 to AC2.3.3 chip, dismiss, scroll anchor | 5, 6, 9, 10, 11, 12, 13, 14 |
| US1.3 AC1.3.6 announcements and focus | 9, 10, 13, 14 |
| NFR1 / NFR3 / NFR5 / NFR7 first paint, poll, cache isolation, query strings | 7, 8, 11, 12, 16 |

## Out of scope

Show more, mode switch, filter chips, Earlier strip, pin star, expand row, calling hint, Track train, You're here, Nearby peek, Robolectric UI tests, Compose UI tests (U9), changing Home / worker / Explore, changing `DeriveBoardDisruption`, AWS deploy, and changing `docs/kdd/`. Jira and the Unit pull request wait until this Unit's code has landed; this plan does not commit.
