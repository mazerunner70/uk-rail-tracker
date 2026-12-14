# Functional specification: U2 `u2-server-board` (Release 0.5 "Stations & boards")

The behaviour of the server side of the station board: the start-up, the daily load, the live update write, and the three read paths (service-day `/board`, legacy `/board`, `/service`). `entities.md` has the data, `rules.md` has the decisions (`BRx.y`); this file has the order in which things happen and the states things move through. The wire contracts are C1 to C3 in [KDD-008](../../../../../../../../docs/kdd/008-board-contract.md).

Stories this Unit answers for (from `unit-of-work-story-map.md`): US5.1 (public-call filter, 503 reasons, GET-only, golden agreement), US5.2 (window, limit, cutover, service day), US5.8 (mode, calling-order filter, paging flags), and the server parts of US1.2 (cancelled rows kept), US3.1 (strict modes), US3.4 (`earlierCount`, service-day key, windows) and US3.8 (`nextCalls`). The client parts of those stories belong to U3, U4, U5 and U7 and are handed over in `traceability.json`.

## Glossary

| Term | Meaning |
|---|---|
| Pure step | A step that works only on the values handed to it. Every calculation in a workflow below is a pure step; only the steps marked "edge" read the clock, the file, the database or the environment. |
| Edge | The route handler, the database reader, the CIF loader, the overlay writer, the start-up code. |
| Candidate | A schedule with a public call at the requested station on one of the three run dates read. |
| Page | The rows returned: the window, then the limit. |
| Generation | One timetable load (see `entities.md`). |

## Components touched

| Component (components.md) | Change | What it holds |
|---|---|---|
| `ServiceDayModule` (new) | pure | cutover parsing, service date, key, window keys, physical time, delay at the call, effective key (BR3.x, BR4.2, BR4.3) |
| Public-call classifier (new, inside the CIF code and shared with the read) | pure | BR1.1 to BR1.5 |
| `BoardQueryService` (changed) | pure core, edge for the queries | the pipeline BR4.4: candidates, filters, order, window, limit, paging counts, nextCalls, rows |
| `TimetableHttpApi` (changed) | edge | parameter validation, the check order, the 400/503 bodies, `/service` parameters |
| `ServiceDetailQuery`, `TimetableReader` | edge | `/service` query unchanged in shape; reader gains the run-date column check |
| CIF loader (`cif.ts`, `sqliteReplacer.ts`, `sqliteSchema.ts`) | edge | BR1.4, BR5.8 |
| Overlay writer (`overlayWriter.ts`) | edge | BR5.1 to BR5.3, BR5.8 |

## Workflow W1: start-up

1. Read `BOARD_CUTOVER`. Apply BR3.1 (pure parse). IF it falls back and was set, log one warning.
2. Read the geo file once (existing). Keep the set of geo codes.
3. Serve. The timetable-station set is not read now; it is read on the first service-day request of each generation (W4 step 6).

## Workflow W2: the daily load (CIF loader)

1. For each schedule's intermediate location record, read the public arrival and departure columns (blank falls back to the working time; "0000" does not, BR1.4).
2. Classify the pair with the shared pure function: origin and destination keep a "0000" (BR1.3); an intermediate stop goes through Rule A then Rule B (BR1.1, BR1.2).
3. Store the cleaned times. A stop with no public time left is stored with null times and the activity "pass".
4. Create the schema with the run-date columns and no live values (BR5.8). A new load is a new generation.
5. Derive the day records as today (`resolveServiceDays`); nothing about them changes.

## Workflow W3: a live update is written (overlay writer)

1. Resolve the schedule of the update as today (by `rid`, else by train identity and `ssd`).
2. Work out the update's run date (BR5.1).
3. IF the update is a train status: for each named location that matches a stored call, apply BR5.2 (merge when the run date is the same, replace when it differs), set `liveRunDate`.
4. IF the update is a schedule change: set or clear the day record's cancelled flag for that run date, as today.
5. IF it is a deactivation: set the schedule status as today (BR5.3).
6. Record the update with its run date and event tags (BR5.3). One transaction per message, as today.

### State machine S1: the live values of one stored call

```
        no live values
              |  update for date D
              v
  +--> live values of D  --update for D (merge, BR5.2)--+
  |           |                                         |
  |           +-----------<-----------------------------+
  |           |  update for date D' (replace, BR5.2)
  |           v
  +----- live values of D'
  (a new load, BR5.8: back to "no live values")
```

| From | Event | To | Rule |
|---|---|---|---|
| none | update for D | values of D, `liveRunDate` D | BR5.2 |
| values of D | update for D | values of D, fields the update lacks are kept | BR5.2 |
| values of D | update for D' (D' differs) | values of D' only; nothing of D is kept | BR5.2 |
| any | a new load | none | BR5.8 |

A board row on run date R shows the call's values only while the state is "values of R" (BR5.4).

## Workflow W4: service-day `/board` (C1)

