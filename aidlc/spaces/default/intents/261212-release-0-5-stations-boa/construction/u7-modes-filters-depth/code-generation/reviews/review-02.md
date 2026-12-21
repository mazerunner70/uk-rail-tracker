## Review

**Verdict:** READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-21T21:44:27Z
**Iteration:** 2
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Major | apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSession.kt > onShowMore | Show more always starts `PlanPurpose.Upcoming`, even when the Earlier strip is open. The completed plan then replaces `lastGoodAnswer` with an upcoming-only answer, so the loaded strip rows disappear until a later Both refresh. W5, W10 and FR2.11 keep the open strip with the upcoming list; `onFilterChanged` already re-asks `currentPurpose`, but Show more does not. `BoardSessionTest.showMoreRaisesPageCount` covers only the collapsed-strip case. | Ask the current plan purpose on Show more so an open strip is re-asked with the same `s`, merge strip and upcoming as Both, and add a session test that Show more with the strip open keeps the earlier rows. | Resolved (reviewer) |
| R-02 | Major | apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSession.kt > mergePlan | A Both plan tells strip answers from upcoming answers by comparing the request `before` with `now` at response time (`request.before == nowHhmm`). Strip requests are planned with `before` equal to the plan minute. If the answers arrive after that minute ticks, every strip answer is treated as upcoming, the strip merge is empty, and the first `10 * k` of the combined list can be earlier trains. The 15-second poll re-asks Both whenever the strip is open, so this can hit a live visit. | Classify each in-flight request from the planned request itself (strip window versus upcoming window), not from the response-time clock, and add a session test where Both answers complete in the next minute. | Resolved (reviewer) |
| R-03 | Major | apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/BoardChromeCopy.kt > BoardChromeMapper.showMore | Show more is drawn when `upcomingRows.size >= 10 * k`, even if the merged answer has `hasMoreAfter` false. On a last page of exactly 10, 20 or 30 upcoming rows the control stays visible. Frontend Show more is hidden on the last page; planner `merge` already computes the right `showMore` flag, and `applyAnswer` receives that flag but does not use it. | Drive the Show more control from the planner merge (more upcoming rows exist, no ceiling cut), hide it on a full last page, and add a mapper or view-model test for a full last page with `hasMoreAfter` false. | Resolved (reviewer) |
| R-04 | Major | apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardViewModel.kt > resetVisit and executeLoad | `resetVisit` clears the session and the view-model `inFlight` set, then opens a new visit whose request IDs start again at 0. In-flight loads from the previous visit are not cancelled. A late `BoardLoaded` with a reused ID is applied to the new visit. Track train is specified as a new visit: Departures, `All`, strip collapsed. The existing reset test waits until idle, so it does not cover this race. | Cancel or ignore loads from the previous visit, for example with a visit generation on each `LoadBoard`, and add a view-model test that a hung pre-reset answer cannot paint the new visit. | Resolved (reviewer) |
| R-05 | Major | apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/session/BoardSession.kt > onFavouritesChanged | Unpinning the last other favourite while `Toward ★` is selected only updates the ordered list and pin flags. The filter stays `Toward ★`. The next plan then sees no chosen favourite and `BoardPagePlanner.destinations` falls back to an unfiltered request (`listOf(null)`), so the chip still reads Toward ★ while the board lists every train. FR2.4 and W7 require Toward ★ only when another pin exists. | When Toward ★ is active and no other favourite remains, drop the filter back to `All`, show the pin hint, and re-ask the unfiltered upcoming page. Add a session or view-model test for that unpin. | Resolved (reviewer) |
| R-06 | Minor | apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/theme/BoardDesignSystem.kt > BoardRow calling hint | An empty calling hint is mapped to null, then drawn as `callingHint.orEmpty()`. The row still paints an empty second-line slot. W9 and the calling-hint row say an empty hint is omitted. | Omit the hint Text when the mapped hint is null. | Resolved (reviewer) |
| R-07 | Minor | apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/theme/BoardDesignSystem.kt > CallingPointLine | Every stop that is not this Station and not the Calling at Station is drawn in `NeonMuted`. W8 and the calling-points table dim passed stops only, and keep this Station and the Calling at Station marked. Later stops are muted as well. | Dim only stops already passed; leave later stops in the normal colour, and keep this Station and the Calling at Station marked. | Resolved (reviewer) |
| R-08 | Minor | apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/data/local/datastore/FavouritesStoreTest.kt > ordered-key suite | Ordered-key behaviour is asserted on `FavouritesOrder` only. The DataStore write path in `FavouritesStore` is not executed on the JVM. The deviation is recorded, but AC3.5.2 migration of the live store is not run here. | Keep the recorded JVM limit, and either add a DataStore-backed check that can run in this suite or leave a named manual check for the first toggle writing both keys. | Resolved (reviewer) |
| R-09 | Minor | apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardViewModel.kt > executeReadCache | `visitGeneration` guards `executeLoad` only. A slow cache read started before `resetVisit` can still apply `CacheHit` / `CacheMiss` to the new visit once `session` is non-null again, racing the new visit's own cache path. Calling-points loads are similarly unguarded, though a missing expansion is mostly a no-op. | Capture visit generation for `executeReadCache` (and preferably `executeCallingPoints`) the same way as `LoadBoard`, and add a hung pre-reset cache-read test if practical. | New |

> R-01 Reviewer note: `onShowMore` re-asks via `currentPurpose`; `showMoreWithOpenStripReasksBothAndKeepsEarlierRows` keeps strip rows under `PlanPurpose.Both`.

> R-02 Reviewer note: Both merge splits by `inFlightStripIds` tagged at plan time; `bothMergeKeepsStripClassificationAfterTheMinuteTicks` covers a next-minute completion.

> R-03 Reviewer note: `BoardChromeMapper.showMore` reads session `showMore` from the planner merge; full last page covered in session and `ChipRowTest`.

> R-04 Reviewer note: `visitGeneration` drops late pre-reset `LoadBoard` answers; `hungPreResetAnswerDoesNotPaintTheNewVisit` covers the hung race.

> R-05 Reviewer note: Unpinning the last other favourite under Toward ★ resets to `All`, shows the pin hint, and re-asks; session test covers it.

> R-06 Reviewer note: Empty calling hint no longer draws a hint `Text`; only a layout `Spacer` remains beside operator/status.

> R-07 Reviewer note: `callingPointPassed` dims only earlier stops; this Station and Calling at stay marked; later stops use the normal colour.

> R-08 Reviewer note: JVM still limits DataStore execution; named manual check `toggleSourceWritesBothKeys_namedManualCheckR08` plus source asserts for both keys.

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| Unit command (`:domain:test :app:testDebugUnitTest`) | BUILD SUCCESSFUL; domain 188 tests / 0 fail; app 200 tests / 0 fail | Confirms the prior-finding regression tests are green on this tree. |
| Construction verification (server build+test, fe test, Android unit tests) | BUILD SUCCESSFUL (server/fe TAP green; Android BUILD SUCCESSFUL) | Cross-layer suite does not show regressions from the U7 advisory fixes. |
| `aidlc engine sensor-traceability` (code-generation / u7) | `{"pass":true,"findings_count":0,...}` | Traceability artifact is structurally sound for this Unit. |

### Summary

R-01 through R-08 are fixed in code and covered by tests; the Unit is READY for approval. One residual Minor remains: visit generation still does not ignore a late pre-reset cache read the way it ignores a late board load.
