# Security design: U4 `u4-android-board-foundation`

Defence in depth for a read-only phone client: decode additively, map every failure to data, keep timings debug-only and allow-listed, and send no location. There is no new authentication, authorization or encryption design: the gateway still owns those, and this Unit adds no role, token or stored secret. Requirements are in `../nfr-requirements/security-requirements.md` and `../nfr-requirements/tech-stack-decisions.md`. Functional rules are in `../functional-design/rules.md` and the step order is in `../functional-design/functional-spec.md`. Seams and timeouts are in `contract-summary.md` (C6, C8, C9).

Library kind: performance, scalability, reliability and observability design files are not produced. The patterns those categories need for this Unit are recorded here and in `logical-components.md`.

## Layers

| Layer | Design |
|---|---|
| 1 Request | The new repository always sends `crs` and `mode`, plus optional `toCrs`, `after`, `before` and `limit`. It never adds location, favourites or a personal identifier (NFR7.2). Legacy `getBoard(crs, toCrs)` and `getService(guid)` stay unchanged (NFR4.2). |
| 2 Transport | Existing OkHttp client, 15 s connect and 30 s read, no automatic retry (NFR6.4, `contract-summary.md` Q6 A). |
| 3 Decode | kotlinx.serialization with additive defaults for missing fields and `ignoreUnknownKeys` so unknown keys succeed (NFR6.3, NFR7.3). A body that cannot decode is `BoardFailure.Decode`. |
| 4 Result | Every HTTP, timeout, transport, load-gate and decode outcome is `BoardResult` or `CallingPointsResult` data. The repository does not throw across the seam (NFR4.3, NFR7.6, NFR3.1). `/service` 404 is `CallingPointsResult.NotFound`. |
| 5 Calling points | A blank `serviceGuid` is refused as `BadRequest` with no network call. A cancelled row never asks (NFR7.5). |
| 6 Timing | `BoardTimingRecorder` writes only when `enabled` is true. Each line must match the allow-list or it is not written. Latitude and longitude never appear (NFR7.1, NFR8.1). |
| 7 Stores | The new path does not open Room, the journey log, a board-cache file, or the timetable SQLite file, and does not import `schedule_poc` (NFR5.1). |

## Design points

| ID | Solution |
|---|---|
| NFR7.1 | One allow-list regex on the sink: `BoardTiming: (tap_to_first_board\|board_request\|poll_to_refresh) ms=[0-9]+( kind=(warm\|cold))?( crs=[A-Z]{3})?`. A line that fails is dropped. Tests use a fake sink and assert no `lat`/`lon` text. |
| NFR8.1 | This Unit binds `enabled` to the debug build at the composition root (`BuildConfig.DEBUG` when the `:app` graph constructs the recorder). Domain tests pass `enabled` true or false and do not read `BuildConfig`. Disabled: zero sink calls. |
| NFR7.2 | Request builders take only the C6 / C3 fields. Diff review and URL assertions in client tests. |
| NFR7.3 | Board Json uses `ignoreUnknownKeys = true` and the BR2.1 defaults. Golden responses with extra keys still decode; a truncated body returns Decode. |
| NFR7.4 | No Gradle dependency and no credential file added. Diff review in Build and Test. |
| NFR7.5 | `callingPoints` returns `BadRequest` immediately when the guid is blank. The expand path never calls it when `serviceGuid` is absent. |
| NFR5.1 | Repository I/O is the existing load gate plus the HTTP client. Review of the diff. |
| NFR7.6 | Failures stay typed results. The new board and calling-points path does not log a raw body, token, or stack that carries request secrets. Existing client logging, if any, stays at the current coarse level. |
| NFR4.1 | The Kotlin 503 reason list is compared with the shared C4 fixture in a client test. |
| NFR4.2 | Legacy request builders are unchanged; characterisation covers Home and the worker. |
| NFR4.3 | Mapping table: 503 reasons, 400, 401/403, timeout, transport, 500, decode, and `/service` 404 as `NotFound`. |
| NFR6.1 | Pure rules stay in `:domain`; HTTP, load gate and log sink stay in `:app`. |
| NFR6.2 | Injected `Europe/London` clock; tests also run with another JVM default zone. |
| NFR6.3 | Existing DTOs gain additive fields with defaults; Json ignores unknown keys. |
| NFR6.4 | Keep today's timeouts and no retry. A later 15 s poll is U6, not a retry inside this Unit. |
| NFR6.5 | JUnit 4, coroutines-test, MockWebServer. |
| NFR6.6 | Domain tests assert every current `android` fixture case and the `explore` cases against unchanged `StationVBoard`. |
| NFR6.7 | Characterisation of Home and the worker on the legacy path before the new repository lands. |
| NFR6.8 | No line-coverage gate; each changed behaviour has a test tied to its story. |
| NFR6.9 | Green means `:domain:test` and `:app:testDebugUnitTest` pass. |
| NFR1.1 | Land the recorder first. The 1-second warm median is recorded once in U6. |
| NFR1.2 | Projector and clock do no I/O; the caller passes `nowKey`. |
| NFR3.1 | No cache in `BoardRepository`. Last-good paint is U5 and U6. |
| NFR9.1 | Missing or suppressed platform becomes null and `platformDisplay` the em dash. |
| NFR10.1 | The client can send window fields when a later Unit supplies them. This Unit does not plan a window and does not drop rows the answer holds. |
| NFR5.2 | Keep store names `trainUid`, `runDate`, `callIndex`; times `HHMM`; dates `YYMMDD`. |

## Patterns not used

No circuit breaker, bulkhead, retry with backoff, or new cache. The contract keeps a failed ask as a typed failure; the next person action or later poll is the retry. No encryption at rest for the board answer: this Unit stores nothing.

## Authentication and authorization

Unchanged. `SignInRequired` remains the mapping for 401 or 403 from the gateway.