1. **Edge: validate.** Parse the parameters (first value of a repeated one). Choose the mode (BR2.1). Check `crs`, `toCrs`, `mode`, `after`, `before`, `limit` (BR2.2 to BR2.6). Any failure: 400 `{error}`. No database is touched.
2. **Edge: open.** Open the timetable read-only (BR2.9). Unreadable: 503 `{reason}` (BR2.7).
3. **Edge: clock.** Read London now once: `calendarDate`, `nowHhmm`. Work out `serviceDate` (BR3.2). The cutover is the one from W1.
4. **Pure: window.** Work out the start and end keys of the window (BR3.4). The check that `after` is not later than `before` (BR2.5) needs only the cutover, so it already ran in step 1.
5. **Edge: station check.** crs and toCrs are known stations (BR2.8): geo set first, then the timetable set for the generation. Unknown: 400.
6. **Edge: the timetable-station set.** Read the generation (a lookup). IF it differs from the kept one THEN read the distinct station codes that have a public call and keep them with the generation (BR4.13).
7. **Edge: query 1 (candidates).** For the run dates S-1, S, S+1 read the schedules with a public call at `crs`: for every stop the order, station code and scheduled public times; for the stops at `crs` also the forecast times, platform and live run date; and the day record's cancelled flag (BR4.13, BR4.14, BR3.6).
8. **Pure: calls.** For each candidate run: build the PublicCallView (BR1.5, BR1.7); give the public times physical times (BR3.5); find the public calls at the station; number them (`callIndex`, BR4.5); for each, keep it when its physical time of the kind BR4.1 names is in the service day (BR3.6).
9. **Pure: filters.** Strict mode (BR4.6), then the calling-order filter (BR4.7).
10. **Pure: keys.** For each remaining call: apply the run-date check to this call's own live values (BR5.4), then the scheduled key (BR3.3), the delay at the call (BR4.2) and the effective key (BR4.3). The delay at the call needs only this station's call, which query 1 already holds, so no other read is needed to order and window the calls.
11. **Pure: paging counts, window, order, limit.** The paging counts on the filtered set (BR4.11); the window (BR4.8); the order (BR4.9); the limit and the ceiling (BR4.10).
12. **Edge: queries 2 and 3.** For the schedules of the rows returned only, load the live columns of all their stops (query 2) and their recorded updates for the row run dates (query 3), each in one batch (BR4.13).
13. **Pure: rows.** For each returned call build the row: date-checked values (BR5.4, BR5.5), status and the service-wide delay (BR5.6), reached and next and board time (BR4.15), `nextCalls` (BR4.12), cancelled form (BR4.14).
14. **Edge: answer.** 200 with the C1 body; the paging fields, `appliedLimit` and `ceilingCut` set by BR4.10 and BR4.11. An empty list is a normal 200.

### State machine S2: a request

```
 received --(BR2.1..2.6 fail)--> 400
 received --(valid)-----------> validated
 validated --(cannot open)-----> 503
 validated --(opened)----------> opened
 opened --(code unknown)-------> 400
 opened --(codes known)--------> answering
 answering --(unexpected error)-> 500
 answering --(done)------------> 200 (rows, or empty)
```

Every state has exactly one next step, so a request ends in one status; the order is BR2.7.

## Workflow W5: legacy `/board` (C2)

1. **Edge: validate.** IF `crs` is missing or empty THEN 400 `{error: "crs required"}` (BR2.10). Open the timetable; unreadable is 503. No known-station check; an unknown `crs` gives an empty list (BR6.1).
2. **Edge: clock.** London now: `calendarDate`, `nowHhmm`; `serviceDate` is `calendarDate` (BR6.1); cutover as W1.
3. **Edge: query.** The day records of `calendarDate` with a public call at `crs`, the stops of those schedules (scheduled), then the live values of those schedules, and the recorded updates for `calendarDate` (BR4.13 applies in spirit: a fixed number of queries).
4. **Pure.** One row per service for its first public call at `crs` (BR6.1); `toCrs` as BR6.1; BR5.4 and BR5.5 with run date `calendarDate`; status and delay (BR5.6); cancelled rows (BR4.14); order (BR6.2).
5. **Edge: answer.** 200 with the C2 body (BR6.3).

## Workflow W6: `/service` (C3)

1. **Edge: validate.** `guid` required; `runDate`, when present, six digits (BR7.1). Failure: 400. Open: unreadable 503.
2. **Edge: query.** The schedule by `guid`; none: 404. Its stops (scheduled and live), its recorded updates.
3. **Pure.** Public calls only (BR7.4). IF `runDate` is given THEN apply BR5.4 and BR5.5 with it and keep only the updates recorded for it (BR7.2) ELSE no date filter (BR7.3).
4. **Edge: answer.** 200 with the C3 body.

## Edge cases the design settles

