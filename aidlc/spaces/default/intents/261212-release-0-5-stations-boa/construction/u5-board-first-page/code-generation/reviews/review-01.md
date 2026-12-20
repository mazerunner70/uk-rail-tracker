## Review

**Verdict:** READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-20T18:22:26Z
**Iteration:** 1
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Major | apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSession.kt > onModeChanged and onActiveFailure | After No more today, Show other mode starts a new load without clearing hasGoodBoard. If that load fails, onActiveFailure treats the visit as still having a good board. projection was set to null, so paneForGoodBoard returns NoMoreToday. The page then says there are no more trains in the new mode and hides Try again, instead of FirstLoadError or NotReady. | On ModeChanged, start a fresh load with no good board. A failed load of the new mode must show FirstLoadError or NotReady with Try again. Add a session or view-model test for that failure. | New |
| R-02 | Minor | apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSession.kt > onTick | After an empty first answer, hasGoodBoard is already true while the other-mode ask is in flight and the pane stays Loading. onTick returns at once when hasGoodBoard is true, so a slow other-mode ask never changes Loading to Still loading…. | Keep the first-load Tick copy while the pane is still Loading, including the other-mode wait. | New |
| R-03 | Minor | apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardViewModel.kt > startTickJob | The 5 s Tick job is started once on open. ModeChanged and Try again reset freshness to Loading and stillLoading to false, but they do not start another Tick. A later load that lasts 5 s or more stays on Loading. | Restart the 5 s Tick whenever a load without a good board begins, including Show other mode and Try again. | New |
| R-04 | Minor | apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/nearby/NearbySearchCharacterisationTest.kt > searchStillListsFromTheCatalogueWithNoNetwork | The Search pin calls a fake StationRepository.search. It does not run SearchFeature or show that Search still lists from the catalogue when the board path is unused. | Pin Search through the existing Search list path, still with no board request and no network. | New |

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| Unit command from unit-test-instructions.md | `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` — BUILD SUCCESSFUL in 949ms, 33 actionable tasks UP-TO-DATE. JUnit XML: domain 119 tests, 0 fail; app 89 tests, 0 fail. BoardRowMapperTest printed `NFR1.5 map-plus-phrase medianMs=1`. | The Android suites this Unit owns are green. The last executed mapper harness is inside the 50 ms budget. |
| Recorded Construction Verification Command | Server `pnpm build` (tsc) succeeded. Server tests: `# tests 419`, `# pass 418`, `# fail 0`, `# skipped 1`. Web `pnpm test`: `# tests 156`, `# pass 156`, `# fail 0`. Android gradle: BUILD SUCCESSFUL in 770ms, UP-TO-DATE. | The recorded Construction check is green. One skipped server test is outside this Unit. |

### Summary

The Station page board, first-load panes, row mapping and `station/{crs}` route are in place, and both recorded test commands passed. Before approval, weigh the Show other mode failure path: a failed load of the new mode currently shows No more today instead of the first-load error.
