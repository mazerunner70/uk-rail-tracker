# Code Generation summary: u5-board-first-page

## Glossary

| Term | Meaning |
|---|---|
| Default request | `BoardRequest(crs, Departures)` with no `toCrs`, `after`, `before` or `limit` |
| Other-mode ask | One `BoardRequest(crs, otherMode)` when the first answer has no upcoming rows |
| Legacy path | `getBoard(crs, toCrs)`, Home, the worker and Explore |
| Session mode | The mode `BoardSession` currently holds |

## What was built (`apps/local-timetable/android`)

The Station page is a board. First load, dense two-line rows, message panes, the Station info sheet and the `station/{crs}` route replace `StationDetailViewModel` and the old Station Detail layout. Home, the worker and Explore stay on the legacy board. Nearby and Search lists are unchanged.

- `:domain` gained C7 `BoardSession` (projection, pane precedence, other-mode load, Tick copy) and `RowPhraseBuilder`.
- `:app` gained `StationBoardViewModel`, `StationBoardScreen`, `BoardRowMapper`, C10 UI types, `NeonOutlineStrong` / `NeonRow`, and a trimmed `station/{crs}` builder. `StationDetailRoute` remains a thin host.
- `StatusKind` moved to its own file so Home and journey chrome still compile after the old view-model file was removed.

## Files created

| Path | What it is |
|---|---|
| `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSessionModels.kt` | C7 state, events, effects |
| `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSession.kt` | Pure reducer |
| `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/board/RowPhraseBuilder.kt` | One spoken phrase per row |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardUiState.kt` | C10 UI types and chrome names |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardViewModel.kt` | Catalogue lookup, LoadBoard executor, Tick, timing |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/BoardRowMapper.kt` | Row and Station info mapping |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardScreen.kt` | Stateless board screen and thin route host |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StatusKind.kt` | Home / journey status enum kept after the view-model replace |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/theme/BoardDesignSystem.kt` | `NeonRow`, `BoardRow`, placeholders |
| `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSessionStateDefaultsTest.kt` | Open defaults |
| `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSessionTest.kt` | Pane precedence and session rules |
| `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/board/RowPhraseBuilderTest.kt` | W5 phrases |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/StationBoardUiStateTest.kt` | C10 models |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/StationBoardViewModelTest.kt` | Open, requests, Tick, timing |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/BoardRowMapperTest.kt` | Row mapping and NFR1.5 harness |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/theme/BoardDesignSystemTest.kt` | Contrast, strip, 48 dp, forbidden tokens |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/StationBoardRouteTest.kt` | One route builder |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/StationInfoSheetTest.kt` | Sheet fields and map URL |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/nearby/NearbySearchCharacterisationTest.kt` | Nearby, Search, Home, worker, Explore pins |

## Files modified

- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/navigation/AppNavHost.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/theme/Color.kt`
- `apps/local-timetable/android/app/src/main/res/values/strings.xml`
- `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/data/repository/DepartureRepositoryCharacterisationTest.kt`

## Files deleted

- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationDetailViewModel.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationDetailScreen.kt`

## Key implementation decisions

- `BoardSession.reduce` owns projection and the other-mode `LoadBoard`. The view model only executes effects and feeds `OtherModeLoaded`.
- Empty first answers stay on Loading until the other-mode ask settles. Other-mode failure never becomes NoData.
- Every U5 `/board` call sends `crs` and `mode` only. Refresh and Try again use the session mode.
- First-view `Content.stationInfo` stays null. The sheet is owned by the screen and filled from the catalogue record.
- Distance is omitted without a fix and when the rounded metres would be `0`.
- `AppContainer` already held the clock, `BoardRepository`, catalogue, location and debug recorder; the route host wires those into `StationBoardViewModel`.

## Results

Baseline before any change, from the workspace root:

- `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` — BUILD SUCCESSFUL (UP-TO-DATE).

After the layers, the same command — BUILD SUCCESSFUL. 119 domain tests, 89 app tests, 0 fail (re-run after Step 17: UP-TO-DATE, still green).

NFR1.5 map-plus-phrase harness: 200 rows, 30 runs, median **1 ms** (budget 50 ms).

## Tests written but not executed in this stage

- AC1.1.5 density (at least 3 full rows on the emulator): residual device check, not a JVM test.
- AC1.3.6 15-second announcement: U6.
- Compose / Robolectric UI tests: out of scope (U9). No Robolectric.
- Warm tap median: recorded once in U6. This Unit records `cold` debug timings only.

## Deviations

- `StatusKind` lived in `StationDetailViewModel.kt` and is still imported by Home and journey chrome. It now lives in `StatusKind.kt` so those callers compile without changing Home behaviour.
- Step 2: `unit-test-instructions.md` already held the Unit command, so that file was not rewritten.
- Explore network taps still open live track (`explore/route/station/{crs}`). Nearby, Search and Home keep calling `Routes.stationDetail`. Explore files were left unchanged, as the plan required.
- `AppContainer.kt` needed no edit: U4 wiring was already in place.
