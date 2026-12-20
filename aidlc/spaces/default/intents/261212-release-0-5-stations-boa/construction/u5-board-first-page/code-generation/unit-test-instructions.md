# Unit test instructions: U5 `u5-board-first-page`

How to run this Unit's tests. Every command runs as written from the workspace root (`/home/william/code/personal/2025/uk-rail-tracker`).

## Glossary

| Term | Meaning |
|---|---|
| Domain suite | JUnit 4 tests under `apps/local-timetable/android/domain`. |
| App suite | JUnit 4 unit tests under `apps/local-timetable/android/app` (`testDebugUnitTest`). |
| Characterisation | Tests that pin Nearby, Search, Home and the worker before and after the Station page reshape. |

## Framework and setup

| Item | Value |
|---|---|
| Runner | JUnit 4. `:app` also uses coroutines-test and MockWebServer. No Robolectric. No instrumented tests. |
| Clock | Injected `Europe/London`. Session tests pass `now` on events. |
| Location | Fake provider. Tests assert the board query has no latitude or longitude. |
| Timing | Fake sink. View-model tests do not need a device logcat. |
| Catalogue | In-memory fake `Station` records. Tests do not read the production station catalogue. |

## Commands

| Purpose | Command |
|---|---|
| Runnable now (before Step 1): existing Android suites | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` |
| This Unit's domain tests | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test --tests 'com.ukrailtracker.localtimetable.domain.session.BoardSessionStateDefaultsTest' --tests 'com.ukrailtracker.localtimetable.domain.session.BoardSessionTest' --tests 'com.ukrailtracker.localtimetable.domain.board.RowPhraseBuilderTest' --stacktrace` |
| This Unit's app tests | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :app:testDebugUnitTest --tests 'com.ukrailtracker.localtimetable.ui.station.StationBoardUiStateTest' --tests 'com.ukrailtracker.localtimetable.ui.station.StationBoardViewModelTest' --tests 'com.ukrailtracker.localtimetable.ui.station.BoardRowMapperTest' --tests 'com.ukrailtracker.localtimetable.ui.station.StationBoardRouteTest' --tests 'com.ukrailtracker.localtimetable.ui.station.StationInfoSheetTest' --tests 'com.ukrailtracker.localtimetable.ui.theme.BoardDesignSystemTest' --tests 'com.ukrailtracker.localtimetable.ui.nearby.NearbySearchCharacterisationTest' --tests 'com.ukrailtracker.localtimetable.data.repository.DepartureRepositoryCharacterisationTest' --stacktrace` |
| Full Android suites after the Unit (kept green) | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` |

If a test class lands in a neighbouring package, the build updates only the `--tests` filter for that class; the full-suite command stays as written. Build and Test also runs the full Android suites so neighbouring tests stay green.

## What the tests cover

| Test file | Component | Cases |
|---|---|---|
| `BoardSessionStateDefaultsTest` | C7 defaults and slots | about 5 |
| `BoardSessionTest` | Pane precedence, other-mode, refresh, Tick | about 8 |
| `RowPhraseBuilderTest` | W5 phrases and forbidden tokens | about 8 |
| `StationBoardUiStateTest` | C10 models, sheet fields absent on first view | about 5 |
| `StationBoardViewModelTest` | Open, requests, Tick, timing, failures, distance | about 8 |
| `BoardRowMapperTest` | Two lines, platform, delay, cancelled, place | about 8 |
| `BoardDesignSystemTest` | Contrast, strip width, 48 dp constants | about 5 |
| `StationBoardRouteTest` | One `station/{crs}` builder | about 5 |
| `StationInfoSheetTest` | Sheet fields and map URL present/absent | about 5 |
| `NearbySearchCharacterisationTest` | Nearby and Search lists unchanged | about 5 |

## Expected coverage targets

| Target | Value | Where it is judged |
|---|---|---|
| Every US1.1 to US1.4 behaviour U5 owns | new or characterisation test | This Unit's commands above. |
| Existing Android tests | green | The existing-suite command above. |
| Line coverage | no gate (team carve-out); every changed Android behaviour has a new or characterisation test | NFR6.8. Build and Test checks the full suite. |
| NFR1.5 map plus phrase | 50 ms median, 200 rows, 30 runs | View-model or mapper harness; median noted in `code-summary.md`. |
| NFR1 warm median | recorded once in U6 | This Unit records `cold` debug timings only. |
| AC1.1.5 density | at least 3 full rows on the emulator | Residual; noted with the later NFR1 record. |

## Mocking and stubbing

| Rule | Detail |
|---|---|
| Network | View-model tests use a fake `BoardRepository`. Client tests from U4 stay green. No live server. |
| Clock | Session events carry `now`. The view-model Tick job uses an injected clock. |
| Catalogue | Fake `getByCrs`. `ZZZ` returns miss. |
| Location | Fake fix or no fix. |
| Timing sink | Fake sink; disabled recorder asserts zero writes. |

## Test data management

| Data | Source |
|---|---|
| Synthetic board answers | Built in session and mapper tests from U4 models. |
| Catalogue Stations | Small fakes, including a missing map URL and a trailing-space name if needed. |
| Forbidden chrome tokens | String resources and board/Nearby model dumps in the chrome test. |
