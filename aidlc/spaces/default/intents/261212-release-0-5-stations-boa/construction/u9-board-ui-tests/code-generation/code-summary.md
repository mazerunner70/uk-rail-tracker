# Code Generation summary: u9-board-ui-tests

## Glossary

| Term | Meaning |
|---|---|
| BoardUiTestHarness | Robolectric helper that mounts `StationBoardScreen` from a fake `StationBoardUiState`. |
| Fake UI state | Hand-built `StationBoardUiState.Content` with no ViewModel, Room, network or location. |
| Merged row | One semantics node whose content description is the row's spoken phrase. |
| Unit command | The three `--tests` filters recorded in `unit-test-instructions.md`. |

## What was built (`apps/local-timetable/android`)

US5.10 / SCRUM-36: JVM Robolectric Compose UI tests of the Station board. The tests drive `StationBoardScreen` with a fake UI state. Instrumented tests stay disabled. No emulator or device run was added.

- `app/build.gradle.kts` gained test-only Robolectric 4.14.1, Compose `ui-test-junit4`, `debugImplementation` `ui-test-manifest`, and `unitTests.isIncludeAndroidResources = true`. Compose test also takes the existing BOM so the test classpath matches the app. No runtime dependency was added.
- `BoardUiTestHarness` wraps the screen in `LocalTimetableTheme`, can raise font scale to 1.5, and supplies fixtures with at least 6 upcoming Departures rows, a long destination, a Delayed status word, chips, the collapsed Earlier strip, the pin star and a Live pill.
- New tests: `BoardUiLayoutTest` (8), `BoardUiSemanticsTest` (8), `BoardUiRefreshTest` (8).
- Smallest production wiring so those tests can pass: `testTag` on board rows, chips, strip, pin, mode switch, refresh, overflow, Show more, freshness pill and the board list; `mergeDescendants = true` on `BoardRow`; `rememberLazyListState` on the content list; 48 dp minimum width as well as height on the named tappable controls; `PinStar` is focusable so the harness can request focus.
- `.github/workflows/local-timetable-android.yml` was left unchanged. It already runs `./gradlew :domain:test :app:testDebugUnitTest` on `android/` pull requests, so the new tests join that job.

Home, worker, Explore, `BoardSession` poll / cache / chips / strip behaviour, Nearby and AWS deploy were not changed. `team.md` was not edited. D21 and ADR-008 are followed in this build.

## Files created

| Path | What it is |
|---|---|
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/BoardUiTestTags.kt` | Stable Compose test tags |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/BoardUiTestHarness.kt` | Fake-state harness and fixtures |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/BoardUiLayoutTest.kt` | Rows, chips, strip, line bounds, 48 dp |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/BoardUiSemanticsTest.kt` | Merged row; pin, chip, strip, mode and expand names |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/BoardUiRefreshTest.kt` | Scroll, focus, Stale/Live live region, silent poll |

## Files modified

- `apps/local-timetable/android/app/build.gradle.kts`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardScreen.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/theme/BoardDesignSystem.kt`

## Files deleted

None.

## Key implementation decisions

- The harness asserts Compose semantics and layout bounds. Real TalkBack speech and real font rendering stay residual.
- The Earlier strip accessible name is the landed copy `"Earlier, collapsed"`, not the plan table's `"Earlier, N trains, collapsed"`.
- Refresh scroll fixtures use 24 rows so a named row can become first visible on a 400×720 dp Robolectric viewport. Layout tests use a taller 400×2400 dp qualifier so the listed rows are composed.
- Layout child-text bounds are read from the unmerged tree so the merged row node does not hide line one and line two.
- The strip name in AC5.10.3 is asserted from the landed `EarlierStripCopy`.

## Results

The working tree already held unfinished U9 files from an interrupted first attempt, so the Step 2 full-suite run was not a clean pre-change baseline. On that leftover tree the full Android command reported domain 197/0/197 and app 249/5/254; the five failures were leftover U9 tests, and the landed tests stayed green. After the Robolectric dependency change the same leftover counts held.

After this build, from the workspace root:

- Unit UI command — BUILD SUCCESSFUL. `BoardUiLayoutTest` 8, `BoardUiSemanticsTest` 8, `BoardUiRefreshTest` 8, 0 fail.
- Full Android command `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` — BUILD SUCCESSFUL. Domain 197 pass, app 253 pass, 0 fail, 0 skip.

The earlier interrupted attempt recorded a clean pre-change baseline of domain 197 and app 229 before any U9 edit. That file edit was restored when the approved plan was put back.

## Tests written but not executed here

None. The UI tests ran on this machine through `:app:testDebugUnitTest`. AC5.10.6 is the existing GitHub workflow running that same task; this stage did not push a pull request, so the workflow itself was not executed here.

## Deviations from the plan

- Extra `BOARD_LIST` tag so the scroll tests can drive the `LazyColumn`.
- 48 dp minimum width added on named controls that already had 48 dp height.
- `PinStar` made focusable so the harness can assert that focus does not move.
- Strip accessible name asserted as the landed `"Earlier, collapsed"`.
- Test tasks already pinned `javaLauncher` to Java 17; this Unit did not add that pin.

## Manual residual

Real font rendering, a real TalkBack run, landscape, and 2.0 font scale stay residual. No new on-device check is required. NFR1's emulator timing record stays the only on-device check.

## Out of scope (unchanged)

Jira SCRUM-36 and the Unit pull request wait until this Unit's code has landed. No AWS deploy. `docs/kdd/` was not edited. The `team.md` Robolectric practice amendment is offered at the Code Generation gate, not applied silently.
