# Security requirements: U6 `u6-freshness-disruption`

The saved copy, the poll and the disruption chip stay on the device and add no new server call shape (`requirements.md` NFR5, NFR7). This Unit writes JSON files under the app's private files folder, never Room. Functional rules are in `../functional-design/functional-spec.md`. The saved-copy schema is C12 in `contract-summary.md`. The stack is the existing Android app in `technology-stack.md`.

## Threats considered

| Threat | Relevance | Treatment |
|---|---|---|
| Location or a personal value written into a board-cache file | NFR7: cache holds no location | NFR7.1 |
| Cache file readable outside the app, or written into the Room directory | Private files; Room stays separate | NFR5.1, NFR5.2 |
| A cache write that also opens Room or the journey log | Destructive Room migration must not clear the cache, and the cache must not touch the journey log | NFR5.1 |
| Timing or chip logs that carry latitude or longitude | Debug timings stay allow-listed | NFR7.2, NFR8.1 |
| A new secret, dependency or endpoint | Supply chain | NFR7.3 |
| Importing `schedule_poc` | Forbidden | NFR5.3 |
| A failed live load blanking a cached board | Honesty of the board | NFR3.1 |
| Chip or pill colour as the only cue | NFR2 | NFR2.1 |

## Requirements

| ID | Requirement | Measure | How verified | Upstream |
|---|---|---|---|---|
| NFR7.1 | A saved-copy file holds only the C12 payload: format version, CRS, service date, cutover, fetch time, last-opened time, and the decoded board answer. No latitude, longitude, favourite list or personal identifier. | Parsed JSON keys are the C12 set only. | Cache write test (AC2.2.6). | NFR7 |
| NFR7.2 | Board requests stay the U5 default shape. The cache never causes a request to send location. | Query strings carry `crs` and `mode` only. | Request-builder tests. | NFR7 |
| NFR7.3 | No new secret and no new runtime dependency. | Android Gradle dependencies unchanged; no new credential file. | Diff review. | NFR7 |
| NFR5.1 | `BoardCache` takes a storage directory, has no Room type, and that directory is not inside the Room database directory. It never opens the journey log or the timetable SQLite file. | Constructor and wiring review; directory path test. | Unit test and diff review (AC2.2.6). Residual: the Room destructive migration cannot be run in a unit test. | NFR5 |
| NFR5.2 | Cache files live in the app private files folder, one file per Station, written atomically. | Path under app files / `board-cache`; write-then-rename. | Cache unit tests (C12). | NFR5 |
| NFR5.3 | This Unit does not import `schedule_poc`. | Diff review. | Review in Build and Test. | NFR5 |
| NFR8.1 | Timing output, including the NFR1 record, exists only in debug builds. Release builds write no timing line. | Disabled recorder writes nothing. | App tests of the recorder flag. | NFR8 |
| NFR2.1 | The pill always shows the state word. The chip close control has an accessible name. A change to Stale or back to Live is announced once. A poll does not move TalkBack focus. | Unit tests of announcement events and pill text. Residual: platform focus behaviour. | Tests (AC1.3.6). No device TalkBack run. | NFR2 |
| NFR3.1 | A failed refresh with a good or cached board keeps that board and marks Stale. | See performance NFR3.1 and NFR3.2. | Session tests. | NFR3 |
| NFR4.1 | Home, the worker and Explore keep the legacy board call. U6 adds no new `/board` parameter. | Characterisation that those callers are unchanged. | Tests. | NFR4 |

## Authentication and authorization

Unchanged. Cognito and the gateway stay as today. `SignInRequired` with a good or cached board keeps that board and marks Stale. With no board it stays FirstLoadError.

## Compliance

Location is not stored in the cache and is not sent to the server. The saved copy is timetable payload already shown on the board. No further compliance requirement applies.
