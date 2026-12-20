# Security design: U5 `u5-board-first-page`

Defence in depth for a read-only phone screen: location stays on the device, timings stay debug-only and allow-listed, Station info stays on-device catalogue data, and a failed load never becomes a fake empty board. There is no new authentication, authorization or encryption design: the gateway still owns those, and this Unit adds no role, token or stored secret. Requirements are in `../nfr-requirements/security-requirements.md` and `../nfr-requirements/tech-stack-decisions.md`. Functional rules are in `../functional-design/functional-spec.md`. Seams and timeouts are in `contract-summary.md` (C6, C7, C10, C11).

UI kind: performance, scalability, reliability and observability design files are not produced. The patterns those categories need for this Unit are recorded here, in `performance-design.md`, and in `logical-components.md`.

## Layers

| Layer | Design |
|---|---|
| 1 Request | Every U5 `/board` call sends `crs` and `mode` only: open Departures, other-mode Arrivals, Show other mode, refresh and Try again on the session mode. No `toCrs`, window, limit, location, favourite or personal identifier (NFR7.1). Home, the worker and Explore keep the legacy call (NFR4.1). |
| 2 Transport | Existing OkHttp client through U4 `BoardRepository`. 15 s connect and 30 s read. No automatic retry (NFR6.4). |
| 3 Location | Distance uses the existing on-device provider. Latitude and longitude never enter a board query or a timing line (NFR7.1, NFR7.2). |
| 4 Timing | U4 `BoardTimingRecorder`. Lines that fail the allow-list are not written. Release builds write nothing (NFR7.2, NFR8.1). |
| 5 Station info | Sheet fields come from the catalogue `Station` record. They are not logged and not put on `/board` (NFR7.3). |
| 6 Map | "Open station map" starts only that Station's stored `stationMapUrl`. A missing URL hides the control (NFR7.4). |
| 7 Honesty | Refresh failure keeps a good board. First-load failure is a message pane, never NoData (NFR3.1, NFR3.2). |
| 8 Stores | Catalogue reads only. No Room write, journey log, board-cache file, timetable SQLite file, or `schedule_poc` import (NFR5.1). |
| 9 TalkBack | One phrase per row; status word plus colour; contrast test (NFR2.1, NFR2.2). |

## Design points

| ID | Solution |
|---|---|
| NFR7.1 | Request builders take `crs` and `mode` only. Tests assert the query string on open, other-mode, refresh and Try again. |
| NFR7.2 | Recorder allow-list from U4. Tests use a fake sink and assert no `lat` / `lon` text. |
| NFR8.1 | Reuse U4 composition-root `BuildConfig.DEBUG` binding. Disabled recorder: zero sink calls and no timing text on the board. |
| NFR7.3 | Sheet reads the catalogue record. Diff review: no log of address, accessibility or map URL. |
| NFR7.4 | Map action is an intent of the stored URL. Test present and absent URL. |
| NFR7.5 | No Gradle dependency and no credential file added. |
| NFR5.1 | Diff review of I/O: repository plus catalogue lookup. |
| NFR3.1 | Last good board on refresh failure. See performance-design.md NFR3.1 and NFR3.2. |
| NFR2.1 | `RowPhraseBuilder` tests for no-platform and cancelled. Contrast unit test of cyan, amber, magenta, `NeonOnBackground` and `NeonMuted` on the canvas. Status word on every row. |
| NFR2.2 | Accessible names in `frontend-components.md`. 48 dp targets. |
| NFR9.4 | Forbidden chrome tokens absent from strings and models. |
| NFR4.1 | Characterisation that Home, the worker and Explore stay on the legacy board. New path uses `BoardRepository.board` with `mode`. |
| NFR4.2 | `StationDetailViewModel` replaced. Home and the worker stay legacy. |
| NFR5.2 | Keep `trainUid`, `runDate`, `callIndex`; times `HHMM`; dates `YYMMDD`. |
| NFR6.2 | Stateless Compose screen; one `station/{crs}` route. |
| NFR6.6 | JUnit 4, coroutines-test, MockWebServer. No Robolectric. |
| NFR6.7 | Characterise Nearby and Search lists before the Station page is reshaped. |
| NFR6.8 | No line-coverage gate; each changed behaviour has a test tied to US1.1 to US1.4. |
| NFR6.9 | Green means the Android unit suites pass. |

## Patterns not used

No circuit breaker, bulkhead, retry with backoff, or new cache. A failed ask stays a typed failure; Try again is the person's retry. No encryption at rest for a board answer: this Unit stores nothing.

## Authentication and authorization

Unchanged. `SignInRequired` remains the mapping for 401 or 403 and shows FirstLoadError when there is no good board.
