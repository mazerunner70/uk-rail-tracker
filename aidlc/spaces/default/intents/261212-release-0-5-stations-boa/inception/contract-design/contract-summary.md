# Contract Summary: Release 0.5 "Stations & boards"

The agreements between the nine Units, and between the server and its callers, written down so each Unit can be built and tested alone and the joins hold when they are put together. Inputs: the nine Units in `unit-of-work.md`, the dependency graph in `unit-of-work-dependency.md`, the component catalogue in `components.md` (with the decisions ADR-001 to ADR-020 in `decisions.md`), and the performance and compatibility requirements in `requirements.md`. Your answers to the six questions are in `contract-design-questions.md`: all six took the recommended option. The first architecture review (14 findings, 5 major) was fixed in this document; the changes are listed under "Changes made after the review".

## Glossary

| Term | Meaning |
|---|---|
| Board answer | The JSON returned by `GET /board`. |
| Service-day mode, legacy mode | A request with any of `mode`, `after`, `before` or `limit` is service-day mode. A request with none of them is legacy mode (ADR-018). `toCrs` alone stays legacy. |
| Service day, cutover | The run of times from the cutover (server setting `BOARD_CUTOVER`, default `04:00`) to just before the next one. Before the cutover, "now" still belongs to the previous service day. |
| `serviceDate` | The service day a service-day answer belongs to, as `YYMMDD` (the same format as `calendarDate`). |
| `HHMM` | A four-digit London clock time such as `0805`. The board times, `after`, `before` and `cutover` on the wire are all `HHMM`. `appliedAt` in `/service` is a timestamp and is not. |
| Strict mode | `departures` keeps calls that depart here; `arrivals` keeps calls that arrive here. |
| Calling-order filter | `toCrs`: keep only calls after which the train also calls, later, at that station. |
| Service-day key | Minutes since the cutover for a clock time (a time before the cutover sorts after the evening). |
| Effective key | The service-day key of a call's scheduled time plus its delay in minutes; it can exceed 1440. Ordering, windows and "upcoming" use it. Defined under C1, "Time rules". |
| Row ceiling | The server's hard maximum number of rows in one service-day answer: 200 (Q2). |
| `appliedLimit` | The limit the server actually used: the requested one, or 200 if none or if it was above 200. |
| `ceilingCut` | True when the row ceiling shortened the answer. |
| `earlierCount` | How many rows of this mode and filter lie before the window start. It feeds "Earlier · N trains". |
| `callIndex` | The position of a call among the service's public calls at this station, so a loop that calls twice gives two rows. |
| `nextCalls` | The calling hint: up to 3 public calls after this one (before it in Arrivals). |
| Additive field | A new field that old clients ignore. The answer may only grow in this way. |
| Golden response | A saved example answer, kept in the shared fixture folder, that the server, web and Android all assert. |
| Public call | A calling point with at least one public arrival or departure time that is a real time. In the timetable file `0000` on an intermediate stop means "no public time" (Data rule 1), so a pass-through or an operational stop is not a public call (FR6.1). A `0000` in just one field is "no time" for that field only. |
| Known station | A code the board accepts for `crs` or `toCrs`: in the server geo file, or the code of a station that has at least one public call in the loaded timetable. See "Data rules". |
| Run date, `runDate` | The `YYMMDD` date a run of a schedule starts on: the `calendar_date` of its `service_day` row, which is the date its live updates carry in their `ssd` and `rid`. It is the one definition; it is not derived from the time of a call. It is not the service day either: a train that starts at 23:50 on D and calls at 00:20 has run date D, while a train that starts after midnight on D+1 and calls at 00:20 has run date D+1, so one service-day answer can hold rows of two run dates. A schedule runs on many dates but its calling points are stored once, so each live value carries the run date it was recorded for, and each board row carries its own `runDate` (C1). |
| Seam | A boundary between two Units inside the Android app, written as a Kotlin interface. |
| Slot | A named place in a Unit's code that is created empty by the provider Unit and filled by a later Unit. |

## Contracts

| # | Provider Unit | Consumer | Mechanism | Owner |
|---|---|---|---|---|
| C1 | U2 u2-server-board | U4 Android client, and U5 to U8 through it | HTTP `GET /board`, service-day mode (OpenAPI) | U2 |
| C2 | U2 u2-server-board | U3 web screen and existing callers | HTTP `GET /board`, legacy mode (OpenAPI; the same route as C1, split for reading) | U2 |
| C3 | U2 u2-server-board | U4 Android client, U3 web screen | HTTP `GET /service` (OpenAPI) | U2 |
| C4 | U1 u1-foundations | U2, U3, U4, and U7 | Shared fixture folder and the shared 503 reason list (shared schema) | U1 |
| C5 | U1 u1-foundations | The three station lists | Catalogue agreement check (shared schema) | U1 |
| C6 | U4 u4-android-board-foundation | U5, U6, U7, U8 | Kotlin seam: `BoardRepository`, the request and result types and the board answer model | U4 |
| C7 | U5 u5-board-first-page | U6, U7, U8 | Kotlin seam: `BoardSession` events, state and effects, with their extension slots | U5 |
| C8 | U4 u4-android-board-foundation | U5, U6, U7, U8, U9 | Kotlin seam: `ServiceDayClock` and the timing log sink | U4 |
| C9 | U4 u4-android-board-foundation | U5, U6, U7, U8, U9 | Kotlin seam: `BoardProjector` and the board row model | U4 |
| C10 | U5 u5-board-first-page | U6, U7, U9 | Kotlin seam: the screen's UI state and the `BoardDesignSystem` composables | U5 |
| C11 | U5 and U7 (AppNavigation, FavouritesStore) | U5, U7 | Kotlin seam: the navigation keys and the ordered favourites accessor | U5 (navigation), U7 (favourites) |
| C12 | U6 u6-freshness-disruption | U5, U6 | File: the saved copy of a board (shared schema) | U6 |

