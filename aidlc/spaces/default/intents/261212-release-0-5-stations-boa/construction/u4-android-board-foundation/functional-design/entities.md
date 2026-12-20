# Entities: U4 `u4-android-board-foundation` (Release 0.5 "Stations & boards")

The Android board foundation: the decoded board answer, the London service-day clock, the projected row model, the repository result types, and the debug timing record. Wire shapes stay in [KDD-008](../../../../../../../../docs/kdd/008-board-contract.md) (C1 to C4). This file names the facts the rules in `rules.md` need and completes the Kotlin seams C6, C8 and C9 from `contract-summary.md`. Existing `BoardAnswer` and `BoardTrain` in `:domain` keep every field they have today; the members below are added with defaults so Explore and Home keep decoding.

Stories this Unit answers for: US5.3, US5.6, and the domain parts of US1.2, US1.4, US3.1 and US3.4 (`unit-of-work.md`, `unit-of-work-story-map.md`).

## Glossary

| Term | Meaning |
|---|---|
| Service day, `serviceDate` | Times from the cutover on one London date to just before the next cutover, named by the start date (`YYMMDD`). |
| Cutover | `HHMM` from the board answer; `0400` only when an answer or a saved copy lacks it (ADR-003). |
| Service-day key | Minutes since the cutover for a clock time, 0 to 1439. A time before the cutover sorts after the evening. |
| Delay at the call | Expected minus scheduled at one call, the short way round midnight, never below 0. |
| Effective key | Scheduled service-day key plus the delay at the call. It can exceed 1440. |
| Upcoming | Effective key at or after the key of now. A row at exactly now is upcoming. |
| Strict mode | Departures keeps a call that has a departure time; Arrivals keeps a call that has an arrival time. |
| Row key | `"<serviceGuid or trainUid>:<callIndex>"` (C9, C4). |
| Display order | Scheduled service-day key, then destination CRS in Departures or origin CRS in Arrivals, then platform (null last), then row key. |
| Empty-state class | `NoData`, `NoMoreToday` or `NoMatch`. Message copy is U5 and U7. |
| Legacy path | Home, the refresh worker and Explore, which keep `getBoard(crs, toCrs)`, `StationBoardProjector` and `StationVBoard`. |

## Entity model

