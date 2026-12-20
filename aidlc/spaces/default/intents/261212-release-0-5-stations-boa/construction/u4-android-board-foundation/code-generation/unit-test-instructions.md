# Unit test instructions: U4 `u4-android-board-foundation`

How to run this Unit's tests. Every command runs as written from the workspace root (`/home/william/code/personal/2025/uk-rail-tracker`).

## Glossary

| Term | Meaning |
|---|---|
| Domain suite | JUnit 4 tests under `apps/local-timetable/android/domain`. |
| App suite | JUnit 4 unit tests under `apps/local-timetable/android/app` (`testDebugUnitTest`). |
| Fixture driver | `AndroidBoardFixtureTest`, which reads U1's board contract through `board.contract.dir`. |

## Framework and setup

| Item | Value |
|---|---|
| Runner | JUnit 4. `:app` also uses coroutines-test and MockWebServer. No Robolectric. No instrumented tests. |
| Fixture | Read `apps/local-timetable/contract/board/` via system property `board.contract.dir` (already set on `:domain:test`). |
| New dependency | `:domain` test-only `org.json:json:20261213`. Runtime dependencies unchanged. |
| Clock | Injected `Europe/London`. Time tests also run with JVM default `America/New_York`. |

## Commands

| Purpose | Command |
|---|---|
| Runnable now (before Step 1): existing Android suites | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` |
| This Unit's domain tests | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test --tests 'com.ukrailtracker.localtimetable.domain.model.BoardModelsDefaultsTest' --tests 'com.ukrailtracker.localtimetable.domain.timing.BoardTimingRecorderTest' --tests 'com.ukrailtracker.localtimetable.domain.time.ServiceDayClockTest' --tests 'com.ukrailtracker.localtimetable.domain.board.BoardProjectorTest' --tests 'com.ukrailtracker.localtimetable.domain.board.AndroidBoardFixtureTest' --tests 'com.ukrailtracker.localtimetable.domain.board.StationVBoardTest' --tests 'com.ukrailtracker.localtimetable.domain.contract.BoardContractFixtureReadTest' --stacktrace` |
| This Unit's app tests | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :app:testDebugUnitTest --tests 'com.ukrailtracker.localtimetable.data.remote.LocalTimetableApiClientTest' --tests 'com.ukrailtracker.localtimetable.data.repository.BoardRepositoryImplTest' --tests 'com.ukrailtracker.localtimetable.data.repository.DepartureRepositoryCharacterisationTest' --stacktrace` |
| Full Android suites after the Unit (kept green) | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` |

If a test class lands in a neighbouring package, the build updates only the `--tests` filter for that class; the full-suite command stays as written. Build and Test also runs the full Android suites so neighbouring tests stay green.

## What the tests cover

| Test file | Component | Cases |
|---|---|---|
| `BoardModelsDefaultsTest` | Additive defaults, identity fields | about 5 |
| `BoardTimingRecorderTest` | Allow-list, debug flag, median, last load | about 8 |
| `ServiceDayClockTest` | Keys, cutover, window end, delay, zone | about 8, each also in another default zone |
| `BoardProjectorTest` | Strict mode, delay, status, platform, cancelled, empty-state, order, keys | about 8 |
| `AndroidBoardFixtureTest` | Every current `android` case; `explore` on `StationVBoard` | 14 android + 1 explore |
| `LocalTimetableApiClientTest` (extended) | New request, legacy URL, decode, typed failures, C4 reasons | about 10 new, plus existing |
| `BoardRepositoryImplTest` | Load gate, raw answer, calling points, blank guid | about 8 |
| `DepartureRepositoryCharacterisationTest` | Home/legacy projector unchanged | about 3 |

## Expected coverage targets

| Target | Value | Where it is judged |
|---|---|---|
| Every `android`-scoped C4 case is asserted | all 14 current cases; none skipped | This Unit's fixture driver. |
| Existing Android tests | green | The existing-suite command above. |
| Line coverage | no gate (team carve-out); every changed Android behaviour has a new or characterisation test | NFR6.8. Build and Test checks the full suite. |
| NFR1.1 warm median | recorded once in U6 | This Unit lands the recorder only. |

## Mocking and stubbing

| Rule | Detail |
|---|---|
| Network | Client and repository tests use MockWebServer. No live server. |
| Clock | `ServiceDayClock` takes an injected now. Projector tests pass `nowKey`. Fixture cases use the case `now.time`. |
| Load gate | Repository tests inject a fake gate that succeeds or throws. |
| Timing sink | Domain tests use a fake sink. They do not read `BuildConfig`. |
| Fixture files | Read from the contract folder; a failed read fails the test (never skips). |

## Test data management

| Data | Source |
|---|---|
| Board contract cases and goldens | `apps/local-timetable/contract/board/`. |
| Synthetic rows | Built in projector and clock tests. |
| 503 reasons | `reasons.json` in the contract folder, compared with the Kotlin list. |
