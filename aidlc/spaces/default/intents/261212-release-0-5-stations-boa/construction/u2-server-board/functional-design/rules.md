# Business rules: U2 `u2-server-board` (Release 0.5 "Stations & boards")

The decision logic of the server board: what a public call is, how a request is checked, how a service day is chosen, which calls are rows and in what order, which live values a row may show, and how `/service` and the legacy `/board` differ. Wire shapes and examples are in [KDD-008](../../../../../../../../docs/kdd/008-board-contract.md) and the fixture folder `apps/local-timetable/contract/board/`; where a rule below and a fixture case disagree, the fixture case is wrong or this rule is, and the owner (U2) fixes the one that is wrong under C1's change rule.

## Glossary

| Term | Meaning |
|---|---|
| Rule A, Rule B | The two `0000` rules for a public call (Data rule 1 of KDD-008): BR1.1 and BR1.2. |
| Pure function | A function of its arguments only: no clock, no database, no logging. The design puts every rule below that can be pure into one (see `functional-spec.md`). |
| Edge | The HTTP route, the database read and write, and the logger. Rules that name an edge are applied there and nowhere else. |
| Run date | `YYMMDD`, the date a run of a schedule starts on. |
| Key, effective key | The service-day key of a time, and that key plus the delay at the call (see `entities.md`). |
| Date-checked | A live value that has been compared with the row's run date and kept only when equal (BR5.4). |

## Rules

