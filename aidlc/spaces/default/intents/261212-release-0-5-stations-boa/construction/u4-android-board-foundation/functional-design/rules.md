# Business rules: U4 `u4-android-board-foundation` (Release 0.5 "Stations & boards")

The decision logic of the Android board foundation: the London clock and keys, decoding, strict modes, delay and status, display order and keys, cancelled rows, empty-state class, the raw repository, and debug timings. Wire rules stay in [KDD-008](../../../../../../../../docs/kdd/008-board-contract.md). Where a rule and an Android fixture case disagree, the owner (U4) fixes the one that is wrong under C1's change rule.

## Glossary

| Term | Meaning |
|---|---|
| Pure | A function of its arguments only: no clock read inside the projector, no I/O, no logging. |
| Edge | The HTTP client, the load gate, and the log sink. |
| Mode time | Departures: public or forecast departure. Arrivals: public or forecast arrival. |
| Delay at the call | Expected minus scheduled, short way round midnight, floored at 0. |

## Rules

```yaml
rules:
  - id: BR1.1
    statement: Every now used by the new board comes from one injected Europe/London clock.
    category: constraint
    applies_to: ServiceDayClock
    trigger: Any time test or projection.
    logic: >
      IF a caller needs now THEN ServiceDayClock.now returns the injected London zoned time.
      The JVM default zone is never read. LondonClock helpers used by existing callers stay as they are.
    violation: A test that depends on the JVM default zone fails AC5.3.4.
    source: FR2.10; AC5.3.4; NFR6

  - id: BR1.2
    statement: The cutover is the answer cutover, or 0400 when the answer or a saved copy lacks a valid cutover.
    category: policy
    applies_to: ServiceDayClock, BoardAnswer
    trigger: serviceDate, keys, and projection.
    logic: >
      IF cutover is a valid HHMM THEN use it. ELSE use 0400.
      The app has no cutover build setting (ADR-003).
    violation: Keys follow 0400 rather than failing the board.
    source: FR6.5; AC3.4.5; AC5.3.2

  - id: BR1.3
    statement: serviceDate is the London calendar date, or the day before when now is before the cutover.
    category: calculation
    applies_to: ServiceDayClock
    trigger: Opening a station, checking a saved copy later, and naming the current service day.
    logic: >
      IF now HHMM is before the cutover THEN serviceDate is yesterday's London date as YYMMDD.
      ELSE serviceDate is today's London date. At exactly the cutover the new service day starts.
    violation: Not applicable (calculation).
    source: FR2.10; AC3.4.7

  - id: BR1.4
    statement: serviceDayKey is minutes since the cutover, 0 to 1439; a time before the cutover is later than the evening.
    category: calculation
    applies_to: ServiceDayClock
    trigger: Order, upcoming, windows and the strip boundary.
    logic: >
      Parse HHMM. Key = minutes from midnight, minus cutover minutes, plus 1440 when negative.
      A string sort of HHMM is never used. Clock-change nights stay wall-clock keys (D15, AC5.3.2).
    violation: An invalid HHMM is not a key; the row cannot use that time.
    source: FR2.10; AC3.4.6; AC3.4.8; AC5.3.2

  - id: BR1.5
    statement: windowKey matches serviceDayKey, except an end value equal to the cutover is 1440.
    category: calculation
    applies_to: ServiceDayClock
    trigger: Later Units plan after and before; U4 lands the function on the C8 seam.
    logic: >
      IF end is true AND hhmm equals the cutover THEN 1440. ELSE serviceDayKey.
      after equal to the cutover is key 0.
    violation: Not applicable (calculation).
    source: FR6.3; FR2.10

  - id: BR1.6
    statement: The effective key is the scheduled key plus the delay at the call, and it can exceed 1440.
    category: calculation
    applies_to: ServiceDayClock, BoardRowModel
    trigger: Upcoming, Next 60 min later, and the strip.
    logic: >
      delay = 0 when there is no expected time, or when expected is equal or earlier.
      Otherwise delay is the short way round midnight, in minutes.
      effectiveKey = serviceDayKey(scheduled) + delay.
    violation: An early forecast does not reduce the key and does not roll the call to another day.
    source: FR2.10; AC1.2.4; AC3.1.6; KDD-008 Time rules

  - id: BR1.7
    statement: A row is upcoming when its effective key is at or after the key of now.
    category: calculation
    applies_to: BoardRowModel
    trigger: Projection against nowKey.
    logic: >
      nowKey = serviceDayKey of London now HHMM. upcoming = effectiveKey >= nowKey.
      A delayed 03:55 expected 04:05 stays upcoming at 03:58 (effective key 1445).
    violation: Not applicable (calculation).
    source: FR2.1a; AC3.1.6; AC1.4.5; AC3.4.7

  - id: BR2.1
    statement: A missing additive board field decodes to its default so an older server or saved copy still works.
    category: constraint
    applies_to: BoardAnswer, BoardTrain
    trigger: LocalTimetableApiClient decode.
    logic: >
      Missing serviceDate becomes calendarDate. Missing cutover becomes 0400.
      Missing runDate becomes the answer serviceDate. Missing callIndex becomes 0.
      Missing nextCalls becomes empty. Missing paging flags become false or 0; appliedLimit becomes 200.
      Null and absent serviceGuid are the same. Existing required fields keep today's meaning.
    violation: A body that cannot decode is BoardFailure Decode.
    source: FR6.2; AC5.3.1; NFR4

  - id: BR2.2
    statement: The new board request sends mode and may send toCrs, after, before and limit; the legacy getBoard call stays crs and optional toCrs only.
    category: policy
    applies_to: LocalTimetableApiClient, BoardRequest
    trigger: BoardRepository.board versus DepartureRepository and Explore.
    logic: >
      board(request) builds GET /board with crs and mode, plus each optional field that is present.
      getBoard(crs, toCrs) is unchanged, so Home, the worker and Explore stay on legacy mode (ADR-018).
      getService gains optional runDate; callers that omit it keep today's /service answer (C3).
    violation: A 400 becomes BadRequest.
    source: FR6.3; AC5.3.3; C6

  - id: BR2.3
    statement: The four 503 reasons map to typed failures, and the client reason list equals the shared C4 list.
    category: validation
    applies_to: BoardFailure
    trigger: HTTP response.
    logic: >
      missing, deleted, locked, older-schema map to Missing, Deleted, Locked, OlderSchema.
      400 maps to BadRequest. 401 or 403 maps to SignInRequired. Timeout maps to Timeout.
      Other transport failure maps to Network. 500 and unexpected codes map to ServerError.
      Timeouts stay 15 s connect and 30 s read. There is no retry.
    violation: The failure is returned as data; the repository does not throw across the seam.
    source: FR6.6; AC5.3.1; C6

  - id: BR3.1
    statement: Departures uses the departure time; Arrivals uses the arrival time; scheduled and expected stay separate.
    category: calculation
    applies_to: BoardTrain, BoardRowModel
    trigger: Projection.
    logic: >
      Departures scheduled = publicDep; expected = forecastDep.
      Arrivals scheduled = publicArr; expected = forecastArr.
      The pair is never collapsed. expectedHhmm is null when that forecast is absent.
    violation: A call with no scheduled time of the active mode is not a row in that mode (BR3.2).
    source: FR1.4; FR2.1a; AC1.2.2; AC3.1.2

  - id: BR3.2
    statement: Modes are strict.
    category: constraint
    applies_to: BoardProjector
    trigger: Projection of one answer for one mode.
    logic: >
      Departures keeps a call that has a scheduled or expected departure, and drops a terminating call with no departure.
      Arrivals keeps a call that has a scheduled or expected arrival, and drops an origin call with no arrival.
      The Android fixture cases strict-modes-client and strict-modes-arrivals-client are the proof.
    violation: The row is omitted from that mode only. It is not a silent drop of a blank place code.
    source: FR2.1a; AC3.1.1; AC5.3.1

  - id: BR3.3
    statement: Delay at the call is at least 1 minute later, taking a gap over 12 hours as a midnight wrap.
    category: calculation
    applies_to: BoardRowModel
    trigger: Status and delay figure.
    logic: >
      scheduled 23:58 and expected 00:03 is +5. scheduled 00:02 and expected 23:59 is not delayed.
      Equal times are not delayed. The wire delayMinutes is kept separately and is not this figure.
    violation: A negative wrap is treated as not delayed (D14).
    source: FR1.4; AC1.2.4

  - id: BR3.4
    statement: Row status is Scheduled, OnTime, Delayed, Cancelled or Deactivated.
    category: calculation
    applies_to: BoardRowModel
    trigger: Projection.
    logic: >
      IF statusLabel is cancelled OR isCancelled by cancellationLabel THEN Cancelled and isCancelled true.
      ELSE IF statusLabel is deactivated THEN Deactivated and isCancelled true.
      ELSE IF expectedHhmm is absent THEN Scheduled.
      ELSE IF delay at the call is at least 1 THEN Delayed, with delayMinutes equal to that delay.
      ELSE OnTime.
    violation: A row with no forecast never shows OnTime.
    source: FR1.7; AC1.2.2; AC1.2.6

  - id: BR3.5
    statement: A missing, empty, whitespace or suppressed platform is null in the model and an em dash in platformDisplay.
    category: constraint
    applies_to: BoardRowModel
    trigger: Projection.
    logic: >
      IF platformSuppressed OR platform is null, empty or whitespace THEN platform null and platformDisplay the em dash.
      ELSE platform is the trimmed text and platformDisplay is that text. Values such as 4, 1A and 10B stay unchanged.
    violation: The row is kept.
    source: FR1.5; AC1.2.3; NFR9

  - id: BR3.6
    statement: The calling hint is the CRS list from nextCalls, at most 3; an older answer with no nextCalls has an empty hint.
    category: constraint
    applies_to: BoardRowModel
    trigger: Projection.
    logic: Take nextCalls in wire order, keep crs, drop any beyond 3. Times stay on the answer for later UI.
    violation: An empty hint is allowed.
    source: FR6.2; ADR-004; C9

  - id: BR4.1
    statement: Display order is scheduled service-day key, then place CRS, then platform, then row key.
    category: calculation
    applies_to: BoardProjection
    trigger: After rows are built.
    logic: >
      Place CRS is destCrs in Departures and originCrs in Arrivals.
      Platform compares as text; a null platform sorts after any platform.
      Row key is the last tie-break. Catalogue names are not used here (U5 shows names).
      The Android equal-time and no-platform fixture cases are the proof. A delay does not change place.
    violation: Not applicable (order).
    source: FR1.3; AC1.2.9; D1; C9

  - id: BR4.2
    statement: The row key is serviceGuid, or trainUid when serviceGuid is absent, then colon, then callIndex.
    category: constraint
    applies_to: BoardRowModel
    trigger: Projection.
    logic: >
      Key = (serviceGuid if present else trainUid) + ":" + callIndex.
      A loop that calls twice yields two keys. The AC1.2.9 fallback scheduledTime|destinationCrs|originCrs|n is not used,
      because C9 and C4 fix the key once trainUid and callIndex are on the wire.
    violation: A row with neither identity still keys on trainUid, which C1 requires.
    source: FR1.3; AC1.2.9; C9; C4

  - id: BR4.3
    statement: Cancelled and deactivated rows are kept, including when their time is past.
    category: constraint
    applies_to: BoardProjector
    trigger: Projection.
    logic: >
      The projector never drops a cancelled or deactivated row. A past cancelled row has upcoming false and section earlier.
      An upcoming cancelled row stays in upcoming. The past-cancelled-row-client case is the proof.
    violation: Dropping such a row fails AC1.2.7.
    source: FR1.6; AC1.2.6; AC1.2.7; AC3.4.1

  - id: BR4.4
    statement: The new path does not silently drop a row for a blank place code or a missing sort time.
    category: constraint
    applies_to: BoardProjector, BoardRepository
    trigger: Projection and the raw-board call.
    logic: >
      BoardRepository returns the decoded answer with no row filter.
      BoardProjector omits a row only by strict mode (BR3.2) or when the mode scheduled time is absent.
      A blank destCrs or originCrs is kept, with the code as given after trim.
      StationVBoard and StationBoardProjector stay unchanged; AC5.3.3 pins Home and the worker with a characterisation test.
    violation: A silent drop on the new path fails AC5.3.3.
    source: AC5.3.3; ADR-005

  - id: BR4.5
    statement: Projection partitions rows into upcoming and earlier by the upcoming test, and leaves both lists in display order.
    category: calculation
    applies_to: BoardProjection
    trigger: Projection.
    logic: >
      section is upcoming when BR1.7 holds, else earlier.
      rows is the full display-ordered list, matching the Android fixture.
      The projector does not apply after, before or limit; those are request fields planned by later Units.
    violation: Not applicable.
    source: AC1.2.7; AC3.4.7; AC5.3.1

  - id: BR5.1
    statement: The empty-state class is NoData, NoMatch, NoMoreToday, or none.
    category: calculation
    applies_to: BoardProjection
    trigger: After partition.
    logic: >
      IF upcomingRows is not empty THEN emptyState is null.
      ELSE IF trains is empty AND the answer has a toCrs THEN NoMatch.
      ELSE IF trains is empty THEN NoData.
      ELSE NoMoreToday.
      A row at exactly now counts as upcoming. A cancelled upcoming row counts as a row.
      otherModeHasUpcoming is true when projecting the same answer for the other mode would yield an upcoming row.
      Message text, the other-mode mention, and filter-specific no-match copy are U5 and U7.
    violation: A failure or not-ready result never produces an empty-state class; those are BoardFailure values.
    source: FR3.7; AC1.4.4; AC1.4.5; AC5.3.1

  - id: BR6.1
    statement: BoardRepository returns the raw board and calling points, uses the load gate, and does not cache.
    category: policy
    applies_to: BoardRepository
    trigger: board and callingPoints.
    logic: >
      ensureReady, then the client call, then BoardResult or CallingPointsResult.
      No JSON file cache (that is U6). Home and the worker keep DepartureRepository.
    violation: A failed load gate is a typed failure, not a blank success.
    source: AC5.3.3; C6; ADR-007

  - id: BR6.2
    statement: A cancelled row never produces a callingPoints call; a live row sends the row runDate.
    category: constraint
    applies_to: BoardRepository
    trigger: Expand row, later Units.
    logic: >
      IF serviceGuid is absent THEN the caller does not ask. ELSE callingPoints(serviceGuid, runDate) sends C3 runDate.
      404 maps to NotFound.
    violation: The repository refuses a blank guid as BadRequest without a network call.
    source: C6; C3; FR6.2

  - id: BR7.1
    statement: Debug timing lines match the allow-list and carry no location.
    category: constraint
    applies_to: BoardTimingRecorder
    trigger: A recorded measurement in a debug build.
    logic: >
      Lines follow BoardTiming: name ms=N and optional kind=warm|cold and crs=XXX.
      tap_to_first_board, board_request and poll_to_refresh are the names.
      Every line matches the allow-list. Latitude and longitude never appear.
    violation: A line that fails the allow-list is not written.
    source: FR10.1; FR10.3; AC5.6.1; AC5.6.3; NFR1; NFR8

  - id: BR7.2
    statement: With the recorder disabled there are zero sink calls and no timing text; with it enabled the last load time is available.
    category: policy
    applies_to: BoardTimingRecorder
    trigger: Release versus debug.
    logic: >
      Disabled: record and median still compute if asked, but the sink is never called.
      Enabled: each measurement writes one line; lastLoadMs is kept for the refresh line U5 paints.
    violation: A release build that logs timings fails AC5.6.2.
    source: FR10.2; FR10.3; AC5.6.2

  - id: BR7.3
    statement: median of an even count is the lower middle value; odd and single values are the usual middle.
    category: calculation
    applies_to: BoardTimingRecorder
    trigger: NFR1 evidence later.
    logic: Sort ascending. Odd: middle. Even: the lower of the two central values. One value: that value. Empty is not defined and is not called.
    violation: Not applicable.
    source: AC5.6.4; NFR1

  - id: BR8.1
    statement: Domain tests assert every fixture case whose scope names android, and the explore cases against StationVBoard with no change to that projector.
    category: policy
    applies_to: BoardProjector, ServiceDayClock, StationVBoard
    trigger: :domain tests.
    logic: >
      Compare projected keys, scheduledHhmm, expectedHhmm, effectiveKey, cancelled, upcoming and section
      with expected.android. Explore cases keep StationVBoard behaviour. Clock-change cases keep the D15 note.
    violation: A skipped android case must say why; U4 skips none of the current android client cases.
    source: AC5.3.1; AC5.3.2; AC5.9.3; NFR6
```