U3 and U4 are built and tested against the golden responses of C4, not against running U2 code, which is why the Unit graph in `unit-of-work-dependency.md` shows no edge from U3 or U4 to U2. The check against the real server is a Build and Test activity.

The machine-readable specs below (OpenAPI, shared schema, Kotlin sketches) are the specs until U1 writes the contract KDD in `docs/kdd/`, which copies C1 to C5 and C12. From then on the KDD is the one authoritative copy of C1 to C5 and C12, owned by U1, and this document is the record of how they were reached. The Kotlin seams C6 to C11 live in this document until each provider Unit's Functional Design completes its member list; the code is then the specification.

## C1. `GET /board`, service-day mode

Provider U2. Consumers: the Android client (U4). The app always sends `mode`, so it always gets service-day mode. C1 and C2 are one route, `GET /board`; the request parameters choose the mode.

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

### Parameter rules

- Parameter validation runs before the 503 check; both run before any query. The known stations for `crs` and `toCrs` are the geo file read at start-up plus the stations seen in the loaded timetable (see "Data rules"). A code that is in the geo file is known even when the timetable is unreadable. A code that is not in the geo file, when the timetable cannot be read to check it, is a 503, not a 400, because the server cannot tell.
- The 400 cases are: missing, empty or unknown `crs`; an unknown `toCrs`, or `toCrs` equal to `crs`; a `mode` that is present and not `departures` or `arrivals` (including empty); `after` or `before` present and not a valid `HHMM` (`2460`, `24:00`, `abc` and empty are all invalid); `after` later than `before` as keys; `limit` that is not a whole number of 1 or more in digits only (`0`, `-1`, `1.5`, `+5`, `007`, `abc`, empty, more than nine digits).
- A repeated parameter uses its first value, as the existing server does for `crs`. An empty `toCrs` is treated as absent, as the existing route does.
- The cutover setting is the environment variable `BOARD_CUTOVER`, accepted as `HH:MM` or `HHMM`. An invalid or empty value falls back to 04:00 with one logged warning at start-up (ADR-003). The wire form is always `HHMM`.
- The row ceiling applies to every service-day request, including windows with no `limit` (a request with no `limit` gets 200 rows at most).

## C2. `GET /board`, legacy mode

Provider U2. Consumers: the web screen (U3) and any existing caller. A request with none of `mode`, `after`, `before`, `limit` returns today's answer with the changes listed under `x-compatibility`. It is the same route as C1.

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