```yaml
rules:
  # ---------------------------------------------------------------- Group 1: what a public call is
  - id: BR1.1
    statement: An intermediate stop whose public arrival and public departure are both "0000" or absent is a pass.
    category: constraint
    applies_to: StoredCall (kind intermediate)
    trigger: The CIF loader reads a location record; the board and service read build a PublicCallView.
    logic: >
      IF the stop is neither the first nor the last stop of its schedule AND each of publicArr and publicDep is
      absent or "0000" THEN publicArr and publicDep are both absent and the stop is a pass.
    violation: Not applicable (classification). A pass is never an error.
    source: FR6.1; KDD-008 Data rule 1, Rule A

  - id: BR1.2
    statement: A "0000" in one field only of an intermediate stop is "no time" for that field, unless the other field is 2358 or 2359.
    category: constraint
    applies_to: StoredCall (kind intermediate)
    trigger: As BR1.1.
    logic: >
      IF exactly one of publicArr and publicDep is "0000" AND the other is a real time THEN
        IF the other time is 2358 or 2359 THEN the "0000" is a real midnight time and is kept
        ELSE the "0000" field becomes absent and the stop is a public call by its other field.
    violation: Not applicable.
    source: FR6.1; KDD-008 Data rule 1, Rule B (cases intermediate-stop-zero-one-field)
    note: Known edge, accepted by the contract - an arrival of 0000 with a departure of 0010 loses its arrival.

  - id: BR1.3
    statement: An origin keeps a "0000" departure and a destination keeps a "0000" arrival, because there it is a real time.
    category: constraint
    applies_to: StoredCall (kind origin or destination)
    trigger: As BR1.1.
    logic: >
      IF the stop is the first stop of its schedule THEN only its departure is read and "0000" is a real time.
      IF the stop is the last stop THEN only its arrival is read and "0000" is a real time.
      A first or last stop is therefore always a public call.
    violation: Not applicable.
    source: FR6.1; KDD-008 Data rule 1

  - id: BR1.4
    statement: The CIF loader never stores a raw "0000" public time on an intermediate stop, and never replaces a raw "0000" by the working time.
    category: constraint
    applies_to: CIF loader (the location records of a schedule)
    trigger: The daily timetable file is loaded.
    logic: >
      The loader reads the public arrival and the public departure columns. A blank public column falls back to the working
      time of that kind, as today (kept; the real feed never leaves the column blank). A "0000" public column does NOT fall back:
      it is passed on as "0000" to BR1.1 and BR1.2, which clear it.
      A stop that cleans to no public time at all is stored with both times null and the activity "pass".
      The same pure classification function is used here and by the board read (BR1.5), so the two cannot disagree.
    violation: Not applicable. A file that holds no "0000" loads exactly as before.
    source: FR6.1; AC5.1.1; KDD-008 Data rule 1 ("the fix is made in the CIF loader")

  - id: BR1.5
    statement: The board and service read applies BR1.1 to BR1.3 itself, by the time test and not by the stored activity, so a database loaded before the fix gives the same answers.
    category: constraint
    applies_to: PublicCallView, ServiceDetail
    trigger: Any read of a schedule's stops.
    logic: >
      Every stored stop is reclassified from its stored publicArr and publicDep, using its position (first, last, or intermediate)
      in the schedule's stop order. The stored activity is never consulted.
    violation: Not applicable.
    source: FR6.1; KDD-008 Data rule 1 (cases pass-through-not-a-row, service-leaves-pass-through-out)

  - id: BR1.6
    statement: A pass stays stored, and `/pair` and `/network` are not changed.
    category: policy
    applies_to: StoredCall, `/pair`, `/network`, `/network-map`
    trigger: Any read by those routes.
    logic: >
      The loader keeps the pass row (with null times). `/pair` matches by stored station code over all stops, as today,
      so a train that only passes the second station is still matched by `/pair`.
    violation: Not applicable.
    source: AC5.8.3 ("`/pair` is unchanged"); KDD-008 C3 ("`/pair` is not changed in this release")
    note: The board filter `toCrs` and `/pair` therefore differ for a pass-only second station. That is deliberate and recorded as a known limit (decision D-U2-1).

  - id: BR1.7
    statement: Only public calls are board rows, calling hints, service stops, reached and next stations, call indexes and known-station evidence.
    category: constraint
    applies_to: BoardCall, NextCall, ServiceDetail, KnownStationSet
    trigger: Every board and service read.
    logic: >
      The PublicCallView holds public calls only. Everything downstream of it (callIndex, nextCalls, toCrs matching, reached and
      next, scheduled time, the known-station set) works on that view, so a pass can never change any of them.
    violation: Not applicable.
    source: FR6.1; FR2.5; AC5.1.1; AC5.8.3

  # ---------------------------------------------------------------- Group 2: the request
  - id: BR2.1
    statement: A request with any of `mode`, `after`, `before` or `limit` is service-day mode; a request with none of them is legacy mode.
    category: policy
    applies_to: BoardRequest
    trigger: A `/board` request arrives.
    logic: >
      IF any of the four parameters is present (even empty) THEN modeKind is serviceDay ELSE legacy.
      `toCrs` alone stays legacy (ADR-018). A repeated parameter uses its first value.
    violation: Not applicable.
    source: ADR-018; AC5.2.2; AC5.8.1

  - id: BR2.2
    statement: In service-day mode `crs` must be present, trimmed, three upper-case letters and a known station; otherwise 400.
    category: validation
    applies_to: BoardRequest.crs
    trigger: Service-day mode.
    logic: >
      Trim. IF missing, empty or not three letters A to Z THEN 400 {error}. Case is not changed (a lower-case code is 400).
      The known-station check is BR2.8 and comes after BR2.4 to BR2.6 and the 503 check.
    violation: 400 {error}.
    source: AC5.2.1; KDD-008 C1

  - id: BR2.3
    statement: `toCrs` is optional; an empty value is absent; a present value must be three upper-case letters, a known station, and not equal to `crs`.
    category: validation
    applies_to: BoardRequest.toCrs
    trigger: Service-day mode, with `toCrs` present.
    logic: >
      Trim. Empty means absent. IF not three letters A to Z, or equal to crs THEN 400 {error}. The known-station check is BR2.8.
      In legacy mode `toCrs` keeps its old meaning with no new validation.
    violation: 400 {error}.
    source: AC5.2.1; KDD-008 C1

  - id: BR2.4
    statement: `mode`, when present, must be `departures` or `arrivals`; otherwise 400.
    category: validation
    applies_to: BoardRequest.mode
    trigger: Service-day mode, with `mode` present.
    logic: IF mode is present AND is not exactly departures or arrivals (including empty) THEN 400 {error}.
    violation: 400 {error}.
    source: AC5.8.1; KDD-008 C1

  - id: BR2.5
    statement: `after` and `before` must be valid clock times, and `after` must not be later than `before` as keys.
    category: validation
    applies_to: BoardRequest.after, BoardRequest.before
    trigger: Service-day mode, with either present.
    logic: >
      A valid value is four digits HHMM with hour 00 to 23 and minute 00 to 59; "2460", "24:00", "abc" and empty are invalid (400).
      The keys of after and before are worked out as BR3.4 says. IF key(after) is greater than key(before) THEN 400.
      Equal keys are valid and give an empty window.
    violation: 400 {error}.
    source: AC5.2.1; FR6.3

  - id: BR2.6
    statement: `limit` must be digits only, 1 to 999999999, with no sign, decimal point or leading zero; otherwise 400.
    category: validation
    applies_to: BoardRequest.limit
    trigger: Service-day mode, with `limit` present.
    logic: IF limit does not match one to nine digits, the first not zero THEN 400 {error}. 0, -1, 1.5, +5, 007, abc, empty and ten digits are all 400. A value above 200 is valid and is clamped later (BR4.10).
    violation: 400 {error}.
    source: AC5.2.1; AC5.2.2; KDD-008 C1

  - id: BR2.7
    statement: The checks run in a fixed order, so the same bad request always gets the same status.
    category: policy
    applies_to: The `/board` route
    trigger: Every `/board` request.
    logic: >
      1. Parse and validate every parameter that needs no database (BR2.2 to BR2.6; in legacy mode only "crs required").
      2. Open the timetable read-only (BR2.9). IF it cannot be read THEN 503 {reason}.
      3. Check that crs and toCrs are known stations (BR2.8). IF not THEN 400 {error}.
      4. Run the query.
      Step 1 never touches the database, so an invalid parameter is 400 even when the timetable is unreadable. A code in the geo
      file with an unreadable timetable is 503, because the request reaches the database.
    violation: Per step.
    source: AC5.2.1; FR6.6; KDD-008 Parameter rules (cases unavailable-station-503, unknown-crs)

  - id: BR2.8
    statement: A station code is known when it is in the geo file or has at least one public call in the loaded timetable.
    category: validation
    applies_to: KnownStationSet
    trigger: Step 3 of BR2.7 (service-day mode only).
    logic: >
      The geo codes are read once at start-up. The timetable codes are every station code with at least one public call (BR1.7),
      read once per generation and kept until the generation changes (BR4.13). IF crs or toCrs is in neither THEN 400.
      The ten codes that have public calls but no geo entry (ALE, ARP, BPL, HNY, LIF, SCN, SGQ, WEO, WER, XGQ) are known
      through the timetable. The other codes that appear only on passes or on 0000/0000 calls (SMW and the X junction codes) are not.
    violation: 400 {error}.
    source: AC5.2.1; KDD-008 Data rule 2 (cases known-station-via-timetable)

  - id: BR2.9
    statement: The server reads the timetable read-only, adds no route that changes anything, and keeps the existing 503 reasons.
    category: constraint
    applies_to: The HTTP edge, the database reader
    trigger: Every request.
    logic: >
      Every route stays GET. The database is opened read-only and is never created or rewritten by a request: a missing file stays
      missing and the file's SHA-256 is the same before and after any request, error paths included. No source file of the
      timetable server imports `schedule_poc`. The reason of a 503 is one of the shared list `missing`, `deleted`, `locked`,
      `older-schema` (the fixture's reasons.json), and the required-column test that gives `older-schema` is not extended by this release.
    violation: A route that is not GET or a write by a reader is a defect, found by the route inventory test and the hash test.
    source: NFR5; NFR7; AC5.1.4; AC5.1.5; FR6.6

  - id: BR2.10
    statement: The failure bodies are `{error}` for 400, 404 and 500 and `{reason}` for 503, and no client depends on the wording of `error`.
    category: constraint
    applies_to: ErrorBody
    trigger: Any failed request.
    logic: >
      400 and 404 carry an `error` string; 503 carries a `reason` from the shared list. 500 stays the existing catch-all.
      The legacy `/board` with no crs answers 400 {error: "crs required"} as today.
    violation: Not applicable.
    source: FR6.6; AC5.1.2; AC5.1.4

  # ---------------------------------------------------------------- Group 3: the service day
  - id: BR3.1
    statement: The cutover is the setting `BOARD_CUTOVER` as HH:MM or HHMM, read once at start-up, default 0400; an invalid or empty value falls back to 0400 with one logged warning.
    category: policy
    applies_to: ServiceDayClock.cutover
    trigger: The server starts.
    logic: >
      IF the variable is unset THEN 0400 and no warning.
      ELSE accept `HH:MM` or `HHMM` with hour 00 to 23 and minute 00 to 59; anything else (25:00, abc, empty) gives 0400 and
      one warning line at start-up. The server does not refuse to start (ADR-003). The wire form is always HHMM.
    violation: Falls back; never an error to a client.
    source: AC5.2.3; FR6.5; D19; ADR-003

  - id: BR3.2
    statement: The service date is today's London date, or yesterday's when the time now is before the cutover.
    category: calculation
    applies_to: ServiceDayClock.serviceDate
    trigger: A service-day request (legacy mode uses the calendar date, BR6.1).
    logic: IF the minutes of nowHhmm are less than the minutes of the cutover THEN serviceDate is calendarDate minus one day ELSE calendarDate. The day before is found by calendar arithmetic, so month and year ends are right.
    violation: Not applicable.
    source: FR6.5; ADR-002 (the service-day key); ADR-017

  - id: BR3.3
    statement: The service-day key of a clock time is the minutes since the cutover, from 0 to 1439.
    category: calculation
    applies_to: serviceDayKey
    trigger: Any ordering, window or upcoming test.
    logic: key(hhmm) = (minutes(hhmm) - minutes(cutover) + 1440) modulo 1440. A time before the cutover sorts after the evening; a string comparison of HHMM is never used.
    violation: Not applicable.
    source: AC3.4.6; FR6.5; FR2.10 via FR6.3; ADR-002

  - id: BR3.4
    statement: `after` is inclusive and `before` is exclusive on the effective key; `before` equal to the cutover means the end of the day; no `before` means no end.
    category: calculation
    applies_to: BoardRequest window
    trigger: Service-day mode.
    logic: >
      Window start: IF after is absent THEN 0 ELSE key(after) (so after equal to the cutover is 0).
      Window end: IF before is absent THEN none (rows whose effective key is 1440 or more stay in, so a delayed 03:55 train is
      still on the board at 03:58). IF before equals the cutover THEN 1440. ELSE key(before).
      A call is in the window when start <= effective key and (no end or effective key < end).
      after equal to before at a clock time inside the day is an empty window (valid); both equal to the cutover is the whole day.
    violation: key(after) > key(before) is 400 (BR2.5).
    source: AC5.2.1; AC3.4.5; AC3.4.6; FR6.3

  - id: BR3.5
    statement: Each public time of a run has a physical date and time, found by adding a day wherever the scheduled times step backwards along the stop order.
    category: calculation
    applies_to: PublicCallView (PublicStop.physicalArr, physicalDep)
    trigger: Building the BoardCalls of a run.
    logic: >
      Walk the public calls in stop order, keeping the previous scheduled time (the previous call's departure, else its arrival; for
      the first time of the run, none). For each time (arrival, then departure, of each call): IF it is earlier than the previous
      time on the clock THEN add one day to the running day offset. The physical date is the run date plus the offset.
      Only scheduled public times are compared, never forecasts, so an early forecast across midnight cannot make a false extra day.
      Stops with no public time are skipped. At one call the departure is compared with the same call's arrival.
    violation: Not applicable.
    source: ADR-017; AC3.4.7; AC3.4.6 (cases midnight-order, date-selection, early-forecast-null-time)

  - id: BR3.6
    statement: A call belongs to service day S when its scheduled physical time falls from S at the cutover up to, but not including, S plus one day at the cutover.
    category: calculation
    applies_to: BoardCall selection
    trigger: Service-day mode.
    logic: >
      Read the day records of the three run dates S-1, S and S+1. For each run, find the public calls at the station, give each its
      physical time (BR3.5) of the kind BR4.1 names, and keep those whose physical time lies in [S at cutover, S+1 at cutover).
      Selection never uses the forecast; the effective key only orders and windows the rows (BR4.8).
      A call on run S+1 at 01:00 and a call on run S at 23:45 are both in S; the call at 23:45 on run S+1 is in the next day.
      The run date of the row is the run's own date, which need not equal S.
    violation: Not applicable.
    source: ADR-017; AC3.4.7; FR6.5
    note: ADR-017 names the two run dates S and S+1. S-1 is added here for a train that starts the evening before and calls after the cutover (decision D-U2-2). No fixture case depends on it.

  - id: BR3.7
    statement: One answer never holds the same service identity and call index twice.
    category: constraint
    applies_to: BoardAnswer.trains
    trigger: Every service-day answer.
    logic: >
      One service day is one day long and one run's call at one station has one scheduled clock time, so a schedule that runs on two
      dates can have a call in the day for one run date only. serviceGuid (else trainUid) plus callIndex is therefore unique.
      The build step asserts it (it cannot happen unless the data is wrong).
    violation: A duplicate is a defect, found by a test over the fixture.
    source: AC1.2.9 (stable key); KDD-008 Time rules

  - id: BR3.8
    statement: On the two clock-change days the key is wall-clock minutes and is inexact by up to an hour; this is accepted.
    category: policy
    applies_to: serviceDayKey, the window
    trigger: A request on the last Sunday of March or October.
    logic: The server uses wall-clock minutes since the cutover with no correction. The fixture cases clock-change-spring and clock-change-autumn record the wall-clock result with the words "KNOWN DIVERGENCE (D15, accepted)".
    violation: Not applicable.
    source: AC3.4.8; D15

  # ---------------------------------------------------------------- Group 4: which calls, in what order
  - id: BR4.1
    statement: A call is judged on its departure in Departures, its arrival in Arrivals, and with `mode` omitted its departure if it has one, else its arrival.
    category: calculation
    applies_to: BoardCall.selectionHhmm
    trigger: Service-day mode.
    logic: >
      The scheduled time is the public time of that kind; the expected time is the forecast time of that kind when there is one
      (date-checked, BR5.4). In Departures a call with no public departure is dropped; in Arrivals a call with no public arrival is dropped
      (BR4.6). The call's physical time (BR3.6) is that of the same kind.
    violation: Not applicable.
    source: AC3.1.1; AC3.1.2; KDD-008 Time rules

  - id: BR4.2
    statement: The delay at the call is the expected time minus the scheduled time, the short way round midnight, and is never below zero.
    category: calculation
    applies_to: BoardCall.delayAtCall
    trigger: Service-day mode.
    logic: >
      IF the call has no date-checked forecast of the kind BR4.1 names, or the call is cancelled, THEN 0.
      ELSE d = expected - scheduled in minutes, brought into -720 to 720 by adding or subtracting 1440; IF d <= 0 THEN 0 (an early train adds
      no delay, D14) ELSE d.
      This is not the row's `delayMinutes`, which is the service's largest lateness at any call (BR5.6). A train late at its origin and
      on time here has a delay of 0 at this call.
    violation: Not applicable.
    source: AC5.2.4; D14; KDD-008 Time rules (cases early-forecast-null-time, late-at-origin-on-time-here)

  - id: BR4.3
    statement: The effective key of a call is the key of its scheduled time plus the delay at the call.
    category: calculation
    applies_to: BoardCall.effectiveKey
    trigger: Service-day mode.
    logic: effectiveKey = key(scheduled time of the kind BR4.1 names) + delayAtCall. It can be 1440 or more.
    violation: Not applicable.
    source: AC5.2.4; AC3.1.6; D14

  - id: BR4.4
    statement: The row filters run in one fixed order, and the limit comes last.
    category: policy
    applies_to: BoardQuery
    trigger: Service-day mode.
    logic: >
      1. The calls of the service day (BR3.6), public calls only (BR1.7).
      2. The strict mode (BR4.6).
      3. The calling-order filter `toCrs` (BR4.7).
      4. The paging counts are taken on the result of step 3 (BR4.11).
      5. The window (BR4.8).
      6. The order (BR4.9) and then the limit and the ceiling (BR4.10).
      A filtered page is full when more matches exist: the limit applies after the filter and the window.
    violation: Not applicable.
    source: AC5.8.2; AC5.8.1; KDD-008 C1 description

  - id: BR4.5
    statement: `callIndex` is the 0-based position of a call among the run's public calls at the station, counted before any filter.
    category: calculation
    applies_to: BoardCall.callIndex
    trigger: Service-day mode.
    logic: >
      Over the whole run (not only the part inside the service day), in stop order, count the public calls at the station.
      A loop that calls twice gives indexes 0 and 1. The index does not change when mode, toCrs or the window changes. 0 for an ordinary service.
    violation: Not applicable.
    source: AC1.2.9; AC3.6.3 (cases loop-calls-twice, one-train-two-favourites)

  - id: BR4.6
    statement: Departures keeps calls that depart here; Arrivals keeps calls that arrive here; with `mode` omitted every public call is kept.
    category: constraint
    applies_to: BoardCall
    trigger: Service-day mode.
    logic: >
      Departures: keep a call that has a public departure (an origin, or a call with a departure); a terminating call is dropped.
      Arrivals: keep a call that has a public arrival; an origin is dropped. No mode: keep all.
    violation: Not applicable.
    source: AC3.1.1; AC5.8.1

  - id: BR4.7
    statement: With `toCrs`, a call is kept when the same run also has a public call at `toCrs` later in stop order.
    category: constraint
    applies_to: BoardCall
    trigger: Service-day mode with `toCrs`.
    logic: >
      Calling order is stop order, not clock time: a train 23:50 here and 00:20 at X is matched; the same train with X before here is not.
      A loop that calls here twice with X between them is kept for the first call only (the second has no X after it) and for both when X
      comes last. A pass at X does not match (BR1.7). A cancelled call is matched by the same rule when its stops are known;
      a cancelled call whose stops cannot be found is left out of a filtered answer (BR4.14).
      The filter does not change `nextCalls` or `callIndex`.
    violation: Not applicable.
    source: AC5.8.3; FR6.4; FR2.5

  - id: BR4.8
    statement: The window is applied to the effective key, after the service day has chosen the calls.
    category: constraint
    applies_to: BoardCall
    trigger: Service-day mode.
    logic: >
      Keep a call when it is in the window of BR3.4. A delayed call whose effective key is at or past `before` is outside the window
      although its scheduled time is inside; an early train keeps its scheduled key (BR4.2). Across consecutive windows every call is
      in exactly one, so a delayed train is neither lost nor shown twice.
    violation: Not applicable.
    source: AC5.2.4; AC3.4.3; AC3.4.6; D14

  - id: BR4.9
    statement: Rows are in selection order: effective key, then scheduled key, destination station code, platform, service identity, call index.
    category: constraint
    applies_to: BoardAnswer.trains
    trigger: Service-day mode.
    logic: >
      Sort ascending on: effectiveKey; scheduled key of the time of BR4.1; destCrs (code order); platform (text order, a call with no platform
      after those that have one); serviceGuid, else trainUid; callIndex. The order is total, so a larger limit always returns a superset of a
      smaller one, and a repeated request returns the same rows. Clients re-order for display (D1).
    violation: Not applicable.
    source: AC5.2.4; AC1.2.9; FR6.5 (cases equal-time-tie-break, midnight-order)

  - id: BR4.10
    statement: The row ceiling is 200; a larger or missing limit means 200; `appliedLimit` and `ceilingCut` say what happened.
    category: constraint
    applies_to: BoardAnswer
    trigger: Service-day mode.
    logic: >
      appliedLimit = the requested limit, or 200 when there is none or it is above 200. The first appliedLimit rows of BR4.9 are returned.
      ceilingCut is true when more calls matched the request's window than were returned AND the request had no limit or a limit above 200.
      It is false when a limit of 200 or less is the only reason rows are missing.
    violation: Not applicable.
    source: AC5.2.2; NFR10; FR6.3 (case row-ceiling-cut)

  - id: BR4.11
    statement: `earlierCount`, `hasMoreBefore` and `hasMoreAfter` tell the client what lies outside the rows returned.
    category: calculation
    applies_to: BoardAnswer
    trigger: Service-day mode.
    logic: >
      earlierCount = the number of calls of this mode and filter in the service day whose effective key is before the window start
      (key 0 when there is no `after`). It is a count, not capped by the ceiling. hasMoreBefore = earlierCount > 0.
      hasMoreAfter = at least one more call of this mode and filter in the service day lies after the last row returned in selection order
      (for an empty answer: at or after the window start), whether beyond the window end, the limit or the ceiling.
      It does not by itself say the window was cut; ceilingCut does.
    violation: Not applicable.
    source: AC3.4.2; AC5.8.1; KDD-008 C1

  - id: BR4.12
    statement: `nextCalls` holds up to 3 public calls after this call (before it in Arrivals), in calling order.
    category: calculation
    applies_to: BoardRow.nextCalls
    trigger: Service-day mode.
    logic: >
      From the run's public calls in stop order: Departures and no mode, the next 3 after this call; Arrivals, the last 3 before it
      (still in calling order). Each entry is the station code and the scheduled time, the public arrival else the public departure.
      A loop's later visits count. Empty when there are none. The hint is not changed by `toCrs`, the mode filter or the window.
    violation: Not applicable.
    source: AC3.8.1; AC3.8.2

  - id: BR4.13
    statement: A board answer costs a fixed small number of queries, whatever the size of the station.
    category: constraint
    applies_to: BoardQuery, KnownStationSet
    trigger: Every board request.
    logic: >
      Query 1 (two statements: the day records, then the stops) finds the schedules that have a public call at the station on the three run dates. For every stop of those schedules it returns the
      stop order, the station code and the scheduled public times (the physical time of a call needs the earlier stops of its run, and the
      calling-order filter and the hint need the later ones). For the stops at the requested station only, it also returns the live columns that
      decide order and window: the forecast times, the platform and the live run date. The filters, delay, order, window, limit and paging counts are
      then worked out in memory on that result.
      Query 2 loads the live columns of all the stops of only the schedules of the rows returned, in one batch (for reached and next stations,
      the service-wide delay and the row's board times). Query 3 loads the recorded updates of only those schedules, for the row run dates, in one
      batch (deactivation and event tags). There is no query per service, and the event tags are not read for the whole database.
      The timetable-station set is read once per generation (the generation is read on every request, a cheap lookup) and reused.
    violation: Not applicable.
    source: NFR1; NFR10; KDD-008 Data rule 4
    note: KDD-008 says the selection uses "this station's calls alone". The physical time rule needs the other stops' scheduled times, so query 1 carries them (a narrow projection with no live values); this station's own live columns come with it, and the full live columns and the tags are read for the returned rows only (decision D-U2-3).

  - id: BR4.14
    statement: A cancelled run is a row with no service identity, and it is in every mode and window like any other call.
    category: policy
    applies_to: BoardRow (cancelled)
    trigger: A day record is cancelled for a run date and has a schedule.
    logic: >
      The call is found, selected, windowed and filtered as any other call (delay 0, BR4.2). The row has serviceGuid null, trainUid present,
      statusLabel cancelled, problem true, delayMinutes null, reachedCrs and nextCrs null, and cancellationLabel "cancelled". A cancelled
      call is kept even when its time is already past (the client decides what to hide).
      A cancelled day record with no schedule (a cancellation record that wins the date and keeps no calling points) has no stops to find,
      so it is never a row, in any mode, as today (decision D-U2-4).
    violation: Not applicable.
    source: AC1.2.7; AC3.4.1; AC5.1.3; AC5.8.3; FR6.2; FR6.4

  - id: BR4.15
    statement: `reachedCrs`, `nextCrs` and `boardTime` keep their meaning and are worked out from the public calls and the date-checked values.
    category: calculation
    applies_to: BoardRow
    trigger: Building a row.
    logic: >
      reachedCrs and nextCrs come from the existing helper over the run's public calls, the date-checked times and the London time now,
      and are null on a cancelled row. boardTime is the board clock for this call, the forecast departure, else the forecast arrival, else
      the public departure, else the public arrival, and does not change with the mode. board.arr and board.dep are the forecast else the public time.
    violation: Not applicable.
    source: FR6.2; AC5.1.3

  # ---------------------------------------------------------------- Group 5: live values belong to one run date
  - id: BR5.1
    statement: A live update's run date is its own date `ssd`, else the date at the start of its `rid`.
    category: calculation
    applies_to: RecordedUpdate.updateRunDate, StoredCall.liveRunDate
    trigger: The overlay writer applies an update.
    logic: >
      IF the update has a usable `ssd` (YYYY-MM-DD or YYYYMMDD) THEN its YYMMDD. ELSE IF its `rid` starts with eight digits THEN those
      digits as YYMMDD. ELSE no run date (absent). The result is stored as YYMMDD, the same token as `calendar_date`.
    violation: An update with no derivable run date is still applied; its values carry no run date and so show on no board row (BR5.4).
    source: KDD-008 Data rule 3; NFR4

  - id: BR5.2
    statement: A stored call holds the live values of one run date at a time; an update for another run date replaces them and is never merged with them.
    category: constraint
    applies_to: StoredCall (live values), overlay writer
    trigger: A train-status update names a location of a schedule.
    logic: >
      IF the stored liveRunDate equals the update's run date (both absent counts as equal) THEN keep today's behaviour: a field the update
      does not carry keeps its stored value. ELSE the stored forecast arrival, forecast departure, platform, platform-suppressed flag and
      train length are discarded first, so the call holds only what this update carries. Either way liveRunDate becomes the update's run date.
      Locations the update does not name are left as they are (they keep their own liveRunDate).
    violation: Not applicable.
    source: KDD-008 Data rule 3 (cases update-for-next-run-date, two-run-dates-one-answer)

  - id: BR5.3
    statement: Every recorded update stores its run date, so event tags and deactivations are per run date.
    category: constraint
    applies_to: RecordedUpdate
    trigger: The overlay writer records an update (train status, schedule change, deactivation).
    logic: >
      The update row gets updateRunDate (BR5.1) beside its existing fields. The event tags of a row are the tags of the updates of its
      service whose updateRunDate equals the row's run date, each tag once, in order of first appearance. The writer still sets the schedule's
      status to deactivated for the routes that read the schedule as a whole (BR1.6).
    violation: Not applicable.
    source: KDD-008 Data rule 3 (case deactivated-one-run-date)

  - id: BR5.4
    statement: A row shows forecasts, platform, length, event tags and deactivation only when they were recorded for the row's own run date.
    category: constraint
    applies_to: LiveOverlay (board rows, legacy rows, service detail with a run date)
    trigger: Building a row or stop.
    logic: >
      IF the stored call's liveRunDate equals the row's runDate THEN its live values are used ELSE the call is shown with scheduled
      times only: forecasts absent, platform absent, platform-suppressed false, length absent. The same test applies to updates (BR5.3, BR5.5).
      A row on a date with no live record has delayMinutes null, statusLabel "on time" and problem false; a cancelled row is cancelled by the schedule, not by a live value.
    violation: Not applicable.
    source: KDD-008 Time rules and Data rule 3 (cases update-for-next-run-date, two-run-dates-one-answer)

  - id: BR5.5
    statement: A row is deactivated only when a deactivation update was recorded for its run date.
    category: constraint
    applies_to: LiveOverlay.deactivated
    trigger: Building a row (board) or a service detail with a run date.
    logic: >
      deactivated is true when the service has a recorded update of type deactivated whose updateRunDate equals the row's run date.
      The schedule's status is not read for this, because it covers all dates. Legacy rows follow the same rule.
      `/service` with no run date still reads the schedule's status, as today (BR7.3).
    violation: Not applicable.
    source: KDD-008 Data rule 3 (case deactivated-one-run-date)

  - id: BR5.6
    statement: `statusLabel`, `problem` and `delayMinutes` keep their derivation and are worked out from the date-checked values of the whole service.
    category: calculation
    applies_to: BoardRow, ServiceDetail
    trigger: Building a row.
    logic: >
      delayMinutes = the largest lateness, over every call of the service (passed and later calls included), of a date-checked forecast against its
      public time of the same kind, the short way round midnight; null when there is none. It can be negative (an early train), as today.
      statusLabel: cancelled; else deactivated (BR5.5); else delayed when delayMinutes is not null; else on time. problem is true for
      cancelled, deactivated and delayed. A pass has no public time and so adds nothing.
    violation: Not applicable.
    source: FR6.2; AC1.2.6; AC5.1.3 (case early-forecast-null-time)

  - id: BR5.7
    statement: A database written before this release is read without error and shows scheduled values only.
    category: constraint
    applies_to: The reader
    trigger: A read of a database that lacks the run-date columns.
    logic: >
      The reader checks which columns exist and, when a run-date column is absent, treats every live value as having no run date: rows show
      scheduled times, no deactivation, no tags; `/service` with no run date still shows what is stored. It is not a 503 and the reader writes nothing.
    violation: Not applicable.
    source: KDD-008 Data rule 3; NFR4; NFR5

  - id: BR5.8
    statement: The run-date columns exist in every newly loaded database, and the writer adds them to an older one when it opens it.
    category: constraint
    applies_to: The CIF loader's schema, the overlay writer
    trigger: A daily load; the writer starts.
    logic: >
      A new load creates one run-date column on stored calls and one on recorded updates, with every live value empty (a new generation
      starts clean). The overlay writer, on open, adds a missing column in the same way it adds its other live columns today.
    violation: Not applicable.
    source: KDD-008 Data rule 3 ("storage")

  # ---------------------------------------------------------------- Group 6: legacy mode
  - id: BR6.1
    statement: Legacy mode selects by today's London calendar date and returns one row per service.
    category: policy
    applies_to: LegacyBoardAnswer
    trigger: A request with none of mode, after, before, limit.
    logic: >
      Read the day records of calendarDate only. A service gives one row, for its first public call at the station (BR1.7). `toCrs` keeps its
      old meaning: the first public call at the station has a public call at toCrs later in stop order. Cancelled rows are those of BR4.14.
      An unknown crs gives an empty 200 (no known-station check). serviceDate equals calendarDate.
    violation: Not applicable.
    source: AC5.2.2; ADR-018; FR6.1

  - id: BR6.2
    statement: Legacy rows are ordered by board time in minutes, as today, with a fixed tie-break.
    category: constraint
    applies_to: LegacyBoardAnswer.trains
    trigger: Legacy mode.
    logic: >
      Order by the minutes of boardTime (a row with none last), then serviceGuid else trainUid. Clock digits are compared as minutes, not as text.
      The tie-break only makes the order repeatable; the rows are the same as before.
    violation: Not applicable.
    source: AC5.2.2; ADR-018

  - id: BR6.3
    statement: A legacy answer carries three additions and none of the paging fields.
    category: constraint
    applies_to: LegacyBoardAnswer
    trigger: Legacy mode.
    logic: >
      Added: serviceDate, cutover, and a per-row runDate (equal to calendarDate). Not present: callIndex, nextCalls, hasMoreBefore,
      hasMoreAfter, earlierCount, appliedLimit, ceilingCut. There is no ceiling and no window.
    violation: Not applicable.
    source: AC5.2.2; AC5.1.3; KDD-008 C2

  - id: BR6.4
    statement: Apart from three named changes, a request with no new parameters returns exactly today's answer.
    category: policy
    applies_to: LegacyBoardAnswer
    trigger: Legacy mode.
    logic: >
      The three changes are: a service whose only call here is not a public call is dropped (FR6.1); serviceDate, cutover and runDate are added;
      live values recorded for another run date no longer show (BR5.4). Every other field name, value and the null service identity of a
      cancelled row are unchanged. The existing tests that assert operational stops are amended, and one characterisation test over a fixed
      database compares the old and new answers field by field.
    violation: Not applicable.
    source: AC5.2.2; AC5.1.3; NFR4; D20

  # ---------------------------------------------------------------- Group 7: /service
  - id: BR7.1
    statement: `/service` takes a required `guid` and an optional `runDate` of six digits; a bad one is 400.
    category: validation
    applies_to: `/service` request
    trigger: A `/service` request.
    logic: >
      IF guid is missing or empty THEN 400 {error}. IF runDate is present and is not exactly six digits THEN 400 {error}.
      Both checks run before the 503 check and before any query. An unknown guid is 404 {error}. An unreadable timetable is 503 {reason}.
    violation: 400, 404 or 503.
    source: KDD-008 C3; FR6.6

  - id: BR7.2
    statement: `/service` with a run date shows live values, tags, deactivation and updates only when recorded for that date.
    category: constraint
    applies_to: ServiceDetail
    trigger: `/service` with `runDate`.
    logic: >
      Apply BR5.4 and BR5.5 with the given run date: stops show scheduled times and no live values unless recorded for it; the `updates` list holds
      only the updates recorded for it; eventTags are those of BR5.3; statusLabel, problem and delayMinutes are BR5.6 over the date-checked values.
    violation: Not applicable.
    source: KDD-008 C3 (cases two-run-dates-one-answer, update-for-next-run-date, deactivated-one-run-date)

  - id: BR7.3
    statement: `/service` without a run date behaves as it does today, except that stops are public calls only.
    category: policy
    applies_to: ServiceDetail
    trigger: `/service` without `runDate`.
    logic: >
      No date filter: the stored live values show whatever their run date, every update is listed, the tags are those of all the service's
      updates, and the schedule's status decides "deactivated". Existing callers (web detail, Android journey options, explore detail) see no change from the date rule.
    violation: Not applicable.
    source: KDD-008 C3 (case service-no-run-date); NFR4

  - id: BR7.4
    statement: `stops` lists public calls only, and the reached, next and scheduled stations are worked out from them.
    category: constraint
    applies_to: ServiceDetail
    trigger: Every `/service` answer.
    logic: >
      A pass is left out of stops whether it is stored as a pass or as the raw 0000/0000 of an older database (BR1.5). reachedCrs, nextCrs and
      scheduledTime are worked out from the public calls only. trainLength is the run's train length over the stops shown.
    violation: Not applicable.
    source: AC5.1.1; FR6.1; KDD-008 C3 (case service-leaves-pass-through-out)

  # ---------------------------------------------------------------- Group 8: agreement with the shared contract
  - id: BR8.1
    statement: Every server-scope case and golden response of the shared fixture is asserted against the real server code.
    category: policy
    applies_to: The server test suite
    trigger: The test run.
    logic: >
      One driver reads the fixture folder with the fixture loader (U1), builds a synthetic timetable database from each case's services, applies
      the case's `now`, `cutover`, `stations` and `simulate`, runs every request through the route, and compares status and body field for field
      (the wording of `error` excluded). A golden response is compared with the route's output for its request. U2 changes a golden response
      in the same change that changes C1 to C3.
    violation: A difference fails the test.
    source: AC5.1.2; AC5.9.3; FR7.2

  - id: BR8.2
    statement: Changes to C1 to C3 are additive only.
    category: policy
    applies_to: C1, C2, C3
    trigger: Any change to a wire answer.
    logic: >
      Fields are added, never renamed, removed or retyped. A decoder treats a missing field as its default. A breaking change needs a new opt-in
      parameter or route and the owner's approval (KDD-008).
    violation: Not applicable.
    source: NFR4; AC5.1.2; AC5.1.3
```