## Rules summary

| Group | Rules | One line |
|---|---|---|
| 1 Clock and keys | BR1.1 to BR1.7 | London clock, cutover from the answer, service date, key, window end, effective key, upcoming. |
| 2 Decode and failures | BR2.1 to BR2.3 | Additive defaults, new versus legacy requests, typed failures. |
| 3 Row facts | BR3.1 to BR3.6 | Mode times kept apart, strict modes, delay, status including Scheduled, platform dash, calling hint. |
| 4 Order and keeping rows | BR4.1 to BR4.5 | Display order, C9 key, cancelled kept, no silent drops, upcoming and earlier. |
| 5 Empty state | BR5.1 | NoData, NoMatch, NoMoreToday. |
| 6 Repository | BR6.1 to BR6.2 | Raw board, no cache, calling points with runDate. |
| 7 Timing | BR7.1 to BR7.3 | Allow-list, debug only, lower-middle median. |
| 8 Fixture | BR8.1 | Android and explore cases. |

## Decisions taken in this design

| ID | Decision | Why | Reversible by |
|---|---|---|---|
| D-U4-1 | Display order uses destination CRS (origin CRS in Arrivals), not the catalogue name. | The Android fixture asserts CRS order; `:domain` has no catalogue (ADR-020). U5 shows trimmed names (AC1.2.8). | A later order-by-name pass in U5 if product wants D1 names on the phone. |
| D-U4-2 | Row key is C9 `identity:callIndex`, not the AC1.2.9 fallback string. | C4 and C9 fix the key; cancelled rows have `trainUid`. | Not while C9 stands. |
| D-U4-3 | Row status is derived from the call (Scheduled when there is no expected time), not copied from wire `statusLabel`. | AC1.2.2. Wire `delayMinutes` stays on the row as `wireDelayMinutes`. | Not while AC1.2.2 stands. |
| D-U4-4 | Existing `BoardAnswer` and `BoardTrain` gain additive defaults rather than a second answer type. | Explore and Home keep compiling; C6 names one decoded answer. | Splitting types later if a consumer needs it. |
| D-U4-5 | The classifier returns a class and `otherModeHasUpcoming`; it does not own message copy. | AC1.4.5 copy is U5. | U5 Functional Design. |
