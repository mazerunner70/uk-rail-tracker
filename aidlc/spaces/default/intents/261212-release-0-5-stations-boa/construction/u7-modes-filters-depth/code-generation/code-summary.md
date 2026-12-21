# Code Generation summary: u7-modes-filters-depth

## Glossary

| Term | Meaning |
|---|---|
| Page count `k` | How many upcoming pages of 10 the current view has asked for. Open starts at `k = 1`. |
| Strip page count `s` | How many 60-minute Earlier pages are open. Collapsed is `s = 0`. |
| Default view | Departures, filter `All`, the upcoming window, at any Show more depth. |
| Fan-out | One `/board` request per favourite, each with that favourite as `toCrs`. |
| Default cache write | A successful live default-view answer at any Show more depth. |

## What was built (`apps/local-timetable/android`)

The U6 Station board now switches Departures and Arrivals, filters with chips, pages with Show more, opens the Earlier strip, pins a Station, expands calling points, offers Track train, and shows the calling hint.

- `:domain` gained pure `BoardPagePlanner` and filled U7 `BoardSession` events, effects and C7 paging / pin fields.
- `:app` gained an ordered favourites key on the existing `FavouritesStore`, the Calling at picker route `calling-at/{fromCrs}`, and the mode, chip, strip, pin, expand and hint chrome on the Station board.
- Home, the worker and Explore stay on the legacy board. `BoardProjector`, `ServiceDayClock`, `BoardRepository`, `BoardCache` and `DeriveBoardDisruption` stay as landed. `AppContainer` already exposed `favouritesStore`; the Station board now reads it.

## Files created

| Path | What it is |
|---|---|
| `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/board/BoardPagePlanner.kt` | Windows, limits, fan-out, merge, request cap |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/local/datastore/BoardFavouritesAccess.kt` | Ordered favourites accessors for the board |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/local/datastore/FavouritesOrder.kt` | Newest-first order and legacy-key migration |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/search/CallingAtPicker.kt` | Picker that reuses Station search and refuses this Station |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/BoardChromeCopy.kt` | Mode, chip, strip, pin, expand and picker copy |
| `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/board/BoardPagePlannerTest.kt` | Planner windows, merge, cap and fixture clocks |
| `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSessionU7DefaultsTest.kt` | Open filter, depth, strip and expansion defaults |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/data/local/datastore/FavouritesStoreCharacterisationTest.kt` | Alphabetical legacy accessors and Home / worker reads |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/data/local/datastore/FavouritesStoreTest.kt` | Ordered-key rules on `FavouritesOrder` |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/ModeSwitchTest.kt` | Mode names and selected state |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/ChipRowTest.kt` | Chip names, dimmed taps, unavailable Toward ★ |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/EarlierStripTest.kt` | Collapsed counts, Show earlier, cutover copy |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/PinStarTest.kt` | Pin names and messages |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/CallingPointsPaneTest.kt` | Loading, fail, cancelled, Track train, Alert |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/StationBoardPrivacyTest.kt` | MockWebServer: one `toCrs`, no favourites body |

## Files modified

- `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSession.kt`
- `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSessionModels.kt`
- `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSessionStateDefaultsTest.kt`
- `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSessionTest.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/local/datastore/FavouritesStore.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/navigation/AppNavHost.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/BoardRowMapper.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardScreen.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardUiState.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardViewModel.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/theme/BoardDesignSystem.kt`
- `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/BoardRowMapperTest.kt`
- `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/StationBoardRouteTest.kt`
- `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/StationBoardUiStateTest.kt`
- `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/StationBoardViewModelTest.kt`
- `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/theme/BoardDesignSystemTest.kt`

## Files deleted

None.

## Key implementation decisions

- U5 and U6 members stay. U7 adds `filterKind` beside the landed `filter` field, which stays `"All"` as the U5 slot.
- After the saved-copy read, the live load is the planner's first upcoming page: `after` now, `limit` 10.
- Mode-switch fill is `10 * k` upcoming rows of the new mode, or `hasMoreAfter` false on that held answer.
- Toward ★ draws the first `10 * k` unique merged rows. Show more and ceiling flags combine across contributing answers. The strip merge draws every unique strip row of the open window.
- `CallingAtTapped` emits `OpenCallingAtPicker` and leaves the active filter unchanged. `CallingAtPicked` is the only path that sets `Calling at <Station>`.
- Until the first toggle writes the ordered key, the old favourites set is read alphabetically. Old `getFavourites` / `favouritesFlow` stay alphabetical.
- Cache write stays default Departures / `All` at any Show more depth.
- Track train sets `board_reset_on_return`, then opens `explore/route/train/{serviceGuid}`. The picker writes `pending_calling_at_crs` and never sets the reset flag.
- Expand identity uses `serviceGuid` and the projector `runDate`. A cancelled row has no chevron.

## Results

After the layers, from the workspace root:

- `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` — BUILD SUCCESSFUL. After advisory fixes: 188 domain tests, 200 app tests, 0 fail.

U7 does not take a new NFR1 emulator record. The U6 timing record stands.

## Tests written but not executed in this stage

- TalkBack names, 48 dp targets and scroll anchoring stay residual or U9. JVM tests pin the accessible-name models and the 48 dp constant.
- Compose / Robolectric UI tests: out of scope (U9). No Robolectric.
- AC3.3.2 public-call matching is the existing server `toCrs` filter. U7 tests send one `toCrs` for `Calling at…` and do not re-prove the server list.

## Deviations

- `FavouritesStoreTest` exercises `FavouritesOrder` because DataStore cannot run in JVM unit tests. The store source still writes both keys. Named manual check R-08: first board pin on a device should leave both DataStore keys set.
- `AppContainer` was already holding `FavouritesStore`; this Unit wires that instance into `StationBoardRoute` rather than adding a second store.
- Session state gained `pendingResults`, `inFlightRequests` and `inFlightStripIds` beside the planned `inFlightIds` so a Toward ★ plan can wait for every request and Both merges keep strip identity across a minute tick.
- Session `showMore` stores the planner merge flag; the chrome mapper reads that flag instead of row-count ceilings.
- The view model exposes `stationCatalogue` and `callingAtCrs` so the picker and calling hint can resolve names, and uses a visit generation so a late pre-reset `BoardLoaded` cannot paint the new visit.
- Landed characterisation tests kept their U5/U6 names and now assert the planned first page (`after` now, `limit` 10).
- Step 18 documentation files were written after the build returned; Steps 1–17 were already ticked.
- Post-checkpoint advisory fixes (R-01 to R-08): Show more uses `currentPurpose`; strip ids tagged at plan time; full last page hides Show more; Toward ★ with no other pin resets to All; empty calling hint omitted; later calling points stay normal colour.
