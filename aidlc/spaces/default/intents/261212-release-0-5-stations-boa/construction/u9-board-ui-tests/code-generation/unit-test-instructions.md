# Unit test instructions: U9 `u9-board-ui-tests`

How to run this Unit's tests. Every command runs as written from the workspace root (`/home/william/code/personal/2025/uk-rail-tracker`).

## Glossary

| Term | Meaning |
|---|---|
| Domain suite | JUnit 4 tests under `apps/local-timetable/android/domain`. This Unit does not add domain tests. |
| App suite | JUnit 4 tests under `apps/local-timetable/android/app` (`testDebugUnitTest`), including the new Robolectric Compose UI tests. |
| BoardUiTestHarness | Test helper that renders `StationBoardScreen` from a fake `StationBoardUiState` on Robolectric. |

## Framework and setup

| Item | Value |
|---|---|
| Runner | JUnit 4 with Robolectric and the Compose test rule for the new UI tests. Existing `:app` tests keep coroutines-test and MockWebServer. Instrumented tests stay off. |
| SDK | Robolectric configured for compile SDK 35. No emulator and no device. |
| Screen | `StationBoardScreen` with a fake UI state. No ViewModel, Room, network or location. |
| Font scale | Default 1.0, plus 1.5 via density for AC5.10.2. |
| Fixtures | Hand-built `BoardRowUi`, chips, strip, pin and `FreshnessView`. Tests do not read the production station catalogue. |

## Commands

| Purpose | Command |
|---|---|
| Runnable now (before Step 1): existing Android suites | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` |
| This Unit's UI tests | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :app:testDebugUnitTest --tests 'com.ukrailtracker.localtimetable.ui.station.BoardUiLayoutTest' --tests 'com.ukrailtracker.localtimetable.ui.station.BoardUiSemanticsTest' --tests 'com.ukrailtracker.localtimetable.ui.station.BoardUiRefreshTest' --stacktrace` |
| Full Android suites after the Unit (kept green) | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` |

If a test class lands under a neighbouring name, the build updates only the `--tests` filter for that class; the full-suite command stays as written. Build and Test also runs the full Android suites so neighbouring tests stay green.

## What the tests cover

| Test file | Component | Cases |
|---|---|---|
| `BoardUiLayoutTest` | rows, chips, strip; line bounds at 1.0 and 1.5; 48 dp targets | about 8 |
| `BoardUiSemanticsTest` | merged row; pin, chip, strip, mode and expand names and states | about 8 |
| `BoardUiRefreshTest` | scroll kept; focus node kept; Stale and Live announced once; silent poll | about 8 |

Expected coverage: there is no line-coverage floor for this project. The classic 80% floor was carved out. Build and Test checks that the full suite stays green.

## Mocking and test data

The harness does not mock the network. It supplies `StationBoardUiState` values. Refresh is a second `setContent` / state update with the same row keys. Announcements are driven by `FreshnessView.announce`.

## Manual residual

Real font rendering and a real TalkBack run stay residual. No new on-device check is required. NFR1's emulator timing record stays the only on-device check.
