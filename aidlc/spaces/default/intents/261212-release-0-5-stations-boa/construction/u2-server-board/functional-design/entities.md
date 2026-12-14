# Entities: U2 `u2-server-board` (Release 0.5 "Stations & boards")

The data model of the server side of the station board: what the timetable reader holds, what the board query works with, and what the three contracts C1 (service-day `/board`), C2 (legacy `/board`) and C3 (`/service`) return. The wire shapes are fixed in [KDD-008](../../../../../../../../docs/kdd/008-board-contract.md); this file does not repeat every field, it names the entities and the facts the rules in `rules.md` need.

## Glossary

| Term | Meaning |
|---|---|
| Stored call | One calling point of a schedule, as held in the timetable database. It exists once per schedule, not once per run date. |
| Public call | A stored call with at least one real public time (BR1.1 to BR1.4). Only public calls are board rows, `nextCalls` and `/service` stops. |
| Pass | A stored call that is not a public call. It stays stored (so `/pair` is unchanged, BR1.6) but is never shown. |
| Run, run date | One run of a schedule. Its run date is the `YYMMDD` date it starts on (`calendar_date` of the day record that selected it). |
| Day record | The stored fact "this train identity runs (or is cancelled) on this date", with the schedule that wins for that date. |
| Physical time | The real date and clock time of a call: the run date, plus one day for each time the scheduled public times step backwards along the stop order (ADR-017). |
| Service day, `serviceDate` | The run of physical time from the cutover on one date to just before the cutover the next day, named by its start date. |
| Cutover | The server setting `BOARD_CUTOVER` as `HHMM`; default `0400`. |
| Service-day key | Minutes since the cutover for a clock time, 0 to 1439. |
| Delay at the call | Expected minus scheduled time at one call, the short way round midnight, never below 0 (D14). |
| Effective key | Service-day key of the scheduled time plus the delay at the call. It can be 1440 or more. |
| Board call | One public call at the requested station, in one run, with its physical time, keys and `callIndex`. One board call becomes one board row. |
| Live values | Forecast times, platform, platform-suppressed flag and train length from the live feed. They belong to one run date. |
| Live run date | The run date the live values on a stored call were recorded for. |
| Update run date | The run date a recorded live update was for (its `ssd`, else the date in its `rid`). |
| Known station | A code accepted for `crs` or `toCrs`: in the geo file, or with at least one public call in the loaded timetable. |
| Generation | The identity of one timetable load (`load_day`, `hd_sequence`, `loaded_at`). A new load is a new generation. |
| Row ceiling | The hard maximum of rows in one service-day answer: 200. |

## Entity model

