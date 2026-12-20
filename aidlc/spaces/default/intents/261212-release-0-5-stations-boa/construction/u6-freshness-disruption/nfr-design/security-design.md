# Security design: U6 `u6-freshness-disruption`

Defence in depth for a read-only phone screen that now stores a saved copy: the file stays in app private storage, holds only the C12 payload, never Room, and never location. There is no new authentication, authorization or encryption design: the gateway still owns those, and this Unit adds no role, token or stored secret. Requirements are in `../nfr-requirements/security-requirements.md` and `../nfr-requirements/tech-stack-decisions.md`. Functional rules are in `../functional-design/functional-spec.md`. Seams are in `contract-summary.md` (C6, C7, C10, C12).

UI kind: scalability, reliability and observability design files are not produced. The patterns those categories need for this Unit are recorded here, in `performance-design.md`, and in `logical-components.md`.

## Layers

| Layer | Design |
|---|---|
| 1 Request | Poll and refresh keep the U5 default `/board` call: `crs` and `mode` only. The cache never adds a query parameter (NFR7.2, NFR4.1). |
| 2 Transport | Existing OkHttp client through U4 `BoardRepository`. 15 s connect and 30 s read. No automatic retry (NFR6.4). |
| 3 Saved copy | C12 JSON only: format version, CRS, service date, cutover, fetch time, last-opened time, decoded answer. No latitude, longitude, favourite or personal identifier (NFR7.1). |
| 4 Store isolation | `BoardCache` takes a directory under app private files / `board-cache`. That directory is not the Room database directory. No Room type, journey log, or timetable SQLite file (NFR5.1, NFR5.2). |
| 5 Atomic write | Temp file then rename. Disk full leaves the previous file (NFR5.2). |
| 6 Timing | U4 `BoardTimingRecorder` / `BoardTimingSink`. Allow-listed lines only. Release builds write nothing (NFR8.1). |
| 7 Honesty | Failed live load with a copy or last good board keeps that board and marks Stale (NFR3.1). |
| 8 TalkBack | Pill shows the state word. Chip close is named. Stale/Live announced once. Poll does not move focus (NFR2.1, NFR2.2). |
| 9 Supply chain | No new Gradle dependency, secret, or `schedule_poc` import (NFR7.3, NFR5.3). |

## Design points

| ID | Solution |
|---|---|
| NFR7.1 | Cache write test parses JSON keys and asserts they are the C12 set only. |
| NFR7.2 | Request-builder tests: poll and refresh query strings carry `crs` and `mode` only. |
| NFR7.3 | No Gradle dependency and no credential file added. |
| NFR5.1 | Constructor takes a directory. Test asserts the path is not under the Room database directory. Diff review: no Room, journey log or SQLite open. |
| NFR5.2 | Files under app files / `board-cache` / `<CRS>.json`. Write-then-rename tests, including a failed rename that leaves the previous file. |
| NFR5.3 | Diff review: no `schedule_poc` import. |
| NFR5.4 | LRU of 10. Opening a Station updates `lastOpenedAt`. Re-writing the same Station does not grow the count. |
| NFR8.1 | Reuse U4 debug binding. Disabled recorder: zero sink calls. |
| NFR2.1 | Pill text always includes Live, Cached or Stale. Announcement events tested. Residual: platform focus. |
| NFR2.2 | Spoken age keeps "ago". Chip close name "Dismiss disruption". 48 dp close target. |
| NFR3.1 | Last good or cached board on refresh failure. See performance-design.md NFR3.1 and NFR3.2. |
| NFR4.1 | Characterisation that Home, the worker and Explore stay on the legacy board. U6 adds no `/board` parameter. |
| NFR6.2 | Saved copy is JSON via the existing serializer, not DataStore or Room. |
| NFR6.5 | Virtual time for the poll. JUnit 4. No Robolectric. |
| NFR6.6 | Characterise `DeriveBoardDisruption` first; then agreement test with `BoardDisruptionRule`. |
| NFR6.7 | No line-coverage gate; tests tied to US2.1, US2.2, US2.3 and AC1.3.6. |
| NFR6.8 | Green means the Android unit suites pass. |

## Patterns not used

No encryption at rest beyond app-private files: the payload is the same timetable answer already shown on the board. No new cache of location. No circuit breaker or retry with backoff.

## Authentication and authorization

Unchanged. `SignInRequired` with a good or cached board keeps that board and marks Stale. With no board it stays FirstLoadError.