| Case | Behaviour | Rule |
|---|---|---|
| A train passes the station (marked or raw `0000/0000`) | Not a row; does not change `callIndex`, `earlierCount`, `nextCalls` of others | BR1.1, BR1.5, BR1.7 |
| Arrival 2201, departure 0000 | Public call by its arrival at 22:01; departure absent | BR1.2 |
| Arrival 2359, departure 0000 | Real midnight departure kept | BR1.2 |
| Train starts 23:50 on D, calls 00:20 | Row run date D, in service day D | BR3.5, BR3.6 |
| Train starts 00:10 on D+1, calls 00:30 | Row run date D+1, in service day D | BR3.6 |
| 03:55 train expected 04:05 | Effective key 1445; in the day of its scheduled time; no `before` keeps it; `before` equal to the cutover drops it | BR3.4, BR4.8 |
| Forecast 23:58 on a 00:05 call | Early by 7 minutes; no false extra day; delay 0 | BR3.5, BR4.2 |
| Forecast recorded for D, row for D+1 | Row shows scheduled values only | BR5.4 |
| Update for D+1 after values of D | The call holds only the D+1 values | BR5.2 |
| Deactivation recorded for D | Row on D is deactivated; row on D+1 is not | BR5.5 |
| Loop calling twice, `toCrs` between | One row per qualifying call, `callIndex` 0 and 1 | BR4.5, BR4.7 |
| Limit 500 | Clamped to 200; `appliedLimit` 200 | BR4.10 |
| 205 calls, no limit | 200 rows, `ceilingCut` true, `hasMoreAfter` true | BR4.10, BR4.11 |
| Known station with no calls | Empty 200 | BR2.8, BR4.11 |
| Code in the geo file, timetable locked | 503, not 400 | BR2.7 |
| Invalid `mode`, timetable locked | 400 | BR2.7 |
| Cancelled run, time already past | Row kept, `serviceGuid` null | BR4.14 |
| Database from before this release | 200 with scheduled values only | BR5.7 |

## Derived views

### Entity-relationship diagram (derived from `entities.md`)

```mermaid
erDiagram
    SCHEDULE ||--o{ STORED_CALL : has
    SCHEDULE ||--o{ DAY_RECORD : "runs or is cancelled on"
    SCHEDULE ||--o{ RECORDED_UPDATE : receives
    STORED_CALL }o--|| PUBLIC_CALL_VIEW : "public ones form"
    PUBLIC_CALL_VIEW ||--o{ PUBLIC_STOP : lists
    PUBLIC_CALL_VIEW ||--o{ BOARD_CALL : "yields at one station"
    BOARD_CALL ||--|| BOARD_ROW : "becomes"
    BOARD_ROW }o--|| BOARD_ANSWER : "is in"
    BOARD_REQUEST ||--|| BOARD_ANSWER : "gets"
    SERVICE_DAY_CLOCK ||--o{ BOARD_CALL : "places in a day"
    KNOWN_STATION_SET ||--o{ BOARD_REQUEST : "checks"
    SCHEDULE ||--o{ SERVICE_DETAIL : "described by"
```

Text fallback: a schedule has stored calls, day records and recorded updates. The public stored calls form a public-call view, which lists public stops and yields board calls at one station. The service-day clock places each board call in a day. A board call becomes a board row, and rows make up a board answer, the answer to one board request. The known-station set checks the codes of a request. A schedule is described by a service detail.

### Rules summary (derived from `rules.md`)

| Group | Rules | Subject |
|---|---|---|
| 1 | BR1.1 to BR1.7 | Public calls: Rule A, Rule B, origin and destination, loader, read guard, passes stay stored, public-only |
| 2 | BR2.1 to BR2.10 | Mode choice, parameter validation, check order, known stations, read-only and GET-only, failure bodies |
| 3 | BR3.1 to BR3.8 | Cutover, service date, key, window ends, physical time, day selection, unique identity, clock changes |
| 4 | BR4.1 to BR4.15 | Time kind, delay, effective key, filter order, call index, strict mode, calling order, window, order, ceiling, paging counts, hint, query shape, cancelled rows, reached and next |
| 5 | BR5.1 to BR5.8 | Run date of an update, replace-not-merge, per-date tags and deactivation, date-checked display, status, old databases, schema |
| 6 | BR6.1 to BR6.4 | Legacy mode |
| 7 | BR7.1 to BR7.4 | `/service` |
| 8 | BR8.1 to BR8.2 | Fixture agreement, additive changes |

## How the design is tested

The server asserts the shared fixture (BR8.1): every server-scope case and golden through one driver that builds a synthetic database from the case's services. The pure steps (classifier, cutover parser, key, window, physical time, delay, filters, order, paging counts) also have their own unit tests, so a failure points to one function. The loader gets a synthetic `.mca` test (AC5.1.1) and the writer gets run-date tests (BR5.2, BR5.3). The hash and route-inventory tests are BR2.9. Test levels and volume are set in NFR Requirements and Code Generation (Standard test strategy).
