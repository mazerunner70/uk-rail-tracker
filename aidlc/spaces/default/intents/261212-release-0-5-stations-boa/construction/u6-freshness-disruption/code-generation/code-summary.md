# Code Generation summary: u6-freshness-disruption

## Glossary

| Term | Meaning |
|---|---|
| Saved copy | One JSON file per Station under app private files / `board-cache` |
| Default view | Departures, filter `All`, no window, no second Station |
| ChipDismissalStore | Process-scoped set of Station codes whose chip was closed |
| Warm tap | First paint from a saved copy while the process is already running |

## What was built (`apps/local-timetable/android`)

The U5 Station board now paints a saved copy first, shows a Live / Cached / Stale pill, polls every 15 seconds while the screen is started, keeps the last good board on a failed refresh, and shows a dismissible disruption chip.

- `:domain` gained `BoardFreshnessPolicy`, `BoardDisruptionRule`, C7 cache/freshness/chip members, and the C12 `BoardCacheEntry`.
- `:app` gained `BoardCache`, `BoardCacheJson` and process-scoped `ChipDismissalStore`, plus the pill, chip, 1 s age tick, hide-stop and warm/cold timing on the Station board.
- Home, the worker and Explore stay on the legacy board. `DeriveBoardDisruption` is unchanged.

## Files created

| Path | What it is |
|---|---|
| `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardFreshnessPolicy.kt` | Cached / Stale / Live, 90 s boundary, age text |
| `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardDisruptionRule.kt` | Upcoming-row disruption thresholds |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/cache/BoardCache.kt` | JSON copies, miss-delete, LRU of 10 |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/cache/BoardCacheJson.kt` | C12 encode/decode |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/cache/ChipDismissalStore.kt` | Process-lifetime chip dismissals |
| `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardCacheEntryTest.kt` | Format version 1 |
| `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardFreshnessPolicyTest.kt` | 90 s Live, 90 s + 1 ms Stale, age units |
| `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardDisruptionRuleTest.kt` | Threshold agreement and Deactivated |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/data/cache/BoardCacheTest.kt` | Cache files, LRU, isolation, NFR1.6 harness |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/domain/usecase/DeriveBoardDisruptionCharacterisationTest.kt` | Today's Home disruption thresholds |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/FreshnessPillTest.kt` | Visible text, spoken age, announcements |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/DisruptionChipTest.kt` | Chip copy, close name, absent when green |

## Files modified

- `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSessionModels.kt`
- `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSession.kt`
- `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSessionStateDefaultsTest.kt`
- `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSessionTest.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/AppContainer.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardUiState.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardViewModel.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardScreen.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/theme/BoardDesignSystem.kt`
- `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/StationBoardUiStateTest.kt`
- `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/StationBoardViewModelTest.kt`
- `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/theme/BoardDesignSystemTest.kt`

## Files deleted

None.

## Key implementation decisions

- U5 members stay. Freshness and chip sit on new `Content` / `Message` fields; `freshnessSlot` remains the U5 loading copy.
- `Opened` reads the saved copy first. A valid copy paints Cached, projects against the clock, then follows the U5 pane rules.
- Cache writes keep a successful default Departures / `All` live answer, including an empty success. Arrivals, failure and not-ready leave the previous file.
- `ChipDismissalStore` lives on `AppContainer` for the process. Leaving the Station does not clear a dismissal.
- While the screen is started and a board exists, the view model ticks age every 1 s and polls every 15 s. Hide stops those jobs at once. Return within 15 s issues no immediate refresh.
- Live uses existing `NeonGreen`. Cached uses `NeonMuted`. Stale uses `NeonAmber`.
- Existing `backup_rules.xml` and `data_extraction_rules.xml` stay as they are.

## Results

Baseline before any change, from the workspace root:

- `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` — BUILD SUCCESSFUL.

After the layers, the same command — BUILD SUCCESSFUL. 149 domain tests, 140 app tests, 0 fail (re-run after the build: UP-TO-DATE, still green).

NFR1.6 cache read-plus-project harness: 200 trains, 30 runs, median **3 ms** (budget 50 ms). Re-run of `BoardCacheTest` recorded `NFR1.6 cache read-plus-project median ms=3`.

NFR1 warm-tap record, taken on AVD `ukrail_pixel8pro_api35`, API 35 / Android 15, process pid 3922 already running, saved copy `files/board-cache/APS.json`:

Cold (informational):

```
12-20 21:36:47.218  3922  3922 D BoardTiming: BoardTiming: tap_to_first_board ms=484 kind=cold crs=APS
```

Warm taps:

```
12-20 21:37:09.329  3922  3922 D BoardTiming: BoardTiming: tap_to_first_board ms=156 kind=warm crs=APS
12-20 21:37:12.105  3922  3922 D BoardTiming: BoardTiming: tap_to_first_board ms=32 kind=warm crs=APS
12-20 21:37:15.294  3922  3922 D BoardTiming: BoardTiming: tap_to_first_board ms=39 kind=warm crs=APS
12-20 21:37:18.606  3922  3922 D BoardTiming: BoardTiming: tap_to_first_board ms=29 kind=warm crs=APS
12-20 21:37:21.942  3922  3922 D BoardTiming: BoardTiming: tap_to_first_board ms=41 kind=warm crs=APS
```

Warm median **39 ms** (budget 1000 ms). Visible APS rows on that emulator: **8**. The emulator was not attached when this summary was written, so the Logcat excerpt is the one captured during that run.

## Tests written but not executed in this stage

- AC2.3.3 rendering and TalkBack focus stay residuals; the JVM tests pin the scroll-anchor model and the named close control.
- Compose / Robolectric UI tests: out of scope (U9). No Robolectric.

## Deviations

- `BoardCacheJson` is an internal helper beside `BoardCache` so the C12 JSON stays in one place.
- U6 has no Show more. Cache writes use the successful default Departures / `All` live answer, including an empty success.
- Step 2: `unit-test-instructions.md` already held the Unit command, so that file was not rewritten.
- Step 16 documentation files were written after the build returned; the plan boxes were already ticked.
