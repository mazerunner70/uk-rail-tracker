# Code Generation summary: u8-nearby

## Glossary

| Term | Meaning |
|---|---|
| Closest station | First row of `GetNearbyStations` success, after CRS-ascending tie-break when distances equal. |
| You're here | Badge / subtitle fragment shown only when `YouAreHereRule` is true for that closest station. |
| Peek | One Departures `/board` ask with `after=now`, `limit=3`; first non-cancelled upcoming row as one line. |
| Good fix | Accuracy ≤ 100.0 m (present) and age ≤ 2 minutes. |

## What was built (`apps/local-timetable/android`)

US4.1 / US4.2: "You're here" on the closest Nearby card and the Station board header, plus a one-line next-departure peek on that card.

- `:domain` gained pure `YouAreHereRule` (200.0 m, 100.0 m, 2 minutes, closest only).
- `:app` ranks nearby stations with haversine then CRS ascending, applies the rule on Nearby and the Station board header, and starts one uncached peek from `NearbyViewModel`.
- Location stays on the device. Peek and board asks carry CRS / mode / after / limit only.
- Home, the worker and Explore stay on the legacy board. `BoardSession` poll, cache, chips and strip are unchanged. `BoardSessionState.youAreHereSlot` stays unused.

## Files created

| Path | What it is |
|---|---|
| `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/nearby/YouAreHereRule.kt` | Pure You're here thresholds |
| `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/nearby/YouAreHereRuleTest.kt` | Boundary and closest-only cases |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/nearby/NearbyPeekCopy.kt` | Peek line and badge copy |
| `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/HeaderSubtitle.kt` | `CRS` / distance / You're here subtitle |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/nearby/NearbyViewModelTest.kt` | Badge, peek lifecycle, list independence |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/nearby/NearbyCardCopyTest.kt` | Badge and peek formatting |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/StationBoardHeaderCharacterisationTest.kt` | Header subtitle shapes |

## Files modified

- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/repository/StationRepositoryImpl.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/nearby/NearbyViewModel.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/nearby/NearbyScreen.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardViewModel.kt`
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardScreen.kt`
- `apps/local-timetable/android/app/src/main/res/values/strings.xml`
- `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/nearby/NearbySearchCharacterisationTest.kt`
- `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/StationBoardViewModelTest.kt`
- `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/ui/station/StationBoardPrivacyTest.kt`

## Files deleted

None.

## Key implementation decisions

- Equal distances sort by CRS ascending so the closest row is stable.
- Peek is not written to `BoardCache` and is not polled. Same closest CRS on refresh does not re-request. Leave / closest change / `onCleared` cancels the in-flight peek.
- List Content publishes before the peek completes. A throwing or failing board client omits the peek and leaves the list.
- Header distance uses `GeoUtils.formatDistance`. Distance is omitted when the rounded metres are 0 (never `"0 m"`). You're here can still show at the station.
- `StationBoardViewModel` ranks nearby stations itself; it does not read a Nearby screen singleton.

## Results

Baseline before any change, from the workspace root:

- `apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace` — BUILD SUCCESSFUL. 188 domain tests, 200 app tests, 0 fail.

After the Unit:

- Same full-suite command — BUILD SUCCESSFUL. 197 domain tests, 229 app tests, 0 fail, 0 skip.
- `YouAreHereRuleTest`: 9 pass. `NearbyViewModelTest`: 13 pass. `NearbyCardCopyTest`: 5 pass. `NearbySearchCharacterisationTest`: 7 pass. `StationBoardHeaderCharacterisationTest`: 5 pass.

## Manual residual

Permission CTAs on a real device and TalkBack names stay residual or U9.

## Out of scope (unchanged)

Jira SCRUM-25 / SCRUM-26 and the Unit pull request wait until this Unit's code has landed. No AWS deploy. `docs/kdd/` was not edited.
