# KDD-008 — Board contract (Release 0.5 "Stations & boards")

The one authoritative copy of the agreements between the server, the web screen and the Android app for the station board: the wire contracts C1 to C3, the shared fixture folder C4 and its case format, the catalogue agreement check C5, and the saved copy of a board C12. It is owned by Unit U1 (`u1-foundations`) and was copied here from the record of how the contracts were reached (`contract-summary.md` in the release's AI-DLC record). From now on this document is the specification; a change to it follows the ownership and change rules below.

## Glossary

| Term | Meaning |
|---|---|
| Board answer | The JSON returned by `GET /board`. |
| Service-day mode, legacy mode | A request with any of `mode`, `after`, `before` or `limit` is service-day mode (C1). A request with none of them is legacy mode (C2, ADR-018). `toCrs` alone stays legacy. |
| Service day, cutover | The run of times from the cutover (server setting `BOARD_CUTOVER`, default `04:00`) to just before the next one. Before the cutover, "now" still belongs to the previous service day. |
| `serviceDate` | The service day a board answer belongs to, as `YYMMDD`. `calendarDate` is the London date of the request. |
| `HHMM` | A four-digit London clock time such as `0805`. The board times, `after`, `before` and `cutover` on the wire are all `HHMM`. |
| Strict mode | `departures` keeps calls that depart here; `arrivals` keeps calls that arrive here. |
| Calling-order filter | `toCrs`: keep only calls after which the train also calls, later, at that station. |
| Service-day key | Minutes since the cutover for a clock time, `0` to `1439`. A time before the cutover sorts after the evening. |
| Effective key | The service-day key of a call's scheduled time plus its delay at the call; it can exceed 1440. Ordering, windows and "upcoming" use it (Time rules). |
| Delay at the call | Expected time minus scheduled time, the short way round midnight; 0 when there is no forecast or the train is early (D14). Not the row's `delayMinutes`. |
| Row ceiling | The server's hard maximum number of rows in one service-day answer: 200. |
| `appliedLimit` | The limit the server used: the requested limit, or 200 if there was none or it was above 200. |
| `ceilingCut` | True when the row ceiling, not a smaller limit, shortened the answer. |
| `earlierCount` | How many rows of this mode and filter lie before the window start. It feeds "Earlier · N trains". |
| `callIndex` | The position of a call among the service's public calls at this station; a loop that calls twice gives two rows. |
| `nextCalls` | The calling hint: up to 3 public calls after this one (before it in Arrivals). |
| Public call | A calling point with at least one real public arrival or departure time. `0000` on an intermediate stop means "no public time"; a `0000` in one field only is "no time" for that field. |
| Known station | A code accepted for `crs` or `toCrs`: in the server geo file, or with at least one public call in the loaded timetable. |
| Run date, `runDate` | The `YYMMDD` date a run of a schedule starts on. One service-day answer can hold rows of two run dates. Live values are recorded per run date. |
| Golden response | A saved example answer in the shared fixture folder that the server, web and Android all assert. |
| Additive field | A new field that old clients ignore. The answer may only grow in this way. |
| Scope | Which consumer asserts a case: `server`, `android`, `web` or `explore`. |
| Case | One file in `board/cases/`: the input (`now`, `cutover`, `rows`), the `requests`, and the `expected` values per scope. |
| `-client` case | The case that holds a raw answer (`rows.answer`) and the expected client projections, beside the server case with the same stem that holds synthetic services and the expected answers. |
| Fixture folder | `apps/local-timetable/contract/board/`: `reasons.json`, `cases/`, `golden/`. |
| Fixture loader | `contract/src/boardFixture.ts` (U1): reads and checks the fixture folder. Not the CIF loader, which is the server code that reads the daily timetable file. |
| D14, D15 | Decisions: D14 an early train adds no delay; D15 clock-change days are inexact and accepted. |

## Contracts

| # | Contract | Provider | Consumers | Owner |
|---|---|---|---|---|
| C1 | `GET /board`, service-day mode | U2 server | U4 Android | U2 |
| C2 | `GET /board`, legacy mode | U2 server | U3 web, existing callers | U2 |
| C3 | `GET /service` | U2 server | U4 Android, U3 web | U2 |
| C4 | Shared fixture folder and 503 reason list | U1 | U2, U3, U4, U7 | U1 |
| C5 | Catalogue agreement check | U1 | The three station lists | U1 |
| C12 | The saved copy of a board | U6 | U5, U6 | U6 |

U3 and U4 are built against the golden responses and cases of C4, not against running U2 code. The check against the real server is a Build and Test activity.

## C1. `GET /board`, service-day mode

The Android app always sends `mode`, so it always gets service-day mode. C1 and C2 are one route; the request parameters choose the mode.

```yaml
openapi: 3.0.3
info:
  title: Local timetable board, service-day mode
  version: "0.5"
  description: >
    Service-day mode is selected by any of mode, after, before or limit.
    Calls are chosen by service day (ADR-017), then public calls only, then strict mode,
    then the calling-order filter (toCrs), then the window, then the limit, in that order.
    Every invalid parameter is 400 and is checked before any board query runs. A station code outside the
    geo file is checked against the stations seen in the timetable (see Data rules).
paths:
  /board:
    get:
      operationId: getBoardServiceDay
      parameters:
        - name: crs
          in: query
          required: true
          description: >
            Station code, trimmed. Case-sensitive, upper case. A code that is not a known station (see
            "Data rules": the geo file, plus the stations that have a public call in the loaded timetable)
            is 400. A known station that has no calls gives an empty 200.
          schema: { type: string, pattern: "^[A-Z]{3}$" }
        - name: toCrs
          in: query
          required: false
          description: >
            Keep only calls after which the train also calls at this station, as a public call, later in
            calling order (a loop that calls here twice gives one row per qualifying call). Applied before
            the limit. Trimmed; empty means absent. A code that is not a known station is 400. A value equal to
            crs is 400.
          schema: { type: string, pattern: "^[A-Z]{3}$" }
        - name: mode
          in: query
          required: false
          description: >
            departures keeps calls that depart here; arrivals keeps calls that arrive here.
            Omitted keeps every public call at the station (today's meaning). Present but empty is 400.
          schema: { type: string, enum: [departures, arrivals] }
        - name: after
          in: query
          required: false
          description: Window start, inclusive, on the effective key. Present but empty is 400.
          schema: { type: string, pattern: "^([01][0-9]|2[0-3])[0-5][0-9]$" }
        - name: before
          in: query
          required: false
          description: >
            Window end, exclusive, on the effective key. A value equal to the cutover means the end of the
            service day (key 1440); after equal to the cutover is key 0, so both equal to the cutover is the
            whole day. after later than before (as keys) is 400; after equal to before is an empty window
            (an empty 200). Present but empty is 400.
          schema: { type: string, pattern: "^([01][0-9]|2[0-3])[0-5][0-9]$" }
        - name: limit
          in: query
          required: false
          description: >
            A whole number of 1 to 999999999, digits only (no sign, no decimal, no leading zero).
            A value above the row ceiling (200) is accepted and clamped to it; appliedLimit and ceilingCut
            tell the client. 0, negatives, decimals, non-numbers and an empty value are 400.
          schema: { type: string, pattern: "^[1-9][0-9]{0,8}$" }
      responses:
        "200":
          description: The board answer.
          content:
            application/json:
              schema: { $ref: "#/components/schemas/BoardAnswer" }
        "400":
          description: Invalid parameter.
          content:
            application/json:
              schema: { $ref: "#/components/schemas/ApiError" }
        "500":
          description: Unexpected server failure (the existing catch-all). Not a contract case; clients treat it as a server error.
          content:
            application/json:
              schema: { $ref: "#/components/schemas/ApiError" }
        "503":
          description: The timetable cannot be read.
          content:
            application/json:
              schema: { $ref: "#/components/schemas/Unavailable" }
components:
  schemas:
    ApiError:
      type: object
      required: [error]
      properties:
        error: { type: string, description: "Human-readable text. Clients use the status and the presence of this key, never the wording." }
    Unavailable:
      type: object
      required: [reason]
      properties:
        reason: { type: string, enum: [missing, deleted, locked, older-schema], description: "The one shared list (C4)." }
    BoardAnswer:
      type: object
      required:
        [calendarDate, serviceDate, cutover, crs, trains, hasMoreBefore, hasMoreAfter, earlierCount, appliedLimit, ceilingCut]
      properties:
        calendarDate: { type: string, pattern: "^[0-9]{6}$", description: "YYMMDD, the London date of the request. Unchanged meaning." }
        serviceDate: { type: string, pattern: "^[0-9]{6}$", description: "YYMMDD, the service day the answer belongs to." }
        cutover: { type: string, pattern: "^([01][0-9]|2[0-3])[0-5][0-9]$", description: "HHMM, the cutover actually used (0400 if the setting is missing or invalid)." }
        crs: { type: string }
        toCrs: { type: string, description: "Echoed only when the request had toCrs." }
        hasMoreBefore: { type: boolean, description: "True when earlierCount is above 0." }
        hasMoreAfter: { type: boolean, description: "True when at least one more row of this mode and filter exists in the service day after the last row returned (for an empty answer, at or after the window start), including past the window end, the limit and the ceiling. It does not by itself say the window was cut; use ceilingCut for that." }
        earlierCount: { type: integer, minimum: 0, description: "Rows of this mode and filter in the service day with an effective key before the window start (the after key, or 0 when there is no after). A count, not capped by the ceiling." }
        appliedLimit: { type: integer, minimum: 1, maximum: 200, description: "The limit actually used: the requested limit, or 200 if there was none or it was above 200." }
        ceilingCut: { type: boolean, description: "True when more rows matched the request's window than were returned and the request had no limit or a limit above 200. False when a limit of 200 or less is the only reason rows are missing." }
        trains:
          type: array
          description: >
            In selection order: effective key, then scheduled time, destination CRS, platform,
            serviceGuid (else trainUid), callIndex. A larger limit always returns a superset.
            Clients re-order for display by scheduled time (D1).
          items: { $ref: "#/components/schemas/BoardTrainRow" }
    BoardTrainRow:
      type: object
      required:
        [serviceGuid, trainUid, runDate, callIndex, originCrs, destCrs, statusLabel, problem, delayMinutes, reachedCrs, nextCrs, boardTime, board, eventTags, nextCalls]
      properties:
        serviceGuid: { type: string, nullable: true, description: "A present key. null for a cancelled service. Decoders treat null and absent the same." }
        trainUid: { type: string, description: "Always present, so a cancelled row (null serviceGuid) still has an identity." }
        runDate: { type: string, pattern: "^[0-9]{6}$", description: "Additive. YYMMDD, the run date of this row: the calendar_date of the run that selected it (the date the run starts on; see the Glossary). It is not worked out from the time of the call, and it need not equal serviceDate: a call after midnight of a train that started before midnight has the earlier date. The app sends it as runDate to /service. A decoder with the field missing (an older server or a saved copy) falls back to serviceDate." }
        callIndex: { type: integer, minimum: 0, description: "0-based position of this call among the service's public calls at this station, in calling order, counted before any mode, toCrs or window filter, so a row keeps its index when the filters change. 0 for an ordinary service. Row identity is serviceGuid (else trainUid) plus callIndex." }
        originCrs: { type: string }
        destCrs: { type: string }
        statusLabel: { type: string, enum: [cancelled, deactivated, delayed, on time] }
        problem: { type: boolean }
        delayMinutes: { type: integer, nullable: true }
        reachedCrs: { type: string, nullable: true }
        nextCrs: { type: string, nullable: true }
        boardTime: { type: string, nullable: true, description: "HHMM, the board clock for this station and call. Unchanged." }
        board: { $ref: "#/components/schemas/BoardStopTimes" }
        eventTags: { type: array, items: { type: string } }
        cancellationLabel: { type: string, description: "Present only on a cancelled service. Unchanged." }
        nextCalls:
          type: array
          maxItems: 3
          description: >
            Up to 3 public calls, in calling order. In arrivals mode the last 3 before this call;
            otherwise the next 3 after it. Empty when there are none. A client with an older answer
            that lacks the key shows no hint and makes no request.
          items: { $ref: "#/components/schemas/NextCall" }
    NextCall:
      type: object
      required: [crs, time]
      properties:
        crs: { type: string }
        time: { type: string, nullable: true, description: "HHMM, the public arrival or else the public departure, or null." }
    BoardStopTimes:
      type: object
      required: [publicArr, publicDep, forecastArr, forecastDep, arr, dep, platform, platformSuppressed, trainLength]
      properties:
        publicArr: { type: string, nullable: true }
        publicDep: { type: string, nullable: true }
        forecastArr: { type: string, nullable: true }
        forecastDep: { type: string, nullable: true }
        arr: { type: string, nullable: true, description: "forecastArr, else publicArr." }
        dep: { type: string, nullable: true, description: "forecastDep, else publicDep." }
        platform: { type: string, nullable: true }
        platformSuppressed: { type: boolean }
        trainLength: { type: integer, nullable: true }
```

### Time rules (the effective key)

These rules are part of C1. The server and the Android copy must give the same result for the same input, and the shared fixture (C4) holds the cases that prove it.

- **Which time a call uses.** Departures uses the call's departure time. Arrivals uses its arrival time. With `mode` omitted, a call uses its departure time if it has one, else its arrival time. The scheduled time is the public time of that kind; the expected time is the forecast time of that kind, when there is one.
- **Delay at the call.** The expected time minus the scheduled time, in minutes, taking the shorter way round midnight. If there is no forecast, or the result is zero or negative (an early train), the delay is 0 (D14). This is not the row's `delayMinutes`: that field is the existing one-number-per-service value, the largest lateness at any call of the service, passed stops and later stops included. A train that was late at its origin and is back on time here has a delay of 0 at this call and still a non-zero `delayMinutes`. The effective key uses the delay at the call; the badge keeps using `delayMinutes` and `statusLabel`.
- **Live values belong to one run date.** A forecast, platform, train length, event tag or deactivation shown on a row must have been recorded for that row's own `runDate`. A row on a date with no live record shows its scheduled times only: no forecast, a delay of 0, `delayMinutes` null, `statusLabel` `on time` and `problem` false (a cancelled row is cancelled by the schedule, not by a live value, so it stays cancelled). See "Data rules".
- **Row identity stays unique across two run dates.** One service day is a window of one day's length, and a run's call at one station has one scheduled clock time, so the window holds that call for one run date only. `serviceGuid` (else `trainUid`) plus `callIndex` therefore never repeats in one answer, even when the same schedule runs on both dates.
- **Keys.** The scheduled key is the service-day key of the scheduled time. The effective key is the scheduled key plus the delay. It can exceed 1440 (a 03:55 train expected 04:05 has effective key 1445 with a 04:00 cutover and leaves the board at the cutover, ADR-017).
- **Selection into a service day** is by the scheduled physical time of the call (ADR-017). The effective key then orders the rows and applies the window: `after` is inclusive and `before` exclusive, both converted with the service-day key (`before` equal to the cutover is 1440). "Upcoming" means the effective key is at or after the key of now. The strip holds rows whose effective key is before the key of now.
- **Order.** `trains` is in selection order: effective key, then scheduled time, destination CRS, platform, `serviceGuid` (else `trainUid`), `callIndex`.

#### Clock-change days (D15)

The service-day key is wall-clock minutes since the cutover. On the two clock-change days the day is not 24 hours long (23 hours in March, 25 in October), and the repeated hour in October counts once, so keys and windows are inexact by up to an hour around the change. This is accepted (D15) and written into the fixture, not fixed: the cases `clock-change-spring`, `clock-change-autumn` and their `-client` cases state the wall-clock result and carry the words "KNOWN DIVERGENCE (D15, accepted)" in their descriptions. A later release that fixes it changes those cases first.

### Parameter rules

- Parameter validation runs before the 503 check; both run before any query. The known stations for `crs` and `toCrs` are the geo file read at start-up plus the stations seen in the loaded timetable (see "Data rules"). A code that is in the geo file is known even when the timetable is unreadable. A code that is not in the geo file, when the timetable cannot be read to check it, is a 503, not a 400, because the server cannot tell.
- The 400 cases are: missing, empty or unknown `crs`; an unknown `toCrs`, or `toCrs` equal to `crs`; a `mode` that is present and not `departures` or `arrivals` (including empty); `after` or `before` present and not a valid `HHMM` (`2460`, `24:00`, `abc` and empty are all invalid); `after` later than `before` as keys; `limit` that is not a whole number of 1 or more in digits only (`0`, `-1`, `1.5`, `+5`, `007`, `abc`, empty, more than nine digits).
- A repeated parameter uses its first value, as the existing server does for `crs`. An empty `toCrs` is treated as absent, as the existing route does.
- The cutover setting is the environment variable `BOARD_CUTOVER`, accepted as `HH:MM` or `HHMM`. An invalid or empty value falls back to 04:00 with one logged warning at start-up (ADR-003). The wire form is always `HHMM`.
- The row ceiling applies to every service-day request, including windows with no `limit` (a request with no `limit` gets 200 rows at most).

## C2. `GET /board`, legacy mode

A request with none of `mode`, `after`, `before`, `limit` returns today's answer with the changes listed under `x-compatibility`. It is the same route as C1. Consumers: the web screen (U3) and any existing caller.

```yaml
openapi: 3.0.3
info:
  title: Local timetable board, legacy mode
  version: "0.5"
  description: >
    Today's behaviour: calls selected by the London calendar date, ordered by board time in minutes,
    no window, no limit and no row ceiling. Three changes only: stops that are not public calls are dropped
    (FR6.1), serviceDate, cutover and a per-row runDate are added, and live values recorded for another
    run date no longer show. An unknown crs is not a 400 here: it gives an empty 200,
    as today.
paths:
  /board:
    get:
      operationId: getBoardLegacy
      parameters:
        - name: crs
          in: query
          required: true
          schema: { type: string }
        - name: toCrs
          in: query
          required: false
          description: "The calling-order pair filter, with the meaning it has today."
          schema: { type: string }
      responses:
        "200":
          description: The board answer in legacy mode.
          content:
            application/json:
              schema: { $ref: "#/components/schemas/BoardAnswerLegacy" }
        "400":
          description: "crs missing: { error: 'crs required' }, as today."
          content:
            application/json:
              schema: { $ref: "#/components/schemas/ApiError" }
        "503":
          description: "{ reason } from the shared list (C4)."
          content:
            application/json:
              schema: { $ref: "#/components/schemas/Unavailable" }
components:
  schemas:
    ApiError:
      type: object
      required: [error]
      properties:
        error: { type: string }
    Unavailable:
      type: object
      required: [reason]
      properties:
        reason: { type: string, enum: [missing, deleted, locked, older-schema] }
    BoardAnswerLegacy:
      type: object
      required: [calendarDate, serviceDate, cutover, crs, trains]
      properties:
        calendarDate: { type: string, pattern: "^[0-9]{6}$", description: "YYMMDD, the London date of the request." }
        serviceDate: { type: string, pattern: "^[0-9]{6}$", description: "Added. Equal to calendarDate in this mode (ADR-018)." }
        cutover: { type: string, pattern: "^([01][0-9]|2[0-3])[0-5][0-9]$", description: "Added. HHMM." }
        crs: { type: string }
        toCrs: { type: string }
        trains:
          type: array
          description: "One row per service, ordered by board time in minutes, as today."
          items: { $ref: "#/components/schemas/BoardTrainRowLegacy" }
    BoardTrainRowLegacy:
      type: object
      description: "The C1 row without callIndex and nextCalls, and with runDate added. Otherwise exactly the fields the row has today."
      required: [serviceGuid, trainUid, runDate, originCrs, destCrs, statusLabel, problem, delayMinutes, reachedCrs, nextCrs, boardTime, board, eventTags]
      properties:
        serviceGuid: { type: string, nullable: true, description: "A present key; null for a cancelled service." }
        trainUid: { type: string }
        runDate: { type: string, pattern: "^[0-9]{6}$", description: "Added. Equal to calendarDate in this mode." }
        originCrs: { type: string }
        destCrs: { type: string }
        statusLabel: { type: string, enum: [cancelled, deactivated, delayed, on time] }
        problem: { type: boolean }
        delayMinutes: { type: integer, nullable: true }
        reachedCrs: { type: string, nullable: true }
        nextCrs: { type: string, nullable: true }
        boardTime: { type: string, nullable: true }
        board:
          type: object
          description: "As BoardStopTimes in C1."
        eventTags: { type: array, items: { type: string } }
        cancellationLabel: { type: string }
x-compatibility:
  unchanged: [field names, calendarDate selection, ordering by board time, null service identity on cancelled rows, one row per service, an unknown crs gives an empty 200]
  changed: ["a service whose only call here is not a public call no longer appears (FR6.1)", "serviceDate, cutover and a per-row runDate are added", "a forecast, platform, train length, event tag or deactivation recorded for another run date no longer shows on today's row (it showed before, because the values were stored once per schedule)"]
```

## C3. `GET /service`

The query itself is unchanged code (`ServiceDetailQuery`). Consumers: the Android board (an expanded row's calling points), and the callers that exist today, which send only `guid`: the web detail pane, the Android journey options and journey detail path, and the explore detail. The answer keeps its shape. Two changes: an optional `runDate` request parameter (additive), and `stops` lists public calls only, so a pass-through is left out (Data rule 1).

- **With `runDate`** (the Android board sends the row's own `runDate` from C1, which is not the answer's `serviceDate`): live values, event tags, deactivation and updates show only when recorded for that run date.
- **Without `runDate`** (every existing caller): there is no date filter, and the answer shows the stored live values whatever their run date, exactly as today. Those callers see no change from the date rule. They do see the second change: a pass-through no longer appears in `stops`.
- **Since 0.5 (SCRUM-78):** Android journey options, journey detail and explore detail now send `runDate`, because without it a train that finished on an earlier day read as deactivated. The web detail pane still sends only `guid`.
- **`/pair` is not changed in this release.**

```yaml
openapi: 3.0.3
info:
  title: Local timetable service detail
  version: "0.5"
paths:
  /service:
    get:
      operationId: getServiceDetail
      parameters:
        - name: guid
          in: query
          required: true
          schema: { type: string }
        - name: runDate
          in: query
          required: false
          description: >
            The run date of the row being expanded, YYMMDD: the row's own runDate from C1. Live values
            (forecasts, platform, length, event tags, deactivation and updates) are shown only when recorded
            for this date; otherwise the stops show scheduled times only. Absent means no date filter: the
            stored live values show whatever their run date, as today. Present and not six digits is
            400 { error }.
          schema: { type: string, pattern: "^[0-9]{6}$" }
      responses:
        "200":
          description: "The stops and updates of one service."
          content:
            application/json:
              schema: { $ref: "#/components/schemas/ServiceDetailAnswer" }
        "400":
          description: "{ error: 'guid required' }"
        "404":
          description: "{ error: 'service not found' }"
        "500":
          description: "The existing catch-all { error }. Not a contract case."
        "503":
          description: "{ reason } from the shared list (C4)."
components:
  schemas:
    ServiceDetailAnswer:
      type: object
      required: [serviceGuid, originCrs, destCrs, reachedCrs, nextCrs, scheduledTime, problem, statusLabel, delayMinutes, trainLength, stops, updates, eventTags]
      properties:
        serviceGuid: { type: string }
        originCrs: { type: string }
        destCrs: { type: string }
        reachedCrs: { type: string, nullable: true }
        nextCrs: { type: string, nullable: true }
        scheduledTime: { type: string, nullable: true }
        problem: { type: boolean }
        statusLabel: { type: string, enum: [cancelled, deactivated, delayed, on time] }
        delayMinutes: { type: integer, nullable: true }
        trainLength: { type: integer, nullable: true }
        stops:
          type: array
          items:
            type: object
            required: [publicArr, publicDep, forecastArr, forecastDep, platform, platformSuppressed, trainLength]
            properties:
              crs: { type: string }
              publicArr: { type: string, nullable: true }
              publicDep: { type: string, nullable: true }
              forecastArr: { type: string, nullable: true }
              forecastDep: { type: string, nullable: true }
              platform: { type: string, nullable: true }
              platformSuppressed: { type: boolean }
              trainLength: { type: integer, nullable: true }
        updates:
          type: array
          items:
            type: object
            required: [id, updateType, eventTags, appliedAt]
            properties:
              id: { type: integer }
              updateType: { type: string }
              eventTags: { type: array, items: { type: string } }
              appliedAt: { type: string, description: "A timestamp, not an HHMM." }
        eventTags: { type: array, items: { type: string } }
```

A cancelled row has `serviceGuid: null`, so it has no calling points to fetch. An expanded cancelled row shows what the board row already holds and makes no `/service` request.

## C4. The shared fixture folder and the 503 reason list

Provider U1. Consumers: the server (U2), the web projection (U3), the Android domain (U4, and U7's `BoardPagePlanner`), and the explore projector's pinning test. The server and web read the folder directly; the Android build copies it in (AC5.9.2). U1 owns the folder, the case format and the fixture loader. U2 changes the golden responses for C1 to C3 when it changes those contracts, under C1's change rule.

```yaml shared-schema
folder: apps/local-timetable/contract/board/
layout:
  reasons.json: "[\"missing\", \"deleted\", \"locked\", \"older-schema\"]  # the one shared 503 reason list"
  cases/: "one file per case, <caseId>.json"
  golden/: "one file per golden response, <name>.json"
case:                       # cases/<caseId>.json
  caseId: string            # unique, lowercase with hyphens
  description: string
  scope: [server, android, web, explore]   # a non-empty list; the fixture loader rejects any other value
  now: { date: "YYMMDD", time: "HHMM" }    # London
  cutover: "HHMM"
  rows:                     # the input; exactly one of
    services: "synthetic services (scope server). Each: serviceGuid, trainUid, runDates (the list of YYMMDD dates it runs on), cancelledOn (the run dates on which it is cancelled), deactivated (a list of the run dates a deactivation was recorded for), eventTags (a list of { runDate, tag }), and stops. Each stop: crs, kind (call or pass), publicArr, publicDep (a pass has none; a stop may hold the raw 0000 so the loader and read guard can be tested), platform, and live: at most one object { runDate, forecastArr, forecastDep, platform, trainLength } (a stop holds the live values of one run date only, Data rule 3). Event tags and deactivations are recorded per run date on the service: eventTags is a list of { runDate, tag } and deactivated a list of run dates."
    answer: "a raw board answer as in C1 (scopes android, web, explore)"
  stations: "optional, scope server, beside rows: { geo: [CRS], timetable: [CRS with at least one public call] }; the geo list and the timetable station set the case uses for the known-station check. Absent means every crs in the case is known."
  simulate: { unavailable: "optional, scope server, beside rows: one of reasons.json; the timetable cannot be read, so every request that reaches the database answers 503" }
  requests:                 # a sequence, in order; most cases hold one, paging cases hold several (for example: first page, Show more, refresh)
    - { kind: board, crs: string, mode: optional, after: optional, before: optional, limit: optional, toCrs: optional }   # the same parameters as C1
    - { kind: service, guid: string, runDate: optional }                                                                    # the parameters of C3
  expected:                 # fixed here, per scope
    server:   "answers: one full C1 answer per board request, and one full C3 answer (or its 404) per service request, field for field"
    android:  "rows: the projected rows in display order, each with key, scheduledHhmm, expectedHhmm, effectiveKey, cancelled, upcoming and section (upcoming or earlier); the empty-state result where the case asks for it; for BoardPagePlanner cases, plan: the C1 parameter sets it emits in order, and merged: the row keys in merged order"
    web:      "rows: the projected rows in display order, each with key, boardTime, cancelled and upcoming"
    explore:  "rows: the rows StationVBoard returns today, each with key and hhmm, recorded as the current behaviour"
  key: "<serviceGuid or trainUid>:<callIndex>"   # the row key used in every expected list
golden:                     # golden/<name>.json
  case: "a caseId whose rows and now supply what the server needs to reproduce it; or inline: { now, cutover, rows }"
  simulate: { unavailable: "one of reasons.json" }   # for a 503 golden, in place of rows
  request: { path: "/board or /service", query: { } }
  status: 200 | 400 | 404 | 503
  statusKind: ok | empty | bad-request | not-found | unavailable
  body: "the exact JSON body"
minimum_cases:
  - midnight order
  - past cancelled row
  - equal-time tie-break
  - no platform
  - strict modes
  - Next 60 min at 23:50
  - the 03:30 service day
  - the clock-change days, with the known divergence recorded (D15)
  - the delayed-train paging case (AC5.2.4)
  - a before value equal to the cutover, and after and before both equal to the cutover
  - a loop that calls here twice
  - one train that matches two favourites
  - a delayed 03:55 train at 04:00
  - a window cut by the row ceiling (ceilingCut true) and a limit above the ceiling that is clamped
  - a delayed call at or past before
  - a null-time stop and an early forecast that must not create a false rollover
  - a next-date instance
  - the date-selection cases (a train dated the next day at 01:00, a train that crosses midnight, a 03:55 train at 04:00)
  - mode omitted, an unknown crs, toCrs equal to crs, and a known station with no calls
  - "a train that passes the station without stopping (stored with a 0000 time) is not a row, and does not change callIndex, earlierCount or nextCalls of the trains that do call"
  - "the same schedule on two dates with a forecast recorded for one date only: the other date shows scheduled times and no delay"
  - "the same schedule deactivated on one run date only: the other date's row is not deactivated and has problem false"
  - "one answer that holds rows of two run dates (before and after midnight, 04:00 cutover): each row's runDate is right, and a service request for each runDate shows only that date's live values"
  - "an intermediate stop with a 0000 in one field only (for example arrival 2201, departure 0000): the 0000 field is no time, the stop is a public call by its other time, and it does not sort at 00:00; arrival 2359 with departure 0000 keeps the real midnight departure"
  - "a train late at its origin and on time at this call: delay 0 at the call, delayMinutes above 0"
  - "a /service answer for a service with a pass-through leaves the pass-through out of stops"
  - "a station that is not in the geo file but has a public call in the timetable (known, answers 200), and the same code with simulate unavailable (503); with simulate unavailable a code in the geo file also answers 503, not 400, and an invalid mode still answers 400"
  - "a crossing train (starts at 23:50 on date D, calls at 00:20) and a train that starts at 00:10 on D+1, both in the service day of D: the first row has runDate D and the second D+1, and a service request for each shows only that run date's live values"
  - "a stop whose live values were recorded for run date D, then an update arrives for run date D+1: the stop holds only the D+1 values (no merge of the D forecast, platform or length into them)"
  - "/service with no runDate shows the stored live values whatever their run date, as today"
golden_responses_minimum:
  - a normal 200 answer in service-day mode
  - the empty 200 answer
  - a 200 answer in legacy mode
  - a 400 answer for each invalid-parameter kind
  - a 503 answer for each reason in reasons.json
  - a /service 200 answer and its 404
```

### The case format as built (fixed in U1)

The schema above left some field names to U1. These are the ones the fixture loader (`contract/src/boardFixture.ts`) enforces and the cases use.

- **Files.** `reasons.json` is a non-empty list of unique strings. `cases/<caseId>.json`: the `caseId` must equal the file name, be lowercase words joined by hyphens, and be unique. `golden/<name>.json`: `name` is the file name.
- **Server expected values are `{ status, body }`.** `expected.server` holds one `{ status, body }` per request, in order, so a 200, a 400, a 404 and a 503 are all written the same way. The body of a 400 or 404 carries an `error` string and a 503 body carries a `reason` from `reasons.json`. **The wording of `error` is not part of the contract.** The wording in the fixture is illustrative; a consumer test compares the status and that an `error` string is present, never the text.
- **Scope rules.** `rows.services` is for scope `server` only; `rows.answer` is for scopes `android`, `web` and `explore` only; `stations` and `simulate` are for scope `server` only. A case that needs both therefore comes in two files: the `-client` naming convention is `<stem>.json` for the server and `<stem>-client.json` for the client projections of the same data. The client case holds the raw answer the server case expects, copied field for field.
- **`expected.android`.** `rows` are in display order. `scheduledHhmm` and `expectedHhmm` are the times of the strict mode the case's request names (expected is the forecast time of that kind, or null); `effectiveKey` is the scheduled key plus the delay at the call; `upcoming` is `effectiveKey >= key of now`; `section` is `upcoming` or `earlier`; `cancelled` is true for a cancelled row. Display order is by scheduled service-day key (D1), then destination CRS, platform (a row with no platform after those that have one) and row key, so a delayed row can sit slightly out of order across a page boundary. `emptyState` is a **provisional** name (`no-data` for a known station with no calls); U4 and U5 Functional Design fix the final name and then change the value here. `plan` and `merged` are for the `BoardPagePlanner` cases U7 adds.
- **`expected.web`.** `rows` are in display order. `boardTime` is the row's `boardTime`. `upcoming` follows the same rule as Android's: the effective key from the row's public time and its forecast is at or after the key of now (not "board time at or after now"), so an early train stays upcoming until its scheduled time.
- **`expected.explore`.** `rows` hold `key` and `hhmm`, recorded as what `StationVBoard` returns today.
- **Golden files.** `case` is a caseId, or an inline `{ now, cutover, rows }`; a 503 golden has `simulate` instead of `rows`. `statusKind` must agree with `status` (`ok` and `empty` are 200). The fixture holds goldens for: a normal and an empty service-day 200, a legacy 200, a 400 for each invalid parameter (missing, unknown and equal `toCrs`, mode, after, before, after later than before, limit, and for `/service` a missing `guid` and a bad `runDate`), a 503 for each of the four reasons, and a `/service` 200 and 404.
- **The one generated case.** `row-ceiling-cut` needs 205 calls, so it is written by `contract/scripts/generateCeilingCases.ts` from rules, not from the server, and a test checks that the committed file equals the generator's output. Every other case is written by hand.
- **Case naming used by the tests.** AC5.9.1 cases and the minimum list are checked by `caseId` (see `contract/test/boardFixtureContent.test.ts`). Items of the minimum list that share a case are: the forecast on one date only, the crossing train and the next-day train in one answer, and the `/service` requests per run date (all `two-run-dates-one-answer`); the clamped limit (`row-ceiling-cut`); the update for the next run date (`update-for-next-run-date`).

## C5. The catalogue agreement check

Provider U1. Consumers: the three station lists (`stations.xml`, the web name map, the server geo file). The Android `stations.json` asset is deliberately not compared (AC5.5.3 names the three lists); its six known names are trimmed by the mapper (AC5.5.1).

```yaml shared-schema
check: check:catalogue
inputs: [stations.xml, web name map (stationNames.ts), server geo file (server/data/station-geo.json)]
rules:
  codes: "the set of station codes is equal in all three"
  names: "equal after trimming leading and trailing spaces; internal spacing is kept"
  coordinates: "latitude and longitude differ by at most 0.0100 degrees (0.0100 passes, 0.0101 fails)"
allow_list: [BUU]            # one known longitude error. The allow-list applies to the coordinate rule only; a code or name disagreement for BUU still fails. Recorded in a named known-issues file with the source and licence of stations.xml.
result: "exit code 0 when all rules hold, 1 with one line per disagreement"
runs: "in CI when any of the three paths change (U1 owns the workflow)"
```

The server geo file is also the first part of the station list C1 uses to decide that a `crs` is known, so keeping it in agreement matters for the wire as well. The check does not add the ten timetable stations that are in none of the three lists (see "Data rules"): they are known to C1 through the timetable, not through the catalogue, so the catalogue stays equal in all three.

How it is built: `contract/src/catalogueCheck.ts` (the pure comparator `compareCatalogues`), `contract/src/checkCatalogue.ts` (the command line, `pnpm --dir apps/local-timetable/contract check:catalogue`, with `--stations`, `--names` and `--geo` path overrides; exit 2 with one line for an unreadable input) and `contract/catalogue-known-issues.md`. Coordinates are compared as integers in units of 0.0001 degree so float error cannot flip the 0.0100 boundary. In the files as loaded today `BUU` agrees across both lists, so the check passes with or without the allow-list; the allow-list stays as the contract says.

## C12. The saved copy of a board

Provider U6. Consumers: U5 (reads it first) and U6. The decoded answer is saved, not the response text, so the saved view can be projected again against the clock (ADR-007).

```yaml shared-schema
location: "app private files folder, one file per station: board-cache/<CRS>.json"
format_version: 1                  # bumped when the answer model changes; an entry with another version is a miss and is deleted
fields:
  formatVersion: integer
  crs: string
  serviceDate: "YYMMDD"            # a copy is used only when it equals the current service date
  cutover: "HHMM"
  fetchedAt: "ISO-8601 timestamp, London"
  lastOpenedAt: "ISO-8601 timestamp, London"   # drives removal of the least recently used entry
  answer: "the decoded BoardAnswer (C6), re-encoded"
rules:
  - "only the latest default-view answer is saved: Departures, All, the upcoming window, at any Show more depth"
  - "10 most recently opened stations; the least recently used is removed"
  - "written atomically (write, then rename)"
  - "a corrupt, old-format or other-service-day entry is a miss and is deleted"
  - "no location, no favourites and no personal data are stored"
```

## Data rules

These come from checking the contracts against the timetable database from the 15 November load (14,523 schedules, 213 stations, West Midlands Railway services only). All server-side changes in them belong to U2. Two things are called a loader: the **CIF loader** is the server code that reads the daily timetable file into the database (`cif.ts`, `sqliteReplacer.ts`); the **fixture loader** is U1's code that reads the shared fixture folder (C4).

**1. What a public call is (U2, the CIF loader and the board read).**
- The timetable file uses `0000` for "no public time". The CIF loader stores it as a real time, so 44% of the stored calls are non-stopping trains, and the current `/board` shows them, sorting first because they read as 00:00.
- Rule A, both fields: an intermediate calling point whose public arrival and public departure are both `0000` (or absent) is a pass. An origin has only a departure and a destination only an arrival, so a `0000` there is a real time (a train that starts or ends at midnight) and is kept.
- Rule B, one field: a `0000` in just one field of an intermediate call is "no time" for that field only, and the call is a public call by its other field, unless the other field is `2358` or `2359`, in which case the `0000` is a real midnight time and is kept.
- Why both fields for Rule A: a real stop has an arrival and a departure a minute or two apart, so a genuine midnight stop reads `2359`/`0001` or similar, never `0000`/`0000`. The one case Rule A wrongly drops is a stop with no dwell at exactly 00:00; it is accepted and recorded as a known edge.
- The fix is made in the CIF loader, and the contract does not rely on the server filtering. The board read also applies the rule by the time test, not by `activity`, so a database loaded before the fix is protected. The fixture cases `pass-through-not-a-row`, `intermediate-stop-zero-one-field` and `service-leaves-pass-through-out` cover it.

**2. Known stations (U2).**
- A `crs` or `toCrs` is known when it is in the server geo file, or has at least one public call in the loaded timetable. The timetable set is read once per load, not per request.
- Ten codes with public calls are not in the geo file and are known through the timetable: `ALE, ARP, BPL, HNY, LIF, SCN, SGQ, WEO, WER` and the `X`-coded `XGQ`. They are in none of the three catalogue lists and are not added to the geo file, because the catalogue check requires the same codes in all three lists and they have no coordinates. They do not appear in Nearby.
- The other 24 codes that appear on calls but not in the geo file are not known stations: `SMW` (every call reads `0000`/`0000`) and 23 `X` junction codes.
- The Android client shows the code itself as the name where a calling hint or a station name lookup has a code that is not in its catalogue. That code cannot be made a favourite and has no Nearby entry.

**3. Live values and the run date (U2).**
- One schedule runs on many dates, but its calling points exist once, so a forecast recorded for one date would show on all of them. Rule: every live write (forecast, platform, train length), every event tag and every deactivation records its run date (the update's own date `ssd`, stored `YYYY-MM-DD`, or else the first eight digits of its `rid`, converted to `YYMMDD`). A row shows live values, tags and a deactivation only when the recorded run date equals the row's `runDate`; anything else shows scheduled values.
- Deactivation is part of the rule: the board reads a row's deactivated state from the deactivation updates recorded for its `runDate`, not from `journeys.status`, which covers the whole schedule.
- Storage: one run date column on each calling point (covering its live values together) and one on each applied update. A calling point holds the live values of one run date at a time, last write winning; an update for a different run date replaces the stored forecast, platform and length instead of merging. A database written before the change is not a 503: a value with no run date shows scheduled values only until the next live update writes it again.
- Legacy mode reads today's date only and follows the same rule.

**4. The row ceiling.**
- 200 is the right size for a page, not for a whole day (Birmingham New Street has 613 public calls on a Monday). The app asks for a window, so the ceiling does not bite there; `hasMoreAfter`, `earlierCount` and `ceilingCut` cover the rest.
- The service-day answer selects, orders, windows and limits using this station's calls alone, then loads the full calling points and event tags in one batched query for only the rows it returns.

## Ownership and change rules

| Contract | Owner | Who may change it | How a change is agreed |
|---|---|---|---|
| C1, C2, C3 | U2 (server) | The Unit that builds the server board | Additive only. The golden responses (C4) and this KDD change in the same pull request. Web and Android tests must still pass. |
| C4 | U1 | U1 owns the folder, the case format and the fixture loader. U2 changes the golden responses for C1 to C3 under C1's rule. Other Units may add cases. | A new case is added with its `scope`; the fixture loader's scope list changes only with the fixture loader. |
| C5 | U1 | U1 | The comparator rules change with a test. |
| C12 | U6 | U6 | A change to the saved fields bumps `formatVersion`. |

Rules that apply to every contract:
- **Additive only.** There is no version number on the wire. Consumers ignore unknown fields and decode a missing field to a default. A breaking change is not made in place; it needs a new opt-in parameter or route, written into this KDD with a golden response, and it needs the approval of the owner Unit.
- **The saved copy has its own format version**, separate from the wire; a change to the answer model bumps it (ADR-007).
- **Errors.** `400 {error}` for any invalid parameter; `503 {reason}` for an unreadable timetable; `404 {error}` for an unknown service; `500 {error}` for the existing catch-all. The wording of `error` is not part of the contract.
- **Row ceiling.** 200 rows in any service-day answer, which is also the default when there is no `limit`. A larger `limit` is clamped; `appliedLimit` and `ceilingCut` say so. Legacy mode has no ceiling.
- **No new non-GET route.** `/load` and `/pair` are not changed. No authentication change is made.
- **Privacy.** No location and no favourites ever cross C1 to C3.
- **Fixture first.** A change to C1 to C3 that affects a rule the clients mirror starts with the fixture case, then the code in each copy (ADR-013). A wrong expected value found by U2, U3 or U4 is fixed in the fixture by the Unit that finds it, under the owner rules above.
- **Terminology.** Terms follow [KDD-002](002-terminology-map.md): Station, Terminal/Through/Junction, Segment, Journey. The board's "run" and "service" are timetable terms and are defined in the Glossary above.