Provider U2 (the query itself is unchanged code, `ServiceDetailQuery`). Consumers: the Android board (an expanded row's calling points), and the callers that exist today, which send only `guid`: the web detail pane (`fe/src/apiClient.ts`), the Android journey options and journey detail path (`JourneyRepositoryImpl.getServiceDetails`) and the explore detail. The answer keeps its shape. Two changes: an optional `runDate` request parameter (additive), and `stops` lists public calls only, so a pass-through is left out (Data rule 1).
- **With `runDate`** (the Android board sends the row's own `runDate` from C1, which is not the answer's `serviceDate`): live values, event tags, deactivation and updates show only when recorded for that run date.
- **Without `runDate`** (every existing caller): there is no date filter, and the answer shows the stored live values whatever their run date, exactly as today. Those callers see no change from the date rule. They do see the second change: a pass-through no longer appears in `stops`.
- **`/pair` is not changed in this release.** It finds trains between two stations from the stored stops. Once the CIF loader marks a pass-through as a pass, whether `/pair` still matches a train that only passes a station is checked in U2 Functional Design (Open questions).
The contract is written so the clients and the fixture agree on it.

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

Provider U1. Consumers: the server (U2), the web projection (U3), the Android domain (U4, and U7's `BoardPagePlanner`), and the explore projector's pinning test. The server and web read the folder directly; the Android build copies it in (AC5.9.2). U1 owns the folder, the case format and the fixture loader (the CIF loader is U2's). U2 changes the golden responses for C1 to C3 when it changes those contracts, under C1's change rule.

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

The written contract for humans is a KDD in `docs/kdd/` (glossary first), written in U1. It repeats C1 to C5 and C12 in prose.

## C5. The catalogue agreement check

Provider U1. Consumers: the three station lists (`stations.xml`, the web name map, the server geo file). The Android `stations.json` asset is deliberately not compared (AC5.5.3 names the three lists); its six known names are trimmed by the mapper (AC5.5.1). Comparing the asset could be added later.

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

## C6. Seam: `BoardRepository`, the request and result types, and the board answer model

Provider U4. Consumers: `StationBoardViewModel` (U5), and U6, U7, U8 through it. `BoardRepository` does not cache; `BoardCache` is separate (U6). Home and the refresh worker keep the old repository.

Module placement (ADR-020): the types that `BoardSession` and `BoardPagePlanner` use in their events and effects live in `:domain`. The repository itself, which is Android-bound, is in `:app`, and its interface lives next to it.

| Type | Module |
|---|---|
| `BoardRequest`, `BoardMode`, `BoardResult`, `BoardFailure`, `BoardAnswer`, `BoardTrain`, `CallingPointsResult` | `:domain` |
| `BoardRepository` (interface and implementation) | `:app` |

```kotlin
// Interface sketch. The names below are final for the seam; the provider's Functional Design completes the members.

// :domain
data class BoardRequest(
    val crs: String,
    val mode: BoardMode,             // Departures or Arrivals; the app always sends it
    val toCrs: String? = null,
    val after: String? = null,       // HHMM
    val before: String? = null,      // HHMM
    val limit: Int? = null,
)

sealed interface BoardResult {
    data class Success(val answer: BoardAnswer) : BoardResult
    data class Failure(val kind: BoardFailure) : BoardResult
}

enum class BoardFailure {
    Missing, Deleted, Locked, OlderSchema,     // the four 503 reasons
    BadRequest,                                // 400
    SignInRequired,                            // 401 or 403 from the gateway; the client already maps these
    Network, Timeout,
    ServerError,                               // 500 and anything else unexpected
    Decode,
}

sealed interface CallingPointsResult {
    data class Success(val view: CallingPointsView) : CallingPointsResult
    data object NotFound : CallingPointsResult   // 404
    data class Failure(val kind: BoardFailure) : CallingPointsResult   // 503 reasons and the rest as above
}

// The decoded wire answer (C1): each wire field decodes to a field here; a missing field decodes to its default
// (an older server, or a saved copy from before a field existed).
data class BoardAnswer(
    val serviceDate: String, val cutover: String, val trains: List<BoardTrain>,
    val hasMoreBefore: Boolean, val hasMoreAfter: Boolean, val earlierCount: Int,
    val appliedLimit: Int, val ceilingCut: Boolean,
)

// :app
interface BoardRepository {
    suspend fun board(request: BoardRequest): BoardResult
    suspend fun callingPoints(serviceGuid: String, runDate: String): CallingPointsResult   // runDate is the row's own runDate (C1), sent as the C3 runDate
}
```

- `BoardTrain` carries the row's `runDate`; a decoded answer without it (an older server, a saved copy) defaults it to the answer's `serviceDate`.

- The four `503` reasons map to `Missing`, `Deleted`, `Locked` and `OlderSchema`, and the Kotlin test checks the reason list against the shared one (C4).
- A cancelled row (`serviceGuid` null) never produces a `callingPoints` call.

## C7. Seam: `BoardSession` events, state and effects

Provider U5. Consumers: U6, U7, U8, which extend it. `BoardSession` is a pure reducer in `:domain` with no clock, I/O or Android types; any time it needs arrives inside an event. `StationBoardViewModel` (in `:app`) runs the effects and feeds the results back as events (ADR-006).

```kotlin
// :domain. Interface sketch of the seam. U5's Functional Design completes the reducer sketch;
// later Units add only to the slots below.
fun reduce(state: BoardState, event: BoardEvent): BoardStep       // pure

data class BoardStep(val state: BoardState, val effects: List<BoardEffect>)

sealed interface BoardEvent {
    // opened, refreshRequested, tick(now), and these two, which carry a request id from the first version:
    // boardLoaded(requestId: Int, now: ZonedDateTime, result: BoardResult)
    // callingPointsLoaded(guid: String, runDate: String, result: CallingPointsResult)   // runDate is the row's own runDate (C1)
}
sealed interface BoardEffect {
    // loadBoard(requestId: Int, request: BoardRequest)       // one id per request, so several answers can be told apart
    // loadCallingPoints(guid: String, runDate: String)       // the effect passes the row's runDate to BoardRepository.callingPoints
}
```

Several requests can be in flight in one refresh (U7's favourites fan-out, up to 10 with the strip open; U8's peek), so `loadBoard` and `boardLoaded` carry a `requestId` from U5's first version. A later Unit adds events, effects and state fields; it never changes an event or effect that exists.

The reducer side holds state, events and effects and is in `:domain`. The executors are in `:app` and are run by the view model when it sees an effect:

| Slot | Unit | Reducer side (`:domain`) | Executor (`:app`) |
|---|---|---|---|
| freshness | U6 | `BoardFreshnessPolicy`: Live, Cached, Stale; the announcement once per change | the 15 s timer in the view model |
| disruption | U6 | `BoardDisruptionRule`: the dismissible chip, upcoming rows only | none |
| cache | U6 | the events and effects that read and write a saved copy | `BoardCache` |
| paging | U7 | `BoardPagePlanner`: windows, limits, Show more, the strip, the favourites fan-out and merge | `BoardRepository` |
| pins | U7 | the pin and unpin events and the favourites state | `FavouritesStore` |
| youAreHere | U8 | `YouAreHereRule`: the header subtitle and the Nearby card | the location provider |

A later Unit changes the reducer only by adding events, effects, state fields and the slot's behaviour. It does not rename or remove what an earlier Unit built, so a finished Unit's tests keep passing.

## C8. Seam: `ServiceDayClock` and the timing log sink

Provider U4. Consumers: U5, U6, U7, U8, U9 (the clock); every Unit that records timing (the sink). Both are in `:domain`.

```kotlin
// :domain. Interface sketch. All pure code takes the clock as a parameter; nothing reads System.currentTimeMillis().
interface ServiceDayClock {
    fun now(): java.time.ZonedDateTime                                   // Europe/London, injected
    fun serviceDate(cutover: String): String                             // YYMMDD
    fun serviceDayKey(hhmm: String, cutover: String): Int                // minutes since the cutover, 0 to 1439
    fun windowKey(hhmm: String, cutover: String, end: Boolean): Int      // as serviceDayKey, but an end value equal to the cutover is 1440
    fun effectiveKey(scheduledHhmm: String, expectedHhmm: String?, cutover: String): Int
                                                                         // scheduled key plus the delay (0 if no forecast, or early); can exceed 1440
    fun nowKey(cutover: String): Int                                     // the key of now; a row is upcoming when effectiveKey >= nowKey
}
// The cutover comes from the board answer. 0400 is used only if an answer or a saved copy lacks it.

interface BoardTimingSink {                                              // debug builds only
    fun log(line: String)                                                // one line per measurement, matching the allow-list pattern, no location
}
```

The rules behind `effectiveKey` are the time rules under C1. Every time test also passes with another JVM default zone (AC5.3.4).

## C9. Seam: `BoardProjector` and the board row model

Provider U4. Consumers: U5 (renders it), U6 (`BoardDisruptionRule` reads it), U7 (`BoardPagePlanner` plans over it), U8 (the Nearby peek), U9 (builds fake rows). In `:domain`. `LegacyDepartureBoard` and `StationVBoard` are separate and not changed (ADR-005).

```kotlin
// :domain. Interface sketch; U4's Functional Design completes the members.
data class BoardRowModel(
    val key: String,                  // "<serviceGuid or trainUid>:<callIndex>"
    val serviceGuid: String?, val trainUid: String, val callIndex: Int,
    val runDate: String,              // YYMMDD, the row's own run date (C1); sent with serviceGuid to expand a row
    val scheduledHhmm: String?, val expectedHhmm: String?,   // kept apart (FR1.4)
    val effectiveKey: Int,
    val originCrs: String, val destCrs: String,
    val platform: String?,            // null shows as the fallback in the UI
    val status: RowStatus,            // OnTime, Delayed, Cancelled, Deactivated
    val delayMinutes: Int?,
    val callingHint: List<String>,    // CRS codes from nextCalls, at most 3
    val upcoming: Boolean,
)

data class BoardProjection(val rows: List<BoardRowModel>, val emptyState: EmptyState?)

object BoardProjector {
    fun project(answer: BoardAnswer, mode: BoardMode, nowKey: Int): BoardProjection   // pure
}
```

Rules: scheduled and expected are never merged; cancelled rows are kept; strict modes hold; rows are ordered by scheduled time, then destination, then platform for display (D1); the row key is stable across refreshes.

## C10. Seam: the screen's UI state and the design-system composables

Provider U5. Consumers: U6, U7 (add composables and state), U9 (drives the screen with a fake state). The screen is a stateless composable: it takes a state and reports events, so a UI test can drive it without a view model.

```kotlin
// :app. Interface sketch.
sealed interface StationBoardUiState {
    data object Loading : StationBoardUiState
    data class Message(val kind: MessageKind) : StationBoardUiState      // first-load error, not ready, no data, no more today
    data class Content(val header: HeaderState, val rows: List<BoardRowModel> /* plus the slot fields below */) : StationBoardUiState
}
@Composable fun StationBoardScreen(state: StationBoardUiState, onEvent: (BoardEvent) -> Unit)
```

`BoardDesignSystem` composables and who adds them:

| Composable | Unit |
|---|---|
| `BoardRow`, the message panes, the design tokens (`NeonOutlineStrong`, `NeonRow`) | U5 |
| `FreshnessPill`, `DisruptionChip` | U6 |
| `ModeSwitch`, `ChipRow`, `EarlierStrip`, the pin star | U7 |
| the "You're here" subtitle | U8 |

`Content` gets new fields (the freshness, the disruption chip, the chips, the strip) as the later Units add them; existing fields are not renamed or removed.

## C11. Seam: navigation keys and the ordered favourites accessor

Navigation (U5 owns `AppNavigation`; U7 adds the picker route):

| Item | Value |
|---|---|
| Station route | `station/{crs}` (kept; one board destination) |
| Pending key for the "Calling at…" pick | `pending_calling_at_crs`, a string in the station entry's saved state; the picker returns the chosen code and the station screen clears it (ADR-009) |
| Reset flag for Track train | `board_reset_on_return`, a boolean on the station entry's saved state, set before navigating to the explore route; `StationBoardViewModel` resets the session when the screen is entered again. The picker never sets it. |

Favourites (U7 owns the change in `FavouritesStore`; ADR-010). The old accessors do not change.

```kotlin
// :app. Existing, unchanged, alphabetical:
//   CommuteFavouritesAccess.getFavourites(): List<String>
//   FavouritesStore.favouritesFlow
// Added by U7:
val orderedFavouritesFlow: Flow<List<String>>      // newest pin first
suspend fun getOrderedFavourites(): List<String>   // newest pin first
// The ordered key is written on the first toggle; until then the old set is read once, alphabetically.
```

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

These come from checking the contracts against the timetable database from the 15 November load (14,523 schedules, 213 stations, West Midlands Railway services only). They are rules the contracts depend on. All of the server-side changes in them belong to U2, the Unit that already owns the server and runs Functional Design, the NFR stages and plan-approved Code Generation (see "Amendments" for how this changes U1 and U2 in `unit-of-work.md`). Two things are called a loader in this document and they are different: the **CIF loader** is the server code that reads the daily timetable file into the database (`cif.ts`, `sqliteReplacer.ts`); the **fixture loader** is U1's code that reads the shared fixture folder (C4).

**1. What a public call is (U2, the CIF loader and the board read).**
- The timetable file uses `0000` for "no public time". The CIF loader (`cif.ts`) stores it as a real time, so 112,571 of the 253,481 stored calls (44%) are non-stopping trains. At Harrow & Wealdstone on a Monday, 117 of 255 rows were such trains. The current `/board` shows them, and they sort first because they read as 00:00.
- Rule A, both fields: an intermediate calling point whose public arrival and public departure are both `0000` (or absent) is a pass. The CIF loader stores no public times for it and marks it `pass`. An origin has only a departure and a destination only an arrival, so a `0000` there is a real time (a train that starts or ends at midnight) and is kept.
- Rule B, one field: a `0000` in just one field of an intermediate call is "no time" for that field only, and the call is a public call by its other field, unless the other field is `2358` or `2359`, in which case the `0000` is a real midnight time and is kept. The loaded database has 98 such calls (87 with a departure of `0000` and a real arrival, mostly Brookmans Park, `BSH`, for example `2201`/`0000`; 11 with an arrival of `0000` and a real departure, all Watford Junction), and none has `2358` or `2359` beside the `0000`. A `0000` kept from the first rule would sort such a call at 00:00 instead of near its real time.
- Why both fields for Rule A: a real stop has an arrival and a departure a minute or two apart, so a genuine midnight stop reads `2359`/`0001` or similar, never `0000`/`0000`. The one case Rule A wrongly drops is a stop with no dwell at exactly 00:00; it is accepted and recorded as a known edge, with a test that fixes the behaviour.
- The fix is made in the CIF loader, with tests, and the contract does not rely on the server filtering. The board read also applies the rule by the time test, not by `activity`: the loaded database has no `pass` rows at all (its activities are only `call`, `origin` and `destination`), so a database loaded before the fix is protected only by reading `0000` as above. U2 adds that guard; the fixture cases below cover it.

**2. Known stations (U2).**
- A `crs` or `toCrs` is known when it is in the server geo file, or has at least one public call in the loaded timetable. The timetable set is read once per load, not per request.
- In the loaded timetable, 34 codes that appear on calls are not in the geo file. Ten of them have at least one public call under Data rule 1, so they are known stations: `ALE, ARP, BPL, HNY, LIF, SCN, SGQ, WEO, WER` and the `X`-coded `XGQ` (its calls have real times, for example `0547`/`0547`). They are in none of the three catalogue lists and are not added to the geo file, because the catalogue check requires the same codes in all three lists and they have no coordinates. They stay without coordinates, so they do not appear in Nearby.
- The other 24 are not known stations: `SMW`, whose every call reads `0000`/`0000` (a pass), and 23 `X` codes that are junctions. They stop being calls with the CIF loader fix.
- The Android client shows the code itself as the name where a calling hint or a station name lookup has a code that is not in its catalogue. That code cannot be made a favourite and has no Nearby entry, because it has no coordinates. A row for it still opens normally (U4 and U5 Functional Design write the behaviour).

**3. Live values and the run date (U2).**
- One schedule runs on many dates (6,950 of 14,523 schedules run on more than one; the average is 26 dates, the most 150). Its calling points exist once, so a forecast recorded for one date would show on all of them. For a window that crosses midnight, tomorrow's 00:30 row would show today's 00:30 delay.
- Rule: every live write (forecast, platform, train length), every event tag and every deactivation records its run date. The date is the update's own date (`ssd`, stored as `YYYY-MM-DD`), or else the first eight digits of its `rid` (`YYYYMMDD`), in both cases converted to `YYMMDD`. The existing by-day lookup in `overlayWriter.ts` (`resolveServiceGuid`) compares `ssd` directly with the `YYMMDD` `calendar_date`; U2 applies the same conversion there. Checked against the stored updates: every forecast (`TS`) and schedule update carries `ssd` (26,098 and 442 stored; the first 20,000 `TS` rows and all 442 schedule rows checked), and the `rid` of every kind, including the 469 deactivation updates that carry no `ssd`, begins with the same eight digits. A row shows live values, tags and a deactivation only when the recorded run date equals the row's `runDate` (the `calendar_date` that selected it). Anything else shows scheduled values (Time rules).
- Deactivation is part of the rule. Today a deactivation sets `journeys.status` to `deactivated` for the whole schedule (`applyDeactivated` in `overlayWriter.ts`), so every date of the schedule would read as deactivated; 432 of the 450 deactivated schedules in the loaded database run on more than one date. The board reads a row's deactivated state from the deactivation updates recorded for its `runDate` (every one of the 469 stored deactivation updates is linked to a schedule and has a `rid` date), not from `journeys.status`. `statusLabel`, `problem` and `delayMinutes` follow from the same date-checked values.
- Where it is stored (U2): one run date column on each calling point, covering its live values (forecast times, platform, train length) together, and one run date column on each applied update (which carries tags and deactivations). A calling point therefore holds the live values of one run date at a time, with the last write winning. When an update arrives for a run date different from the one stored on that calling point, the stored forecast, platform and train length are replaced, not merged: today's `applyTs` fills a missing field from the stored value (`forecast ?? row.forecast_arr`), which would let the second date inherit the first date's values, so the merge applies only within the same run date. This is an accepted limit: live updates arrive for the run in progress, so an older run date's values are normally finished before the next date's arrive, and a board row of the older date that is shown after the overwrite shows scheduled values only (the fixture case "update for run date D+1 after D" fixes the behaviour). Tags and deactivations are separate rows per update, so they can hold several dates. The schema change follows the existing pattern of the `ensure…` upgrade functions in `sqliteSchema.ts`, which the live-update writer runs when it opens the database. The read side (`sqliteReader.ts`, which opens the file read-only) does not add the new columns to its `older-schema` list: it reads them only when they are present, so a database written before the change is not a 503. A value with no run date (every live value in such a database) shows scheduled values only until the next live update writes it again.
- The legacy mode reads today's date only and follows the same rule. It changes visibly in one way: a live value recorded for another run date no longer shows on today's row (C2 `x-compatibility`).
- The daily load still empties the live tables. The run date rule covers the hours between the day change and the next load.

**4. The row ceiling.**
- 200 is the right size for a page, not for a whole day. On a Monday Birmingham New Street has 613 public calls, and five other stations have more than 200 (Euston, Watford Junction, Aston, Kenton, Wolverhampton). About 35 calls an hour at Birmingham New Street is about six hours of rows in 200. The app asks for a window, so the ceiling does not bite there; the paging fields cover the rest.
- The cost of `earlierCount` and of reading two dates is not measured yet; it stays with the U2 NFR stages, which set a budget (for example 200 rows at the busiest station within an agreed time on the real database).
- Query shape (a requirement on U2). The current `/board` reads this station's calls in one query, then runs one more query per train to load that train's whole calling-point list, and reads every stored event tag in the database on each request. For a full day at Birmingham New Street (613 calls) that is about 613 extra queries per request. The service-day answer selects, orders, windows and limits using this station's calls alone (one query over the service days involved), then loads the full calling points and event tags in one batched query for only the rows it returns.

## Contract ownership rules

| Contract | Owner | Who may change it | How a change is agreed |
|---|---|---|---|
| C1, C2, C3 | U2 (server) | The Unit that builds the server board | Additive only. The golden responses (C4) and the contract KDD change in the same pull request. Web and Android tests must still pass. |
| C4 | U1 | U1 owns the folder, the case format and the fixture loader. U2 changes the golden responses for C1 to C3 under C1's rule. Other Units may add cases. | A new case is added with its `scope`; the fixture loader's scope list changes only with the fixture loader. |
| C5 | U1 | U1 | The comparator rules change with a test. |
| C6, C8, C9 | U4 | U4 | Members are added, never removed or renamed, once a consumer Unit has built against them. |
| C7, C10 | U5 | U5; U6, U7 and U8 add through the named slots | A slot is filled, not redesigned. |
| C11 | U5 (navigation), U7 (favourites) | The named Unit | The key names and the accessor names do not change once built. |
| C12 | U6 | U6 | A change to the saved fields bumps `formatVersion`. |

Rules that apply to every contract:
- **Additive only (Q5).** There is no version number on the wire. Consumers ignore unknown fields and decode a missing field to a default. A breaking change is not made in place; it needs a new opt-in parameter or route, written into the contract KDD with a golden response, and it needs the approval of the owner Unit.
- **The saved copy has its own format version**, separate from the wire; a change to the answer model bumps it (ADR-007).
- **Errors.** `400 {error}` for any invalid parameter; `503 {reason}` for an unreadable timetable; `404 {error}` for an unknown service; `500 {error}` for the existing catch-all. The wording of `error` is not part of the contract. The Android client also maps the gateway's 401 and 403 to `SignInRequired`.
- **Timeouts and retries (Q6).** The Android client keeps its 15 s connect and 30 s read timeouts. There is no automatic retry: a failed refresh keeps the last good board, and the next 15 s refresh is the retry. There is no second refresh while one is in flight, so after a request that times out the next attempt can start up to about 30 s after the failed one began (the read timeout) plus up to 15 s for the next tick, so about 45 s in the worst case. A calling-points fetch is repeated only when the person taps the row again.
- **Row ceiling (Q2, Q3).** 200 rows in any service-day answer, which is also the default when there is no `limit`. A larger `limit` is clamped; `appliedLimit` and `ceilingCut` say so. Legacy mode has no ceiling.
- **No new non-GET route.** `/load` and `/pair` are not changed. No authentication change is made.
- **Privacy.** No location and no favourites ever cross C1 to C3 (AC3.5.3, AC4.1.5).
- **Fixture first.** A change to C1 to C3 that affects a rule the clients mirror starts with the fixture case, then the code in each copy (ADR-013).

## Decisions this stage records

| Decision | Source |
|---|---|
| Twelve contracts are written: five wire or file agreements, one saved-file format and six Kotlin seams | Q1 A, and the review (R-05) |
| The row ceiling is 200 and the default for a request with no `limit` | Q2 A |
| A `limit` above the ceiling is clamped, not refused; `appliedLimit` reports it | Q3 A (amends AC5.2.1) |
| The calling hint is a list of `{crs, time}` objects in calling order | Q4 A |
| Additive only, no version number on the wire | Q5 A |
| Keep the existing timeouts; no automatic retry | Q6 A |
| `serviceDate` is `YYMMDD`; `cutover` and the board times on the wire are `HHMM` | Chosen here, for consistency with `calendarDate` and `after`/`before`. Open to change at the gate. |
| The station list for `crs` and `toCrs` is the server geo file (widened by the timetable's stations, see below); an unknown code is 400; a known station with no calls is an empty 200; `toCrs` equal to `crs` is 400; legacy mode keeps an empty 200 for an unknown code | Chosen here (review R-01) |
| Which time a call uses per mode, how the delay is measured and what the effective key is | Chosen here (review R-02), from ADR-002, ADR-017 and D14 |
| `ceilingCut` is a new additive field so a ceiling cut can be told from a window of exactly 200 rows | Chosen here (review R-07). Not in ADR-019, which uses `appliedLimit` alone. |
| `callIndex` counts public calls before any filter; `trainUid` is always present | Chosen here (review R-08) |
| `mode` omitted in service-day mode keeps every public call, as today's board does | Chosen here. U2 adds a fixture case. |
| `callIndex`, `nextCalls` and the paging fields appear in service-day mode only; `serviceDate` and `cutover` appear in both | Chosen here, from ADR-018 and the component behaviour text. |
| Rows are returned in selection order (effective key, then a fixed tie-break); the client orders for display | ADR-017, ADR-019 |
| The cutover setting is `BOARD_CUTOVER`, accepted as `HH:MM` or `HHMM` | Chosen here (review R-13) |
| `loadBoard` and `boardLoaded` carry a `requestId` from U5's first version | Chosen here (review R-10) |
| The Android `stations.json` asset is not part of the catalogue check | AC5.5.3, recorded here (review R-12) |
| A public call has a real public time (a `0000` on an intermediate stop is "no time"); the CIF loader is fixed to match, and U2 also guards on read by the time test | Your answer (open-questions exploration), widened to a single `0000` field by review R-17. Data rule 1. |
| The server-side data fixes (CIF loader, run-date write path and schema, read guards) are owned by U2, not U1 | Chosen here (review R-19). Amendments. |
| Each row carries its own `runDate`, and deactivation follows the run-date rule | Chosen here (review R-15, R-16). C1, Data rule 3. |
| A known station is in the geo file or has a public call in the loaded timetable; the 10 timetable-only stations are not added to the geo file | Your answer chose "geo file plus timetable stations"; the second half of it (adding the 10 to the geo file) was dropped because the catalogue check needs the same codes in all three lists. Data rule 2. |
| Live values and event tags record their run date and show only on a row of that date | Your answer (open-questions exploration). Data rule 3. |
| An intermediate stop with both public times `0000` is a pass; an origin or destination `0000` is real | Your answer (open-questions exploration). Data rule 1. |
| `/service` takes an optional `runDate` (the row's own run date) and lists public calls only | Your answer (open-questions exploration); the parameter is named `runDate`, not `serviceDate`, from review R-15. C3. |
| The app shows an unknown station code as its own name, with no favourite and no Nearby entry | Your answer (open-questions exploration). Data rule 2. |

## Amendments proposed to upstream text

- **AC5.2.1.** The case "`limit` over the cap" is a 400 in the story. Under Q3 A it is accepted and clamped; the 400 cases are 0, negatives, decimals, non-numbers and an empty value.
- **AC5.1.3.** The story says the service identity is an absent key for cancelled services. ADR-018 and C2 keep it a present key with the value null; decoders treat the two alike.
- **ADR-019.** It reports a ceiling cut through `appliedLimit` alone. This contract adds `ceilingCut` beside it.
- **`components.md` naming.** The catalogue calls the stop-times object `stopTimes`; the real field, kept for compatibility, is `board`.
- **FR6.1 and the CIF loader.** FR6.1 treats dropping non-public calls as a board filter. The timetable data shows the CIF loader stores non-stopping trains as `0000` calls, so FR6.1 also needs the CIF loader fix (Data rule 1), made in U2. Suggested wording: "A stop with no public time is not a public call, and is not stored as one."
- **`unit-of-work.md`, U1 and U2.** The Unit plan gives U2 the board query, the HTTP route and the service-day module only. Three further server changes belong to U2 and are added to its responsibilities when Delivery Planning and U2's Functional Design pick this contract up: the CIF loader fix (`cif.ts`, Data rule 1); the run-date write path and schema (`overlayWriter.ts`, `sqliteSchema.ts`, Data rule 3); and the read-side guards in `trainViews.ts` (Data rules 1 and 3). U2's likely folders add `server/src/cif.ts`, `overlayWriter.ts` and `sqliteSchema.ts`. U1 keeps its scope and its skipped stages: the fixture folder, the fixture loader, the guardrails and the catalogue check, which add no business rule. `unit-of-work.md` is not edited here; the owner change is recorded in this contract and carried forward.
- **The station check (NFR and C1 text).** Wherever a requirement says the station list is the geo file, it is the geo file plus the stations seen in the timetable (Data rule 2).
- **`/service`, C3.** The answer keeps its shape. It gains an optional `runDate` request parameter (the row's own run date from C1; absent means no date filter, so the existing callers keep today's live values), and its stops are public calls only once the CIF loader is fixed (a pass-through is left out instead of showing `0000`, for every caller).
- **C1 and C2 rows.** Both gain an additive `runDate` field. C1 rows were not yet built, so this is a contract change at no cost; the legacy row gains it additively.

## Changes made after the review

The architecture review gave NOT-READY with five major findings (R-01 to R-05) and nine others, all fixed in this document: the station list and parameter rules (R-01), the time rules and the clock (R-02), module placement and the reducer slots (R-03), the fixture format (R-04), the extra contracts C9 to C12 (R-05), a valid C2 (R-06), the paging flag edge cases and `ceilingCut` (R-07), `callIndex` and `trainUid` (R-08), the error surface and the retry delay (R-09), request identity in the events (R-10), the amendments and open questions (R-11), the catalogue check inputs (R-12), the glossary, patterns and setting name (R-13), and ownership of the goldens and the specs (R-14). The review is limited to one pass in this stage, so these changes have not been reviewed again.

After the gate, the open questions were checked against the loaded timetable database and the server code, and you answered the choices that came out of it. That produced the "Data rules" section, the `Public call`, `Known station` and `Run date` glossary terms, the live-values rule in "Time rules", the `delayMinutes` note, an optional `runDate` on `/service`, new fixture cases, new decisions and new amendments. A second review of that material (iteration 2) found six more points (R-15 to R-20); they were fixed here: a per-row `runDate` and the `/service` parameter renamed to match, the deactivation rule, a single `0000` field, the fixture case format, the owner Unit of the server-side fixes and corrections to the station list and the legacy notes. A third review (iteration 3) found R-15 (major) and five more (R-18, R-20 to R-23); they were fixed here: the run date is the date a run starts on (a crossing train keeps the earlier date), a fixture way to make the timetable unreadable and the station lists moved beside `rows`, the corrected 24 missing codes, no date filter on `/service` when `runDate` is absent so the existing callers keep working, how one run date per calling point is stored and the `ssd` and `rid` date conversion, and `runDate` in the C7 and C9 seams. None of the fixes in the last two rounds has been reviewed except as described.

## Open questions

Answered by the check against the loaded timetable (see "Data rules"):

| Question | Answer |
|---|---|
| Does the geo file hold every station with calls in the timetable? | No. 10 real stations (`ALE, ARP, BPL, HNY, LIF, SCN, SGQ, WEO, WER, XGQ`; `XGQ` is a station despite its `X`) are missing and are known through the timetable instead. The other 24 missing codes are not known stations: `SMW` (only `0000` times) and 23 `X` junction codes that only looked like calls. Data rule 2. |
| Is a forecast shown correctly for a call on the next date? | No. A schedule's calling points are shared by every date it runs. Fixed by the run date rule. Data rule 3. |
| Can the delay at a call differ from `delayMinutes`? | Yes, by design: `delayMinutes` is the largest lateness anywhere on the service. A fixture case now proves it. |
| Is 200 rows the right ceiling? | Yes as a page size. It is not a whole-day size at 6 stations. Data rule 4. |
| Can a genuine midnight stop arrive as `0000`? | No for an intermediate stop: arrival and departure differ by a minute or two, so a pass is both `0000`. An origin or destination `0000` is kept. One edge is accepted (a no-dwell stop at exactly 00:00). Data rule 1. |
| Does a live update carry the run date? | Yes: `ssd` on every forecast and schedule update, and the `rid` prefix on every kind. Data rule 3. |
| Should `/service` take a run date? | Yes, an optional `runDate`, taken from the row's own `runDate`. C3. |
| How does `/service` show a pass-through? | It leaves it out of `stops`. C3. |
| What does the app show for a code not in its station list? | The code itself as the name, no favourite, no Nearby entry. Data rule 2. |

Still open:

| Contract | Question | Blocks |
|---|---|---|
| C1 | The cost of `earlierCount` and of reading two dates (NFR10) is not measured. The query shape is set (Data rule 4); the budget is set in the NFR stages. | U2 NFR stages |
| C4 | The exact field names inside `services` (for example the key names of a stop) and inside `answer` for each scope are completed when U1 writes the fixture loader. The content of each (run dates, live values per run date, a stop kind, the station lists) and the shape of `expected` are fixed above. | U1 Code Generation |
| C6, C7, C9, C10 | The member lists of the Kotlin seams are completed in the provider Unit's Functional Design. | U4, U5 Functional Design |
| C3 | `/pair` (unchanged) matches trains between two stations from the stored stops. Once a pass-through is stored as a pass, does `/pair` still match a train that only passes a station, and should it? | U2 Functional Design |
| C1 | After this release, a service-day spike (D19) settles which run dates the loaded timetable holds. | Not blocking; after the release |
