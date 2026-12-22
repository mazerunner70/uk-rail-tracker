# Unit test instructions: U8 `u8-nearby`

How to run this Unit's tests. Every command runs as written from the workspace root (`/home/william/code/personal/2025/uk-rail-tracker`).

## Glossary

| Term | Meaning |
|---|---|
| Domain suite | JUnit 4 tests under `apps/local-timetable/android/domain`. |
| App suite | JUnit 4 unit tests under `apps/local-timetable/android/app` (`testDebugUnitTest`). |
| Characterisation | Tests that pin today's Nearby list-without-board behaviour, permission / unavailable states, and the landed header subtitle before U8 changes them. |

## Framework and setup

| Item | Value |
|---|---|
| Runner | JUnit 4. `:app` also uses coroutines-test and MockWebServer. No Robolectric. No instrumented tests. |
| Clock / time | Injected `now` / virtual time for peek no-poll and fix-age cases. |
| Location | Fake `LocationProvider` with controllable accuracy, epoch and coordinates. |
| Catalogue | In-memory fake `Station` records. Tests do not read the production station catalogue. |
| Board | Fake or MockWebServer-backed `BoardRepository` / API client. Peek failures and cancellations are simulated in-process. |

## Commands

| Purpose | Command |
|---|---|
| Runnable now (before Step 1): existing Android suites | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` |
| This Unit's domain tests | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test --tests 'com.ukrailtracker.localtimetable.domain.nearby.YouAreHereRuleTest' --stacktrace` |
| This Unit's app tests | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :app:testDebugUnitTest --tests 'com.ukrailtracker.localtimetable.ui.nearby.NearbySearchCharacterisationTest' --tests 'com.ukrailtracker.localtimetable.ui.nearby.NearbyViewModelTest' --tests 'com.ukrailtracker.localtimetable.ui.nearby.NearbyCardCopyTest' --tests 'com.ukrailtracker.localtimetable.ui.station.StationBoardHeaderCharacterisationTest' --tests 'com.ukrailtracker.localtimetable.ui.station.StationBoardViewModelTest' --tests 'com.ukrailtracker.localtimetable.ui.station.StationBoardUiStateTest' --stacktrace` |
| Full Android suites after the Unit (kept green) | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` |

If a test class lands in a neighbouring package, the build updates only the `--tests` filter for that class; the full-suite command stays as written. Build and Test also runs the full Android suites so neighbouring tests stay green.

## What the tests cover

| Test file | Component | Cases |
|---|---|---|
| `YouAreHereRuleTest` | distance, accuracy, age, closest-only | about 8 |
| `NearbySearchCharacterisationTest` | list without board; Home / worker / Explore legacy | about 5 (existing + keep) |
| `NearbyViewModelTest` | badge, peek lifecycle, no poll, cancel, failure | about 8 |
| `NearbyCardCopyTest` | badge / peek line formatting | about 5 |
| `StationBoardHeaderCharacterisationTest` | landed subtitle before change | about 3 |
| `StationBoardViewModelTest` / `StationBoardUiStateTest` | You're here subtitle; second-closest; privacy | about 5–8 |

## Manual residual

Permission CTAs on a real device and TalkBack names stay residual or U9. No new on-device check is required for this Unit beyond what NFR1 already recorded for the board.