```yaml
entities:
  - name: BoardRequest
    description: The parameters of one `/board` call after parsing, before the database is touched.
    attributes:
      - { name: crs, type: station code, required: true, constraints: "trimmed; upper case; three letters (service-day mode)" }
      - { name: toCrs, type: station code, required: false, constraints: "trimmed; empty means absent; not equal to crs" }
      - { name: mode, type: enum, required: false, allowed: [departures, arrivals], default: "absent = every public call" }
      - { name: after, type: HHMM, required: false, constraints: "valid clock time 0000 to 2359" }
      - { name: before, type: HHMM, required: false, constraints: "valid clock time 0000 to 2359" }
      - { name: limit, type: positive integer text, required: false, constraints: "digits only, 1 to 999999999, no leading zero" }
      - { name: modeKind, type: enum, required: true, allowed: [legacy, serviceDay], constraints: "serviceDay when any of mode, after, before, limit is present; else legacy (ADR-018)" }
    relationships:
      - "A BoardRequest yields one BoardAnswer (C1) or one LegacyBoardAnswer (C2), or one error."

  - name: ServiceDayClock
    description: The cutover and the clock at the moment of the request.
    attributes:
      - { name: cutover, type: HHMM, required: true, default: "0400", constraints: "read once at start-up; invalid falls back to 0400 with one warning" }
      - { name: calendarDate, type: YYMMDD, required: true, constraints: "London date of the request" }
      - { name: nowHhmm, type: HHMM, required: true, constraints: "London time of the request" }
      - { name: serviceDate, type: YYMMDD, required: true, constraints: "calendarDate, or the day before when nowHhmm is before the cutover" }
    relationships:
      - "One per request. Drives the selection of day records and every key."

  - name: StoredCall
    description: A calling point of a schedule as stored. One per stop of the schedule.
    attributes:
      - { name: serviceGuid, type: text, required: true, references: Schedule }
      - { name: seq, type: integer, required: true, constraints: "stop order within the schedule; unique per schedule" }
      - { name: crs, type: station code, required: false, constraints: "absent for a stop that has no passenger code" }
      - { name: publicArr, type: HHMM, required: false, constraints: "after BR1 cleaning; null when the stop has no public arrival" }
      - { name: publicDep, type: HHMM, required: false, constraints: "after BR1 cleaning" }
      - { name: forecastArr, type: HHMM, required: false, constraints: "live value; meaningful only with liveRunDate" }
      - { name: forecastDep, type: HHMM, required: false }
      - { name: platform, type: text, required: false }
      - { name: platformSuppressed, type: boolean, required: true, default: false }
      - { name: trainLength, type: integer, required: false }
      - { name: liveRunDate, type: YYMMDD, required: false, constraints: "the one run date the live values on this call were recorded for; absent on a call never updated and on a database written before this release" }
      - { name: kind, type: enum, derived: true, allowed: [origin, intermediate, destination], constraints: "first stop, last stop, otherwise intermediate (BR1.3)" }
      - { name: isPublicCall, type: boolean, derived: true, constraints: "BR1.1 to BR1.4, also applied on read (BR1.5)" }
    entity_constraints:
      - "A call holds the live values of at most one run date at a time (BR5.2)."
    relationships:
      - "StoredCall many-to-one Schedule."

  - name: Schedule
    description: A timetable schedule of one train identity, with its stops. West Midlands Railway only (`toc` LM).
    attributes:
      - { name: serviceGuid, type: text, required: true, unique: true }
      - { name: trainUid, type: text, required: true }
      - { name: originCrs, type: station code, required: true }
      - { name: destCrs, type: station code, required: true }
      - { name: status, type: text, required: true, constraints: "covers the whole schedule; the board does not read deactivation from it (BR5.5)" }
    relationships:
      - "Schedule one-to-many StoredCall (ordered by seq)."
      - "Schedule one-to-many DayRecord (through serviceGuid)."

  - name: DayRecord
    description: The fact that a train identity runs, or is cancelled, on one date, and which schedule wins for that date.
    attributes:
      - { name: trainUid, type: text, required: true }
      - { name: calendarDate, type: YYMMDD, required: true, constraints: "the run date (the date the run starts on)" }
      - { name: serviceGuid, type: text, required: false, references: Schedule, constraints: "absent when the cancellation record wins and no schedule is kept for that date" }
      - { name: cancelled, type: boolean, required: true }
    entity_constraints:
      - "Unique on (trainUid, calendarDate)."
      - "A cancelled DayRecord with no serviceGuid has no calling points reachable from it, so it cannot be matched and is never a row (BR4.14)."
    relationships:
      - "DayRecord many-to-one Schedule (optional)."

  - name: RecordedUpdate
    description: One live update the overlay writer applied (a train status, a schedule change or a deactivation).
    attributes:
      - { name: id, type: integer, required: true, unique: true }
      - { name: serviceGuid, type: text, required: true, references: Schedule }
      - { name: updateType, type: text, required: true, allowed: [TS, schedule, deactivated] }
      - { name: updateRunDate, type: YYMMDD, required: false, constraints: "the update's ssd, else the date in its rid (BR5.1); absent on a database written before this release" }
      - { name: eventTags, type: list of text, required: true, default: "[]" }
      - { name: appliedAt, type: timestamp, required: true }
    relationships:
      - "RecordedUpdate many-to-one Schedule."

  - name: PublicCallView
    description: The read model of a schedule's public calls, in stop order. Built from scheduled values only.
    attributes:
      - { name: serviceGuid, type: text, required: true }
      - { name: trainUid, type: text, required: true }
      - { name: runDate, type: YYMMDD, required: true }
      - { name: cancelled, type: boolean, required: true }
      - { name: calls, type: list of PublicStop, required: true, constraints: "public calls only, in seq order" }
    relationships:
      - "PublicCallView one-to-many PublicStop; one-to-many BoardCall (those of the requested station)."

  - name: PublicStop
    description: One public call of a PublicCallView with its scheduled times and its physical times.
    attributes:
      - { name: crs, type: station code, required: true }
      - { name: publicArr, type: HHMM, required: false }
      - { name: publicDep, type: HHMM, required: false }
      - { name: physicalArr, type: instant, required: false, constraints: "BR3.5" }
      - { name: physicalDep, type: instant, required: false, constraints: "BR3.5" }
    entity_constraints:
      - "At least one of publicArr and publicDep is present."

  - name: BoardCall
    description: One public call at the requested station in one run. The unit of selection, ordering, windowing and limiting. Becomes one row.
    attributes:
      - { name: serviceGuid, type: text, required: true }
      - { name: trainUid, type: text, required: true }
      - { name: runDate, type: YYMMDD, required: true }
      - { name: callIndex, type: integer, required: true, min: 0, constraints: "position among the service's public calls at this station, counted before any filter (BR4.5)" }
      - { name: selectionHhmm, type: HHMM, required: true, constraints: "the scheduled time of the kind the mode uses (BR4.1)" }
      - { name: scheduledKey, type: integer, required: true, min: 0, max: 1439 }
      - { name: delayAtCall, type: integer, required: true, min: 0 }
      - { name: effectiveKey, type: integer, required: true, min: 0, constraints: "scheduledKey + delayAtCall" }
      - { name: cancelled, type: boolean, required: true }
    entity_constraints:
      - "Unique on (serviceGuid or trainUid, callIndex) within one answer (BR3.7)."
    relationships:
      - "BoardCall many-to-one PublicCallView; one-to-one BoardRow once returned."

  - name: LiveOverlay
    description: The live values, deactivation and event tags that apply to one BoardCall, after the run-date check.
    attributes:
      - { name: applies, type: boolean, required: true, constraints: "true only when the stored liveRunDate (or the update run date) equals the row's runDate (BR5.4)" }
      - { name: deactivated, type: boolean, required: true }
      - { name: eventTags, type: list of text, required: true }
      - { name: delayMinutes, type: integer, required: false, constraints: "the service's largest lateness over its date-checked calls, as today (BR5.6)" }
      - { name: statusLabel, type: enum, required: true, allowed: [cancelled, deactivated, delayed, on time] }
      - { name: problem, type: boolean, required: true }

  - name: BoardRow
    description: One element of `trains` in C1 and C2. See KDD-008 for every field.
    attributes:
      - { name: serviceGuid, type: text, required: true, constraints: "a present key; null on a cancelled row" }
      - { name: trainUid, type: text, required: true }
      - { name: runDate, type: YYMMDD, required: true }
      - { name: callIndex, type: integer, required: false, constraints: "service-day mode only" }
      - { name: board, type: BoardStopTimes, required: true }
      - { name: nextCalls, type: list of NextCall, required: false, max: 3, constraints: "service-day mode only" }
    relationships:
      - "BoardRow one-to-one BoardCall."

  - name: NextCall
    description: A calling hint entry.
    attributes:
      - { name: crs, type: station code, required: true }
      - { name: time, type: HHMM, required: false, constraints: "public arrival, else public departure" }

  - name: BoardAnswer
    description: The C1 body, and with fewer fields the C2 body (LegacyBoardAnswer).
    attributes:
      - { name: calendarDate, type: YYMMDD, required: true }
      - { name: serviceDate, type: YYMMDD, required: true, constraints: "equals calendarDate in legacy mode" }
      - { name: cutover, type: HHMM, required: true }
      - { name: crs, type: station code, required: true }
      - { name: toCrs, type: station code, required: false, constraints: "echoed only when requested" }
      - { name: hasMoreBefore, type: boolean, required: true }
      - { name: hasMoreAfter, type: boolean, required: true }
      - { name: earlierCount, type: integer, required: true, min: 0 }
      - { name: appliedLimit, type: integer, required: true, min: 1, max: 200 }
      - { name: ceilingCut, type: boolean, required: true }
      - { name: trains, type: list of BoardRow, required: true, max: 200 }
    entity_constraints:
      - "The four paging fields and appliedLimit and ceilingCut exist in service-day mode only."

  - name: ServiceDetail
    description: The C3 body for one schedule, optionally for one run date.
    attributes:
      - { name: serviceGuid, type: text, required: true }
      - { name: stops, type: list of detail stop, required: true, constraints: "public calls only (BR7.4)" }
      - { name: updates, type: list of update summary, required: true, constraints: "only updates for the requested run date when one is given (BR7.2)" }
      - { name: eventTags, type: list of text, required: true }
    relationships:
      - "ServiceDetail built from Schedule, StoredCall and RecordedUpdate."

  - name: KnownStationSet
    description: The codes accepted for `crs` and `toCrs`.
    attributes:
      - { name: geoCodes, type: set of station code, required: true, constraints: "read once from the geo file at start-up" }
      - { name: timetableCodes, type: set of station code, required: true, constraints: "codes with at least one public call; read once per generation" }
      - { name: generation, type: text, required: true }
    entity_constraints:
      - "known = geoCodes union timetableCodes. When the timetable cannot be read, only geoCodes can be decided (BR2.8)."

  - name: ErrorBody
    description: The three failure bodies.
    attributes:
      - { name: error, type: text, required: false, constraints: "400, 404, 500; wording not part of the contract" }
      - { name: reason, type: enum, required: false, allowed: [missing, deleted, locked, older-schema], constraints: "503; from the shared list" }
```

## Summary

The server holds one **schedule** per train identity and many **day records** that say on which run dates it runs. Each schedule has **stored calls**; a stored call is either a **public call** or a **pass**. Live values sit on the stored call and belong to **one run date at a time**; recorded updates (and so event tags and deactivations) carry an **update run date**. A board request is parsed into a **BoardRequest**, placed on the **service day** by the **ServiceDayClock**, and turned into **BoardCalls**: one per public call at the station, with physical time, keys and `callIndex` worked out from the scheduled times of the whole schedule. Only the calls the answer returns get their live values, checked against the row's run date, to become **BoardRows**.

The same data, read without a service day, gives the legacy answer; read for one schedule it gives the `/service` answer.

## Relationship diagram

The derived Mermaid view is in `functional-spec.md`.
