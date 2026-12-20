# Code Generation summary: u4-android-board-foundation

## Glossary

| Term | Meaning |
|---|---|
| Legacy path | `getBoard(crs, toCrs)`, `DepartureRepository`, `StationBoardProjector`, `StationVBoard` |
| New path | `BoardRepository.board`, `BoardProjector`, `ServiceDayClock` |
| Service-day clock | London clock with injected now; keys wrap at cutover |
| Fixture driver | `AndroidBoardFixtureTest` reading `apps/local-timetable/contract/board/` |

## What was built (`apps/local-timetable/android`)

The Android board foundation is in place: London service-day clock, pure projector and row model, additive `/board` decode, raw `BoardRepository`, and a debug `BoardTimingRecorder`. Home, the worker and Explore stay on the legacy path. No UI file changed.

- `:domain` gained additive `BoardAnswer` / `BoardTrain` fields, C6 result types, `LondonServiceDayClock`, `BoardProjector`, and `BoardTimingRecorder`.
- `:app` gained `BoardRepository` / `BoardRepositoryImpl`, a second `getBoard(request)` that leaves `getBoard(crs, toCrs)` unchanged, optional `runDate` on `/service`, and `AppContainer` wiring of the clock, repository and `BoardTimingRecorder(BuildConfig.DEBUG, ...)`.
- Fixture tests parse C4 JSON with test-only `org.json`. Runtime Gradle dependencies stay otherwise unchanged.

## Files created

| Path | What it is |
|---|---|
| `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/model/BoardFoundationModels.kt` | C6 request, result, row and empty-state types |
| `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/time/ServiceDayClock.kt` | Service-day keys, cutover, window, delay |
| `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/board/BoardProjector.kt` | Pure projection, empty-state, calling hint |
| `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/timing/BoardTimingSink.kt` | Timing sink interface |
| `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/timing/BoardTimingRecorder.kt` | Allow-listed debug lines, median, last load |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/domain/repository/BoardRepository.kt` | C6 repository interface |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/repository/BoardRepositoryImpl.kt` | Load gate, typed failures, calling points |
| `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/model/BoardModelsDefaultsTest.kt` | Additive defaults |
| `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/timing/BoardTimingRecorderTest.kt` | Timing allow-list and median |
| `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/time/ServiceDayClockTest.kt` | Clock keys, including another JVM default zone |
| `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/board/BoardProjectorTest.kt` | Projection and empty-state |
| `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/board/AndroidBoardFixtureTest.kt` | 14 `android` cases and one `explore` case |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/domain/model/BoardResultShapeTest.kt` | C6 result shape |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/data/repository/BoardRepositoryImplTest.kt` | Repository load gate and calling points |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/data/repository/DepartureRepositoryCharacterisationTest.kt` | Home / legacy path unchanged |

## Files modified

- `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/model/BoardModels.kt`
- `apps/local-timetable/android/domain/build.gradle.kts`
- `apps/local-timetable/android/app/build.gradle.kts`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/remote/dto/ApiDtos.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/remote/mapper/ApiMappers.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/remote/LocalTimetableApiClient.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/AppContainer.kt`
- `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/data/remote/LocalTimetableApiClientTest.kt`

Deleted: none.

## Key implementation decisions

- Reused the existing `BoardMode` enum in `StationVBoard.kt` rather than adding a second type.
- Empty `trains` with no `toCrs` is `NoData`; with `toCrs` set is `NoMatch`; rows exist and none upcoming is `NoMoreToday`. `otherModeHasUpcoming` re-projects the same answer for the other mode.
- Load-gate throws map to named `BoardFailure` kinds. Blank calling-points guid is `BadRequest` with no network.
- `AppContainer` binds `BoardTimingRecorder(enabled = BuildConfig.DEBUG, ...)`. Domain tests inject the flag.
- `BoardProjector.project` takes `nowKey`; it does not read the wall clock.

## Results

Independent re-run after Steps 1–18, from the workspace root:

- Full Android suites: `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` — BUILD SUCCESSFUL (94 domain tests, 42 app tests; developer reported 0 fail). Orchestrator re-run was UP-TO-DATE.

Developer baseline before any change: existing Android suites green.

## Tests written but not executed in this stage

- NFR1.1 warm median over live board asks: this Unit lands the recorder only; U6 records the median.
- Instrumented / Compose UI tests: out of scope (U9). Robolectric is not used.

## Deviations

- Step 2: `unit-test-instructions.md` already held the Unit command, so that file was not rewritten. Baseline green is recorded above.
- `app/build.gradle.kts` gained `board.contract.dir` on `:app` unit tests so client tests can read C4 `reasons.json`.
- `getService` gained an optional `runDate` argument; existing callers keep the previous signature.
- No other plan deviations.
