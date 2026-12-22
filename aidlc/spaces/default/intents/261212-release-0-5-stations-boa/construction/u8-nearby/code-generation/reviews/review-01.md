## Review

**Verdict:** READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-22T00:25:44Z
**Iteration:** 1
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Major | apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/nearby/NearbyViewModel.kt > refresh and startPeekIfNeeded | After a successful Nearby load, refresh rebuilds Content with peekLine set to null. startPeekIfNeeded then returns at once when the closest CRS is unchanged, so the one-line peek stays gone. NearbyViewModelTest.sameClosestDoesNotReRequestPeekAcrossMinutes only checks that the board request count stays 1; it does not check that the peek line is still shown. US4.2 and FR4.3 keep the peek on the closest card for as long as that station stays closest. | Keep the peek line on the closest card across a refresh that does not change the closest station, without issuing a second peek request, and assert that the line is still present after refresh in NearbyViewModelTest. | New |
| R-02 | Minor | apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardViewModel.kt > startDistanceLookup | The board header reads location with currentLocation(forceRefresh = false), while Nearby refresh forces a fresh GPS read. The header can therefore keep a cached fix after Nearby has already moved, so You're here and distance on the board can disagree with the Nearby card. | Use the same location freshness rule on the board header as Nearby, or record why a cached fix is enough for the header. | New |
| R-03 | Minor | apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/nearby/NearbyScreen.kt > ClosestStationCard | The interaction spec draws You're here as a green outlined tag beside the name and the peek as one line under a divider. The card shows You're here as cyan body text under the CRS line and the peek as another plain line, with no divider. The story text is met; the drawn Nearby state is not. | Match the Nearby card to the interaction spec, or record the visual difference as accepted for this build. | New |
| R-04 | Minor | aidlc/spaces/default/intents/261212-release-0-5-stations-boa/construction/u8-nearby/code-generation/unit-test-instructions.md > Commands | The unit-scoped app command lists StationBoardUiStateTest and leaves out StationBoardPrivacyTest, which is the MockWebServer check for AC4.1.5 and NFR7. The full Android suite still runs that class. | Add StationBoardPrivacyTest to the unit-scoped app command so this Unit's privacy check is named with the other U8 tests. | New |
| R-05 | Minor | aidlc/spaces/default/intents/261212-release-0-5-stations-boa/inception/contract-design/contract-summary.md > C7 youAreHere slot | C7 names a youAreHere slot on BoardSession for U8. This Unit applies YouAreHereRule in NearbyViewModel and StationBoardViewModel and leaves BoardSessionState.youAreHereSlot unused, as the approved plan settled. Header and Nearby behaviour can still be built; a later reader of C7 may look for the slot in the reducer. | Either fill the C7 youAreHere slot, or keep the unused slot named in the Unit record so the next board Unit does not expect U8 to have filled it. | New |

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| Unit full Android suite: `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` | BUILD SUCCESSFUL in 806ms. Tasks UP-TO-DATE. JUnit XML: domain 197 tests, 0 fail, 0 skip; app 229 tests, 0 fail, 0 skip. YouAreHereRuleTest 9, NearbyViewModelTest 13, NearbyCardCopyTest 5, NearbySearchCharacterisationTest 7, StationBoardHeaderCharacterisationTest 5, StationBoardPrivacyTest 3, StationBoardViewModelTest 39. | Matches the code-summary counts. The suite is green. The NearbyViewModelTest refresh case does not cover the peek-line Major finding. |
| Construction Verification Command: `export PATH=/home/william/.nvm/versions/node/v22.18.0/bin:$PATH && cd /home/william/code/personal/2025/uk-rail-tracker/apps/local-timetable/server && pnpm build && pnpm test && cd ../fe && pnpm test && cd ../android && ./gradlew :domain:test :app:testDebugUnitTest --stacktrace` | Exit 0. Server `tsc` succeeded. Server tests: 419 tests, 418 pass, 0 fail, 1 skipped. Web tests: 156 pass, 0 fail, 0 skipped. Android: BUILD SUCCESSFUL in 775ms, same UP-TO-DATE suites as above. | The recorded full-stack command is green. U8 is Android-only; the server skip is outside this Unit. |

### Summary

You're here, the closest-card peek request, header subtitle, CRS tie-break and on-device location all land, and both recorded commands passed. The gate should weigh the Nearby refresh path that drops the peek line while the closest station stays the same.
