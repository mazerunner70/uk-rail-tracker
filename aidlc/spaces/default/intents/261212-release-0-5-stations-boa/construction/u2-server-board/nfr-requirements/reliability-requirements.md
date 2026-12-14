# Reliability requirements: U2 `u2-server-board`

The board must never fail in a way the apps cannot tell from "the timetable is not readable" (NFR3). This Unit keeps the existing availability of the server container and adds no component that can fail independently. Rule IDs are from `../functional-design/rules.md`.

## Availability targets

| Item | Target |
|---|---|
| Availability of `/board` and `/service` | That of the existing server container; no new target and no new single point of failure |
| Data durability | The timetable file is rebuilt from the daily file; live values are an overlay that a new load clears. No backup is added |
| Recovery | Restart the container; a missing or damaged file gives 503 `missing` or `locked` until the next load |

## Requirements

| ID | Requirement | Measure | How verified | Rules | Upstream |
|---|---|---|---|---|---|
| NFR3.1 | An unreadable timetable gives 503 `{reason}` from the shared list and never a crash, a hang or a 500. | Each of `missing`, `deleted`, `locked`, `older-schema` is answered for `/board` (both modes) and `/service`; the process keeps serving. | Cases `board-503-*` goldens and `unavailable-station-503`. | BR2.7, BR2.9, BR2.10 | NFR3 |
| NFR3.2 | Parameter errors are 400 even when the timetable is unreadable. | A bad `mode` with a locked timetable is 400. | Case `unavailable-station-503`. | BR2.7 | NFR3 |
| NFR3.3 | A bad `BOARD_CUTOVER` never stops the server. | Invalid or empty falls back to 0400 with one warning. | Unit test of the parser and a start-up test. | BR3.1 | NFR3 |
| NFR3.4 | A timetable replaced by the daily load is picked up without a restart. | Each request opens the file itself; the known-station set follows the generation (BR2.8, BR4.13); a request in flight during the swap gets a complete answer from the old file or a 503, never a mixed one. | Test: change the generation between two requests; the station set changes. | BR2.8, BR4.13 | NFR3 |
| NFR3.5 | A database written before this release is read without error. | Scheduled values, status 200 (BR5.7). | Test with a database built without the run-date columns. | BR5.7 | NFR3, NFR4 |
| NFR3.6 | A live update that cannot be applied does not stop the writer and does not damage the data. | The message is written in one transaction as today; an update with no derivable run date is still applied with no run date (BR5.1). | Overlay writer tests. | BR5.1, BR5.2 | NFR3 |
| NFR3.7 | The writer adds the run-date columns safely and repeatedly. | Adding a column that exists is a no-op; two writers racing do not fail. | Test that runs the ensure step twice. | BR5.8 | NFR3, NFR5 |
| NFR3.8 | An unexpected error answers 500 `{error}`, as today, and the connection is closed. | The database handle is closed in every path. | Test with a failing query. | BR2.10 | NFR3 |

## Graceful degradation

| Condition | Behaviour |
|---|---|
| No live values for a run date | Scheduled times only (BR5.4) |
| Live feed idle | The board answers from the schedule; nothing in this Unit depends on the feed |
| Station not in the geo file and timetable unreadable | 503, not 400 (BR2.7) |

## Data integrity and compatibility

| ID | Requirement | Measure | How verified | Rules | Upstream |
|---|---|---|---|---|---|
| NFR5.2 | A request never creates, rewrites or locks the timetable file. | A missing file is still missing after a request; the SHA-256 of the file is the same before and after every request, error paths included. | Hash test (AC5.1.5). | BR2.9 | NFR5 |
| NFR5.3 | No source file of the timetable server imports `schedule_poc`. | A search of `server/src` finds none. | Test (AC5.1.5). | BR2.9 | NFR5 |
| NFR5.4 | The only writes this Unit adds are the two run-date columns and their values, made by the daily load and by the overlay writer, and nowhere else. | No other writer is added. | Review of the diff. | BR5.2, BR5.3, BR5.8 | NFR5 |
| NFR4.4 | A request with none of `mode`, `after`, `before`, `limit` returns today's answer for a fixed database, except the three named changes (public calls only; `serviceDate`, `cutover`, `runDate` added; live values of another run date not shown). | A characterisation test compares the old and new answers field by field. | Test (AC5.2.2, AC5.1.3). | BR6.4 | NFR4 |
| NFR4.5 | The existing `/service` callers, which send only `guid`, see no change except that a pass-through no longer appears in `stops`. | Case `service-no-run-date` and a characterisation test. | Tests. | BR7.3, BR7.4 | NFR4 |
| NFR4.6 | The web screen and its existing tests keep passing against the additive answer. | The web test suite and type-check pass with the new server answer shape in its fixtures. | U3 runs them; U2 supplies the goldens. | BR8.2 | NFR4 |