## Rules summary

| Group | Rules | One line |
|---|---|---|
| 1 Public calls | BR1.1 to BR1.7 | `0000` is "no time" on intermediate stops (Rule A and B), an origin or destination keeps it; the loader and the read both apply it; passes stay stored; only public calls reach the board. |
| 2 The request | BR2.1 to BR2.10 | Mode choice; each parameter's 400; the fixed order (validate, then 503, then known station); read-only, GET only; the failure bodies. |
| 3 The service day | BR3.1 to BR3.8 | Cutover setting; service date; key; window ends; physical time; selection into a day over three run dates; unique identity; clock-change inexactness. |
| 4 Rows | BR4.1 to BR4.15 | Time kind; delay at the call; effective key; filter order; call index; strict mode; calling-order filter; window; order; limit and ceiling; paging counts; calling hint; query shape; cancelled rows; reached, next and board time. |
| 5 Live values per run date | BR5.1 to BR5.8 | Run date of an update; replace not merge; per-date tags and deactivation; date-checked display; status derivation; old databases; schema. |
| 6 Legacy mode | BR6.1 to BR6.4 | Today's date, one row per service, three additions, otherwise unchanged. |
| 7 `/service` | BR7.1 to BR7.4 | Optional `runDate`; no date filter without it; public stops only. |
| 8 Contract agreement | BR8.1 to BR8.2 | The fixture is asserted by the server; changes are additive. |