```yaml
entities:
  - name: ServiceDayClock
    description: The injected London clock and the pure service-day comparators. No device-zone read. Owned by ServiceDayClock.
    attributes:
      - { name: zone, type: zone id, required: true, default: "Europe/London", constraints: "fixed; tests pass with another JVM default zone" }
      - { name: now, type: zoned date-time, required: true, constraints: "from the injected clock only" }
    relationships:
      - "One clock serves BoardProjector, and later BoardPagePlanner, BoardSession and StationBoardViewModel."

  - name: BoardRequest
    description: One service-day board ask. The new repository always sends mode. Owned by BoardProjector as the request type in :domain (C6).
    attributes:
      - { name: crs, type: station code, required: true, constraints: "trimmed, upper case, three letters" }
      - { name: mode, type: enum, required: true, allowed: [Departures, Arrivals] }
      - { name: toCrs, type: station code, required: false, constraints: "absent when blank; not equal to crs" }
      - { name: after, type: HHMM, required: false }
      - { name: before, type: HHMM, required: false }
      - { name: limit, type: integer, required: false, constraints: "positive when present" }
    relationships:
      - "A BoardRequest yields one BoardResult."

  - name: BoardAnswer
    description: The decoded wire answer (C1, and C2 when a caller stays on the legacy path). Missing additive fields decode to the defaults below. Owned by BoardProjector; LocalTimetableApiClient produces it.
    attributes:
      - { name: calendarDate, type: YYMMDD, required: true }
      - { name: serviceDate, type: YYMMDD, required: true, default: "calendarDate when the field is missing" }
      - { name: cutover, type: HHMM, required: true, default: "0400 when the field is missing or invalid" }
      - { name: crs, type: station code, required: true }
      - { name: toCrs, type: station code, required: false }
      - { name: trains, type: list of BoardTrain, required: true }
      - { name: hasMoreBefore, type: boolean, required: true, default: false }
      - { name: hasMoreAfter, type: boolean, required: true, default: false }
      - { name: earlierCount, type: integer, required: true, default: 0 }
      - { name: appliedLimit, type: integer, required: true, default: 200 }
      - { name: ceilingCut, type: boolean, required: true, default: false }
    relationships:
      - "One BoardAnswer holds many BoardTrain rows."

  - name: BoardTrain
    description: One wire row. Existing fields stay. Owned by BoardProjector.
    attributes:
      - { name: serviceGuid, type: text, required: false, constraints: "null or absent on a cancelled row; both mean absent" }
      - { name: trainUid, type: text, required: true, default: "empty only if a legacy answer omits it" }
      - { name: runDate, type: YYMMDD, required: true, default: "the answer serviceDate when missing" }
      - { name: callIndex, type: integer, required: true, default: 0, constraints: "0 or more" }
      - { name: originCrs, type: station code, required: true }
      - { name: destCrs, type: station code, required: true }
      - { name: statusLabel, type: enum, required: true, allowed: [cancelled, deactivated, delayed, "on time"] }
      - { name: problem, type: boolean, required: true }
      - { name: delayMinutes, type: integer, required: false, constraints: "the existing per-service figure; not the delay at the call" }
      - { name: boardTime, type: HHMM, required: false }
      - { name: board, type: BoardStopTimes, required: true }
      - { name: nextCalls, type: list of NextCall, required: true, default: [], constraints: "at most 3" }
      - { name: cancellationLabel, type: text, required: false }
    relationships:
      - "BoardTrain many-to-one BoardAnswer."

  - name: NextCall
    description: One calling-hint stop from the wire. Owned by BoardProjector.
    attributes:
      - { name: crs, type: station code, required: true }
      - { name: time, type: HHMM, required: false }

  - name: BoardStopTimes
    description: Times and platform at this station. Unchanged from today's model.
    attributes:
      - { name: publicArr, type: HHMM, required: false }
      - { name: publicDep, type: HHMM, required: false }
      - { name: forecastArr, type: HHMM, required: false }
      - { name: forecastDep, type: HHMM, required: false }
      - { name: arr, type: HHMM, required: false }
      - { name: dep, type: HHMM, required: false }
      - { name: platform, type: text, required: false }
      - { name: platformSuppressed, type: boolean, required: true, default: false }
      - { name: trainLength, type: integer, required: false }

  - name: BoardRowModel
    description: One projected row for the station board and the Nearby peek. Owned by BoardProjector (C9).
    attributes:
      - { name: key, type: text, required: true, unique: true, constraints: "serviceGuid or else trainUid, colon, callIndex" }
      - { name: serviceGuid, type: text, required: false }
      - { name: trainUid, type: text, required: true }
      - { name: callIndex, type: integer, required: true }
      - { name: runDate, type: YYMMDD, required: true }
      - { name: scheduledHhmm, type: HHMM, required: true }
      - { name: expectedHhmm, type: HHMM, required: false, constraints: "kept apart from scheduled; null when there is no forecast of the mode's kind" }
      - { name: effectiveKey, type: integer, required: true, constraints: "can exceed 1440" }
      - { name: originCrs, type: station code, required: true }
      - { name: destCrs, type: station code, required: true }
      - { name: platform, type: text, required: false, constraints: "null when suppressed, empty or whitespace" }
      - { name: platformDisplay, type: text, required: true, constraints: "the platform, or an em dash when platform is null" }
      - { name: status, type: enum, required: true, allowed: [Scheduled, OnTime, Delayed, Cancelled, Deactivated] }
      - { name: delayMinutes, type: integer, required: false, constraints: "delay at the call when Delayed; otherwise null" }
      - { name: wireDelayMinutes, type: integer, required: false, constraints: "the wire delayMinutes, unchanged" }
      - { name: callingHint, type: list of station code, required: true, constraints: "CRS codes from nextCalls, at most 3" }
      - { name: operatorName, type: text, required: true, default: "West Midlands Trains" }
      - { name: isCancelled, type: boolean, required: true, constraints: "true for cancelled and for deactivated" }
      - { name: upcoming, type: boolean, required: true }
      - { name: section, type: enum, required: true, allowed: [upcoming, earlier] }
      - { name: mode, type: enum, required: true, allowed: [Departures, Arrivals] }
    entity_constraints:
      - "scheduledHhmm and expectedHhmm are never merged into one label."
      - "A cancelled or deactivated row is kept, including when its time is past."
    relationships:
      - "BoardRowModel many-to-one BoardProjection."

  - name: BoardProjection
    description: The projector output for one answer, one mode and one now key. Owned by BoardProjector. Completes the C9 BoardProjection members additively.
    attributes:
      - { name: rows, type: list of BoardRowModel, required: true, constraints: "display order; earlier and upcoming together, as the Android fixture expects" }
      - { name: upcomingRows, type: list of BoardRowModel, required: true }
      - { name: earlierRows, type: list of BoardRowModel, required: true }
      - { name: emptyState, type: enum, required: false, allowed: [NoData, NoMoreToday, NoMatch], constraints: "null when upcomingRows is not empty" }
      - { name: otherModeHasUpcoming, type: boolean, required: true, constraints: "true when the other mode would still have an upcoming row; the message that mentions it is U5" }
      - { name: serviceDate, type: YYMMDD, required: true }
      - { name: cutover, type: HHMM, required: true }
      - { name: hasMoreBefore, type: boolean, required: true }
      - { name: hasMoreAfter, type: boolean, required: true }
      - { name: earlierCount, type: integer, required: true }
      - { name: appliedLimit, type: integer, required: true }
      - { name: ceilingCut, type: boolean, required: true }
    relationships:
      - "One BoardProjection is produced from one BoardAnswer."

  - name: BoardFailure
    description: Typed board and calling-points failure (C6). Owned by BoardRepository types in :domain.
    attributes:
      - { name: kind, type: enum, required: true, allowed: [Missing, Deleted, Locked, OlderSchema, BadRequest, SignInRequired, Network, Timeout, ServerError, Decode] }

  - name: BoardResult
    description: Success with a BoardAnswer, or Failure with a BoardFailure.
    attributes:
      - { name: answer, type: BoardAnswer, required: false }
      - { name: kind, type: BoardFailure, required: false }
    entity_constraints:
      - "Exactly one of answer and kind is present."

  - name: CallingPointsView
    description: Public stops of one service for an expanded row. Owned by BoardRepository.
    attributes:
      - { name: serviceGuid, type: text, required: true }
      - { name: runDate, type: YYMMDD, required: true }
      - { name: stops, type: list, required: true, constraints: "each stop has crs, scheduled times, expected times, platform" }
    relationships:
      - "CallingPointsResult Success holds one CallingPointsView."

  - name: CallingPointsResult
    description: Success, NotFound (404), or Failure.
    attributes:
      - { name: view, type: CallingPointsView, required: false }
      - { name: notFound, type: boolean, required: true, default: false }
      - { name: kind, type: BoardFailure, required: false }

  - name: BoardTimingRecord
    description: One debug timing measurement. Owned by BoardTimingRecorder.
    attributes:
      - { name: name, type: enum, required: true, allowed: [tap_to_first_board, board_request, poll_to_refresh] }
      - { name: kind, type: enum, required: false, allowed: [warm, cold], constraints: "tap_to_first_board only; warm means a saved copy existed at the tap" }
      - { name: ms, type: integer, required: true, constraints: "0 or more; a negative duration is clamped to 0" }
      - { name: crs, type: station code, required: true }
      - { name: lastLoadMs, type: integer, required: false, constraints: "refresh line; exposed for U5, not painted here" }

  - name: BoardTimingSink
    description: Log sink in :domain. :app implements it. Debug builds only.
    attributes:
      - { name: line, type: text, required: true, constraints: "allow-list pattern; no latitude or longitude" }
```

## Entity summary

The new board reads a `BoardAnswer` that still carries today's fields and the additive C1 fields. `ServiceDayClock` turns London now and the answer cutover into keys. `BoardProjector` turns each qualifying `BoardTrain` into a `BoardRowModel` with scheduled and expected times apart, a stable key, and an upcoming or earlier section, then classifies an empty upcoming list. `BoardRepository` returns the raw answer or a typed failure and does not cache. `BoardTimingRecorder` writes allow-listed debug lines through `BoardTimingSink`. Home, the refresh worker and Explore keep their existing models and projectors.
