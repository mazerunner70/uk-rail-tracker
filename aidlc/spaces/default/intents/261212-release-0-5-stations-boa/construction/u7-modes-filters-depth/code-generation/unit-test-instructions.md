# Unit test instructions: U7 `u7-modes-filters-depth`

How to run this Unit's tests. Every command runs as written from the workspace root (`/home/william/code/personal/2025/uk-rail-tracker`).

## Glossary

| Term | Meaning |
|---|---|
| Domain suite | JUnit 4 tests under `apps/local-timetable/android/domain`. |
| App suite | JUnit 4 unit tests under `apps/local-timetable/android/app` (`testDebugUnitTest`). |
| Characterisation | Tests that pin today's alphabetical `FavouritesStore`, the landed uncapped board request, and the no-op `CallingPointsLoaded` before U7 changes them, and that Home, the worker and Explore stay on the legacy board. |

## Framework and setup

| Item | Value |
|---|---|
| Runner | JUnit 4. `:app` also uses coroutines-test and MockWebServer. No Robolectric. No instrumented tests. |
| Clock | Injected `Europe/London`. Planner and session tests pass `now` on events. View-model poll uses virtual time. |
| Favourites | Fake or real `FavouritesStore`. Tests do not upload favourites. |
| Catalogue | In-memory fake `Station` records. Tests do not read the production station catalogue. |
| Fixture | Shared C4 Android cases already loaded by `AndroidBoardFixtureTest`; planner tests reuse those expected windows where the case names Next 60, midnight order or the clock-change days. |

## Commands

| Purpose | Command |
|---|---|
| Runnable now (before Step 1): existing Android suites | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` |
| This Unit's domain tests | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test --tests 'com.ukrailtracker.localtimetable.domain.session.BoardSessionStateDefaultsTest' --tests 'com.ukrailtracker.localtimetable.domain.session.BoardSessionU7DefaultsTest' --tests 'com.ukrailtracker.localtimetable.domain.session.BoardSessionTest' --tests 'com.ukrailtracker.localtimetable.domain.board.BoardPagePlannerTest' --tests 'com.ukrailtracker.localtimetable.domain.board.AndroidBoardFixtureTest' --stacktrace` |
| This Unit's app tests | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :app:testDebugUnitTest --tests 'com.ukrailtracker.localtimetable.ui.station.StationBoardUiStateTest' --tests 'com.ukrailtracker.localtimetable.ui.station.StationBoardViewModelTest' --tests 'com.ukrailtracker.localtimetable.ui.station.BoardRowMapperTest' --tests 'com.ukrailtracker.localtimetable.ui.station.StationBoardRouteTest' --tests 'com.ukrailtracker.localtimetable.ui.station.ModeSwitchTest' --tests 'com.ukrailtracker.localtimetable.ui.station.ChipRowTest' --tests 'com.ukrailtracker.localtimetable.ui.station.EarlierStripTest' --tests 'com.ukrailtracker.localtimetable.ui.station.PinStarTest' --tests 'com.ukrailtracker.localtimetable.ui.station.CallingPointsPaneTest' --tests 'com.ukrailtracker.localtimetable.ui.theme.BoardDesignSystemTest' --tests 'com.ukrailtracker.localtimetable.data.local.datastore.FavouritesStoreCharacterisationTest' --tests 'com.ukrailtracker.localtimetable.data.local.datastore.FavouritesStoreTest' --tests 'com.ukrailtracker.localtimetable.ui.nearby.NearbySearchCharacterisationTest' --stacktrace` |
| Full Android suites after the Unit (kept green) | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` |

If a test class lands in a neighbouring package, the build updates only the `--tests` filter for that class; the full-suite command stays as written. Build and Test also runs the full Android suites so neighbouring tests stay green.

## What the tests cover

| Test file | Component | Cases |
|---|---|---|
| `BoardSessionU7DefaultsTest` | open filter, depth, strip and expansion defaults | about 5 |
| `BoardPagePlannerTest` | windows, limits, fan-out, merge, ceiling, fixture clocks | about 8 |
| `BoardSessionTest` | mode fill, chips, strip, Toward ★ wait, expand, cache write | about 8 |
| `FavouritesStoreCharacterisationTest` | today's alphabetical set | about 5 |
| `FavouritesStoreTest` | ordered key, migration, old accessors | about 5 |
| `StationBoardViewModelTest` | planned requests, fan-out, picker, calling points, reset | about 8 |
| `ModeSwitchTest` / `ChipRowTest` | names, dimmed taps, unavailable Toward ★ | about 5 each |
| `EarlierStripTest` / `PinStarTest` | collapsed counts, Hide, pin messages | about 5 each |
| `CallingPointsPaneTest` | loading, fail, cancelled, Track train, Alert | about 5 |
| `BoardRowMapperTest` | Arrivals line one and calling hint | about 5 |
| `StationBoardRouteTest` | picker route builder and Search unchanged | about 5 |

## Expected coverage targets

| Target | Value | Where it is judged |
|---|---|---|
| Every US3.1 to US3.8 behaviour U7 owns | new or characterisation test | This Unit's commands above. |
| Existing Android tests | green | The existing-suite command above. |
| Line coverage | no gate (team carve-out); every changed Android behaviour has a new or characterisation test | NFR6.7. Build and Test checks the full suite. |
| AC3.5.3 privacy | MockWebServer: at most one `toCrs` per request, no favourites body | View-model / client tests. |
| TalkBack names, 48 dp, scroll anchoring | residual or U9 | Noted in `code-summary.md`. |
| NFR1 | U7 has no NFR stage; U6 timing record stands | No new emulator record in this Unit. |

## Mocking and stubbing

| Rule | Detail |
|---|---|
| Network | View-model tests use a fake `BoardRepository`. MockWebServer covers AC3.5.3. No live server. |
| Clock | Planner and session events carry `now`. The view-model Tick and poll jobs use an injected clock and virtual time. |
| Favourites | Fake store in view-model tests; DataStore-backed or in-memory fake in `FavouritesStoreTest` if the unit-test environment cannot host DataStore, with the same ordered-key rules. |
| Catalogue | Fake `getByCrs`. Chip, pin and hint copy use the catalogue name, else the CRS. |
| Calling points | Fake repository success, failure and 404. A second tap while loading records no second fetch. |
| Cache | Fake `BoardCache` as in U6. Default-view writes after Show more are asserted; other views leave the copy unchanged. |

## Test data management

| Data | Source |
|---|---|
| Synthetic board answers | Built in planner, session and mapper tests from U4 models, including `earlierCount`, `hasMoreAfter`, `appliedLimit`, `ceilingCut` and `nextCalls`. |
| Fan-out answers | Two or more synthetic answers that share a row key, plus one failed favourite. |
| Old favourites set | Alphabetical CRS list written to the legacy key only. |
| Characterisation boards | Landed U5/U6 request assertions updated after Step 13; Home / Search characterisation stays on the legacy path. |
| Shared fixture | Existing C4 Android cases for mode, Next 60, midnight order, cutover and clock-change days. |