## Decisions taken in this design

| ID | Decision | Why | Reversible by |
|---|---|---|---|
| D-U2-1 | `/pair` is not changed: it still matches by stored station code over all stops, so a train that only passes the second station is matched by `/pair` but not by the board's `toCrs`. | AC5.8.3 and C3 say `/pair` is unchanged; changing it is a separate feature. | A later release, with its own story. |
| D-U2-2 | The board reads three run dates (S-1, S, S+1), not two (ADR-017 names S and S+1). | A train that starts the evening before and calls after the cutover belongs to S; the third date costs nothing and changes no fixture case. | Dropping S-1 in Code Generation if the reviewer prefers the ADR as written. |
| D-U2-3 | The first query returns the scheduled times of all stops of the schedules that call at the station, not only this station's calls; live values and tags are read for the returned rows only. | The physical time of a call needs the earlier stops (ADR-017). | Not needed. |
| D-U2-4 | A cancelled day record with no schedule is never a row, in any mode. | It has no calling points to match; today's board omits it too. | A later release that keeps the base schedule for a cancelled date. |
| D-U2-5 | Run-date columns are `live_run_date` on stored calls and `update_run_date` on recorded updates, both `YYMMDD`. | One token everywhere, equal to `calendar_date`. | Naming only, in Code Generation. |
| D-U2-6 | A blank public time column still falls back to the working time; a raw `0000` does not. | The real feed never leaves the column blank, so the fallback changes nothing there and the change stays minimal. | Removing the fallback in a later release. |
