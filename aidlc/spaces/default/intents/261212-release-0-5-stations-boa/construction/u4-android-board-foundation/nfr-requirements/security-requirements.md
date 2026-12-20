# Security requirements: U4 `u4-android-board-foundation`

The Android board foundation stays a read-only client of the existing gateway-backed API (`requirements.md` NFR7). This Unit adds a new repository path, additive decode, and debug timing lines. It adds no authentication, no secret, and no call that changes anything. Functional rules are in `../functional-design/rules.md` and the order of steps is in `../functional-design/functional-spec.md`. Timeouts and the Kotlin seams come from `contract-summary.md` (C6, C8, C9). The stack is the existing Android app in `technology-stack.md`.

## Threats considered

| Threat | Relevance | Treatment |
|---|---|---|
| A timing line that carries latitude, longitude, or another personal value | `BoardTiming` lines are written from the tap and the station code | NFR7.1, NFR8.1 |
| Timing output in a release build | NFR8 and AC5.6.2 keep timings debug-only | NFR8.1 |
| Sending device location, favourites, or a personal identifier on `/board` or `/service` | The new request adds station and window fields only | NFR7.2 |
| Treating additive `/board` fields as required, so an older server or saved copy fails closed | NFR4 and BR2.1 | NFR7.3, NFR4.1 |
| A new secret, dependency, or broader trust boundary | Supply chain and repository secrets | NFR7.4 |
| Calling `/service` for a cancelled row | Cancelled rows have no `serviceGuid` (C6, BR6.2) | NFR7.5 |
| The new board path writing Room, the journey log, or a cache file | NFR5; `BoardRepository` has no cache (BR6.1) | NFR5.1 |
| Importing `schedule_poc` or opening the timetable SQLite file | Forbidden on the apps | NFR5.1 |
| Logging a raw HTTP body, token, or stack that includes request secrets | Typed failures are data; the client already maps 401/403 | NFR7.6 |

## Requirements

| ID | Requirement | Measure | How verified | Rules | Upstream |
|---|---|---|---|---|---|
| NFR7.1 | Every `BoardTiming` line matches the allow-list and carries no latitude or longitude. | Lines follow `BoardTiming: name ms=N` with optional `kind=warm\|cold` and `crs=XXX`. A line that fails the allow-list is not written. | Domain test with a fake sink (AC5.6.1, AC5.6.3). | BR7.1 | NFR7, NFR8 |
| NFR8.1 | Timing output exists only when the recorder is enabled. | Disabled: zero sink calls and no timing text. Enabled: one allow-listed line per measurement. | Domain test of both flag values (AC5.6.2). Residual: `BuildConfig.DEBUG` wiring stays a later check. | BR7.2 | NFR8 |
| NFR7.2 | A board or calling-points request sends no location, favourite list, or personal identifier. | Query strings carry `crs`, `mode`, and any of `toCrs`, `after`, `before`, `limit`, or `/service` `guid` and `runDate`. | Client tests of the new request builders; diff review. | BR2.2, BR6.2 | NFR7 |
| NFR7.3 | Decode accepts additive fields and ignores unknown keys. A body that cannot decode is `BoardFailure.Decode`, not a crash. | Golden responses with extra optional fields still decode; a broken body returns Decode. | Client decode tests against the U1 golden responses (AC5.3.1). | BR2.1 | NFR4, NFR7 |
| NFR7.4 | No new secret and no new runtime dependency. | `apps/local-timetable/android` Gradle dependencies unchanged; no new credential file. | Diff review. | none | NFR7 |
| NFR7.5 | A cancelled row (`serviceGuid` absent) never triggers a `/service` calling-points request. The repository also refuses a blank guid as `BadRequest` with no network call. | Unit test of the calling-points path. | Test (C6, BR6.2). | BR6.2 | NFR7 |
| NFR5.1 | The new board path does not open Room, the journey log, a board-cache file, or the timetable SQLite file, and does not import `schedule_poc`. | Diff review: repository I/O is the load gate and the HTTP client only. | Review in Build and Test. | BR6.1 | NFR5 |
| NFR7.6 | A failed load, a 503, a timeout, or a decode miss is returned as `BoardResult.Failure` or `CallingPointsResult.Failure`. The repository does not throw across the seam and does not return a blank success. | Each mapped failure kind is a typed result. | App tests of the load gate and HTTP mapping (BR2.3, BR6.1). | BR2.3, BR6.1 | NFR3, NFR7 |
| NFR4.1 | The Kotlin 503 reason list equals the shared C4 list (`missing`, `deleted`, `locked`, `older-schema`). | The client test compares the list with the shared fixture. | Test (C4, C6). | BR2.3 | NFR4, NFR7 |

## Authentication and authorization

Unchanged. When the app is pointed at the AWS stack, Cognito and the gateway stay as today. This Unit does not change token handling. `SignInRequired` remains the mapping for 401 or 403.

## Compliance

No personal data is held by the board foundation beyond a station code that may appear on a debug timing line. Location stays on the device and is not part of this Unit. No further compliance requirement applies.
