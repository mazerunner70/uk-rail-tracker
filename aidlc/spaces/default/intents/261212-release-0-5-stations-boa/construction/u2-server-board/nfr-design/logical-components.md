# Logical components: U2 `u2-server-board`

The logical inventory for Infrastructure Design (which, for this release, adds nothing: the Unit is built into the existing server container). Components are named as in `inception/domain-design/components.md` where they exist; new ones are marked. "Pure" means no clock, file, environment or database.

| Component | Kind | Failure domain | Rules | NFR patterns applied |
|---|---|---|---|---|
| `TimetableHttpApi` (changed) | edge: route table, validation calls, error mapping | the request | BR2.1 to BR2.10, BR7.1, BR7.5 | validation first, fixed error bodies (NFR7.1 to NFR7.5, NFR3.1, NFR3.2) |
| Validators (new) | pure | none | BR2.2 to BR2.6, BR7.1 | NFR7.2 |
| `ServiceDayModule` (new) | pure | none | BR3.1 to BR3.5, BR4.2, BR4.3, BR3.8 | NFR3.3, NFR8.1 |
| Public-call classifier (new) | pure, used by the CIF loader and by the read | none | BR1.1 to BR1.5 | NFR3.5 |
| `BoardQueryService` (changed): statements | edge: S1 to S4 in `board/statements`, one read transaction | the request | BR4.13 | NFR1.3, NFR7.1, NFR10.6 |
| `BoardQueryService` (changed): pipeline | pure | none | BR3.6, BR4.1 to BR4.12, BR4.14, BR4.15, BR5.4 to BR5.6 | NFR1.1, NFR10.1 to NFR10.3 |
| Live-overlay resolver (new) | pure: the run-date check over stored values and updates | none | BR5.4 to BR5.6 | NFR3.5 |
| `KnownStationRegistry` (new) | edge: memo of the timetable-station set per generation | the process (disposable) | BR2.8 | NFR1.4, NFR3.4 |
| `ServiceDetailQuery` (changed) | edge plus pure | the request | BR7.2 to BR7.4 | NFR1.8, NFR4.5 |
| `TimetableReader` (unchanged contract) | edge: read-only open, failure reasons | the request | BR2.9 | NFR5.2, NFR3.1 |
| CIF loader and schema (changed) | edge | the daily load | BR1.4, BR5.8 | NFR3.7, NFR4.2 |
| Overlay writer (changed) | edge | the writer worker | BR5.1 to BR5.3, BR5.8 | NFR3.6, NFR3.7, NFR7.8 |
| Benchmark helper (new, test only) | test | none | none | NFR8.5 |

## Failure domains and blast radius

| Domain | A failure here | Reaches |
|---|---|---|
| A request | one 4xx, 5xx or 503 | that request only |
| The reader's file | 503 `missing`, `deleted`, `locked` or `older-schema` | every board request until the file is fine; `/network`, `/pair` and `/service` share the file and the reasons |
| The writer worker | no new live values | boards show schedule values (delay 0); nothing else |
| The daily load | a new generation | caches keyed by generation reset; the live columns restart empty |
| The process memo | lost on restart | one extra query per station set |

## Shared resources

| Resource | Shared by | Isolation |
|---|---|---|
| The timetable SQLite file | reader, writer, loader | write-ahead log; reader read-only with one snapshot per request; one writer worker |
| The geo file | `crs` check and `/network-map` | read once at start-up |
| Settings (`BOARD_CUTOVER`) | the board only | read once at start-up |

## Handover to Infrastructure Design

Nothing is deployed, scaled or provisioned by this Unit: it goes into the existing server container, adds no port, volume, variable other than the optional `BOARD_CUTOVER`, or service. The one environment addition for the container and compose files is `BOARD_CUTOVER` (optional, default `0400`).
