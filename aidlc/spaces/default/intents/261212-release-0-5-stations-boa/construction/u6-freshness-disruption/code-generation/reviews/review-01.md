## Review

**Verdict:** READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-20T21:43:30Z
**Iteration:** 1
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Major | apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSession.kt > reproject | When a Tick re-projects the last good answer and no upcoming rows remain, the reducer sets NoMoreToday and leaves otherModeHasUpcoming at the Rows-path value false. It does not run the other-mode check that applyAnswer uses after an empty first answer, and it does not copy BoardProjector.otherModeHasUpcoming from the same re-projection. The NoMoreToday pane then hides Show arrivals even when the other mode still has trains. Workflow W5 in the functional spec requires U5 pane rules when re-projection leaves no upcoming rows. BoardSessionTest.tickReprojectsAPastTrainAfterSixtySeconds asserts NoMoreToday for that case and does not check the other mode. | When a Tick or other clock re-projection leaves no upcoming rows, run the same other-mode pane rules used after an empty first answer, then choose NoData or NoMoreToday and set otherModeHasUpcoming so Show arrivals or Show departures can appear. | New |
| R-02 | Minor | aidlc/spaces/default/intents/261212-release-0-5-stations-boa/construction/u6-freshness-disruption/code-generation/traceability.json > AC2.3.3 | AC2.3.3 is marked OK against StationBoardScreen.kt. The rows use stable keys, and the chip sits above the LazyColumn, but the list has no saved scroll state. A chip that appears mid-visit can still move the first visible row on screen. code-summary.md and unit-test-instructions.md both record AC2.3.3 rendering as a residual. | Either keep the first visible row in place when the chip appears, or mark AC2.3.3 as a residual with that reason instead of OK. | New |
| R-03 | Minor | aidlc/spaces/default/intents/261212-release-0-5-stations-boa/construction/u6-freshness-disruption/code-generation/code-summary.md > NFR1 warm-tap record | The emulator note records 8 visible APS rows. NFR9 asks the first view to show 3 to 6 dense rows without scrolling. NFR9.1 asks this Unit to note the visible count with the NFR1 record, which this summary does. | Decide at the gate whether 8 visible rows is acceptable density for this Unit, or whether the first view still needs to land in the 3-to-6 band. | New |
| R-04 | Minor | apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardDisruptionRuleTest.kt > thresholdsAgreeWithTheHomeBoardRuleShape | Workflow W7 and NFR6.6 ask for a test that BoardDisruptionRule and DeriveBoardDisruption agree on the same rows. This test only checks BoardDisruptionRule severities. DeriveBoardDisruption is pinned separately in DeriveBoardDisruptionCharacterisationTest. The overlapping thresholds match on inspection, but no test feeds the same board through both rules. | Add a test that builds equivalent upcoming rows and Home departures, then asserts both rules return the same severity. | New |

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| Unit command `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` | BUILD SUCCESSFUL in 789ms. Domain and app suites UP-TO-DATE. JUnit XML: domain 149 tests, app 140 tests, 0 failures, 0 errors, 0 skipped. | The Unit Android suites are green. The counts match code-summary.md. |
| Construction Verification Command `export PATH=/home/william/.nvm/versions/node/v22.18.0/bin:$PATH && cd /home/william/code/personal/2025/uk-rail-tracker/apps/local-timetable/server && pnpm build && pnpm test && cd ../fe && pnpm test && cd ../android && ./gradlew :domain:test :app:testDebugUnitTest --stacktrace` | Server `tsc` succeeded. Server tests: 419 tests, 418 pass, 0 fail, 1 skipped. Web tests: 156 pass, 0 fail. Android: BUILD SUCCESSFUL in 776ms, domain and app suites UP-TO-DATE. | The recorded Construction check is green. The skipped server test is outside this Unit. |
| NFR1 emulator warm-tap record | Not re-run in this review. code-summary.md records five warm taps on AVD ukrail_pixel8pro_api35, median 39 ms, budget 1000 ms. | The person can weigh the recorded Logcat excerpt. This review did not attach an emulator. |
| NFR1.6 cache read-plus-project harness | BoardCacheTest asserts median under 50 ms. code-summary.md records median 3 ms. This review's Gradle run left that test UP-TO-DATE, so the printed median was not recaptured. | The assertion remains green from the last executed run. The person can re-run BoardCacheTest if they want a fresh printed median. |

### Summary

The finished Unit paints a saved copy first, keeps the last good board, polls in the foreground, and shows the Live / Cached / Stale pill and dismissible chip, and both required test commands passed. The clock re-projection path still needs the U5 other-mode pane rules when the last upcoming train leaves; the other items are residual or recording gaps for the gate to weigh.
