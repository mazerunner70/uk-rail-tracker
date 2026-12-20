# Security requirements: U5 `u5-board-first-page`

The board-first Station page stays a read-only client of the existing gateway-backed API (`requirements.md` NFR7). This Unit draws the Station route, the dense rows, the loading and empty panes, and the Station info sheet. It adds no authentication, no secret, and no call that changes anything. Functional rules are in `../functional-design/functional-spec.md` and `../functional-design/frontend-components.md`. Timeouts and the Kotlin seams come from `contract-summary.md` (C6, C7, C10, C11). The stack is the existing Android app in `technology-stack.md`.

## Threats considered

| Threat | Relevance | Treatment |
|---|---|---|
| Device location sent on `/board` because the header shows distance | NFR7: location stays on the device | NFR7.1 |
| A timing line that carries latitude, longitude, or another personal value | U5 records `tap_to_first_board` through the U4 sink | NFR7.2, NFR8.1 |
| Timing output in a release build | NFR8 keeps timings debug-only | NFR8.1 |
| Station address, accessibility or map URL leaking into logs or the board request | Station info is catalogue data shown in the sheet only | NFR7.3 |
| Opening a map URL that is not the Station's stored `stationMapUrl` | W6 starts the existing map URL | NFR7.4 |
| A new secret, dependency, or broader trust boundary | Supply chain and repository secrets | NFR7.5 |
| The new board path writing Room, the journey log, a cache file, or the timetable SQLite file | NFR5; cache is U6 | NFR5.1 |
| Importing `schedule_poc` | Forbidden on the apps | NFR5.1 |
| Treating a failed load as NoData, or blanking a good board | Honesty of the board | NFR3.1, NFR3.2 |
| Ticket, fare, advert, railcard or upgrade chrome on the board | FR1.9 | NFR9.4 |
| Status shown by colour alone | NFR2 | NFR2.1 |

## Requirements

| ID | Requirement | Measure | How verified | Upstream |
|---|---|---|---|---|
| NFR7.1 | Distance uses the existing on-device location path. A board or calling-points request sends no latitude, longitude, favourite list, or personal identifier. | Query strings carry `crs` and `mode` only on U5's default requests. | Request-builder tests; diff review of the view model. | NFR7 |
| NFR7.2 | Every `BoardTiming` line U5 records matches the allow-list and carries no latitude or longitude. | Lines follow `BoardTiming: name ms=N` with optional `kind=warm\|cold` and `crs=XXX`. | Domain or app test with a fake sink (AC5.6.1, AC5.6.3). | NFR7, NFR8 |
| NFR8.1 | Timing output exists only when the recorder is enabled. | Disabled: zero sink calls and no timing text on the board. Enabled: one allow-listed line per measurement. | Test of both flag values (AC5.6.2). Residual: `BuildConfig.DEBUG` wiring is the U4 check, reused here. | NFR8 |
| NFR7.3 | Station code, operator, address, accessibility and map URL stay on the device. They are not logged and not put on `/board`. | Sheet fields come from the catalogue `Station` record. | Diff review; no new log of those fields. | NFR7 |
| NFR7.4 | "Open station map" starts only the Station's stored map URL. A missing URL hides the control. | No invented URL. | Unit test of the sheet action when the URL is present and when it is absent. | NFR7 |
| NFR7.5 | No new secret and no new runtime dependency. | `apps/local-timetable/android` Gradle dependencies unchanged; no new credential file. | Diff review. | NFR7 |
| NFR5.1 | The new board path does not open Room for writes, the journey log, a board-cache file, or the timetable SQLite file, and does not import `schedule_poc`. Catalogue reads stay on the existing station catalogue. | Diff review: board I/O is the existing repository and catalogue lookup. | Review in Build and Test. | NFR5 |
| NFR3.1 | A failed refresh with a good board keeps that board. A first-load failure is a message pane, never NoData. | See performance NFR3.1 and NFR3.2. | Session tests (FR3.3, AC1.4.3, AC1.4.4). | NFR3, NFR7 |
| NFR2.1 | Each row is one TalkBack stop with one phrase. Status has a word as well as a colour. Cyan, amber, magenta and `NeonOnBackground` reach 4.5:1 on the canvas. | Phrase builder tests including no-platform and cancelled; contrast unit test (AC1.1.8, AC1.3.1 to AC1.3.4). | Tests. No device TalkBack run (NFR2). | NFR2 |
| NFR9.4 | No ticket, fare, advert, railcard or upgrade chrome appears on the board. | Forbidden tokens absent from strings and models. | Test or review (AC1.1.4). | NFR9 |
| NFR4.1 | Home, the refresh worker and Explore keep the legacy board call. The new Station page always sends `mode` on the U4 repository. | Characterisation that those callers are unchanged; new path uses `BoardRepository.board`. | Tests (AC1.4.7, AC5.3.3 carried from U4). | NFR4 |

## Authentication and authorization

Unchanged. When the app is pointed at the AWS stack, Cognito and the gateway stay as today. This Unit does not change token handling. `SignInRequired` remains the mapping for 401 or 403 and surfaces as FirstLoadError when there is no good board.

## Compliance

Location is used on the device to show whole metres in the header. It is never sent to the server. Station address and accessibility are catalogue facts already shown on today's Station page, now in the info sheet. No further compliance requirement applies.
