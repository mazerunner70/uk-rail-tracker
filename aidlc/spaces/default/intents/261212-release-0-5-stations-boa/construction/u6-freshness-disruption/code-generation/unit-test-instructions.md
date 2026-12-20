# Unit test instructions: U6 `u6-freshness-disruption`

How to run this Unit's tests. Every command runs as written from the workspace root (`/home/william/code/personal/2025/uk-rail-tracker`).

## Glossary

| Term | Meaning |
|---|---|
| Domain suite | JUnit 4 tests under `apps/local-timetable/android/domain`. |
| App suite | JUnit 4 unit tests under `apps/local-timetable/android/app` (`testDebugUnitTest`). |
| Characterisation | Tests that pin `DeriveBoardDisruption` before `BoardDisruptionRule` is written, and that Home, the worker and Explore stay on the legacy board. |

## Framework and setup

| Item | Value |
|---|---|
| Runner | JUnit 4. `:app` also uses coroutines-test and MockWebServer. No Robolectric. No instrumented tests. |
| Clock | Injected `Europe/London`. Session tests pass `now` on events. View-model poll uses virtual time. |
| Cache | Temp directory under the test's working files. Constructor takes that directory. Tests assert it is not the Room database directory. |
| Dismissal | Fake or real `ChipDismissalStore` held for the process of the test. |
| Timing | Fake sink. View-model tests do not need a device logcat. |
| Catalogue | In-memory fake `Station` records. Tests do not read the production station catalogue. |

## Commands

| Purpose | Command |
|---|---|
| Runnable now (before Step 1): existing Android suites | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` |
| This Unit's domain tests | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test --tests 'com.ukrailtracker.localtimetable.domain.session.BoardSessionStateDefaultsTest' --tests 'com.ukrailtracker.localtimetable.domain.session.BoardSessionTest' --tests 'com.ukrailtracker.localtimetable.domain.session.BoardFreshnessPolicyTest' --tests 'com.ukrailtracker.localtimetable.domain.session.BoardDisruptionRuleTest' --tests 'com.ukrailtracker.localtimetable.domain.session.BoardCacheEntryTest' --stacktrace` |
| This Unit's app tests | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :app:testDebugUnitTest --tests 'com.ukrailtracker.localtimetable.ui.station.StationBoardUiStateTest' --tests 'com.ukrailtracker.localtimetable.ui.station.StationBoardViewModelTest' --tests 'com.ukrailtracker.localtimetable.ui.station.FreshnessPillTest' --tests 'com.ukrailtracker.localtimetable.ui.station.DisruptionChipTest' --tests 'com.ukrailtracker.localtimetable.ui.theme.BoardDesignSystemTest' --tests 'com.ukrailtracker.localtimetable.data.cache.BoardCacheTest' --tests 'com.ukrailtracker.localtimetable.domain.usecase.DeriveBoardDisruptionCharacterisationTest' --tests 'com.ukrailtracker.localtimetable.data.repository.DepartureRepositoryCharacterisationTest' --stacktrace` |
| Full Android suites after the Unit (kept green) | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` |

If a test class lands in a neighbouring package, the build updates only the `--tests` filter for that class; the full-suite command stays as written. Build and Test also runs the full Android suites so neighbouring tests stay green.

## What the tests cover

| Test file | Component | Cases |
|---|---|---|
| `BoardCacheEntryTest` | C12 fields and format version | about 5 |
| `BoardFreshnessPolicyTest` | Cached / Stale / Live, 90 s boundary, age text | about 8 |
| `BoardDisruptionRuleTest` | upcoming-row thresholds and agreement | about 6 |
| `BoardSessionTest` | cache hit/miss, last good board, Tick, chip, dismiss | about 8 |
| `BoardCacheTest` | atomic write, miss-delete, LRU, isolation, timing harness | about 8 |
| `DeriveBoardDisruptionCharacterisationTest` | today's Home thresholds | about 5 |
| `StationBoardViewModelTest` | cache-aside paint, poll, hide, return, query strings | about 8 |
| `FreshnessPillTest` | visible text, spoken age, announcements | about 5 |
| `DisruptionChipTest` | copy, close name, absent when green or dismissed | about 5 |
| `BoardDesignSystemTest` | NeonGreen contrast and 48 dp close target | about 5 |

## Expected coverage targets

| Target | Value | Where it is judged |
|---|---|---|
| Every US2.1 to US2.3 behaviour U6 owns, plus AC1.3.6 | new or characterisation test | This Unit's commands above. |
| Existing Android tests | green | The existing-suite command above. |
| Line coverage | no gate (team carve-out); every changed Android behaviour has a new or characterisation test | NFR6.7. Build and Test checks the full suite. |
| NFR1.6 cache read plus project | 50 ms median, up to 200 trains, 30 runs | Cache harness; median noted in `code-summary.md`. |
| NFR1.2 warm median | 1 s, at least 5 warm taps, saved-copy first paint | One-off emulator record in `code-summary.md`. |
| AC2.3.3 rendering / TalkBack focus | residual | Noted with the NFR1 record. |

## Mocking and stubbing

| Rule | Detail |
|---|---|
| Network | View-model tests use a fake `BoardRepository`. Cache tests do not call the network. No live server. |
| Clock | Session events carry `now`. The view-model Tick and poll jobs use an injected clock and virtual time. |
| Cache | Fake `BoardCache` in view-model tests; real files in `BoardCacheTest`. |
| Catalogue | Fake `getByCrs`. Chip text uses the catalogue name, else the CRS. |
| Location | Fake fix or delayed fix. Tests assert the board query and cache JSON have no latitude or longitude. |
| Timing sink | Fake sink; disabled recorder asserts zero writes. |
| Dismissal | Process-scoped store. A second ViewModel in the same test process still sees the dismissal. |

## Test data management

| Data | Source |
|---|---|
| Synthetic board answers | Built in session, cache and mapper tests from U4 models. The NFR1.6 harness uses up to 200 trains. |
| Saved copies | Written by `BoardCache` in cache tests, or supplied by the fake cache in view-model tests. |
| Corrupt / truncated / old-format / other-day files | Written by the cache test into the temp directory. |
| Characterisation boards | Synthetic `DepartureBoard` values matching today's Home thresholds. |
