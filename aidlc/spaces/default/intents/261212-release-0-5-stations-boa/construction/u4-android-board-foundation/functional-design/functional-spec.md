# Functional specification: U4 `u4-android-board-foundation` (Release 0.5 "Stations & boards")

The behaviour of the Android board foundation: decoding the additive `/board` answer, the London service-day clock, projecting rows, classifying an empty board, the raw repository, and debug timings. `entities.md` has the data, `rules.md` has the decisions (`BRx.y`); this file has the order in which things happen. Seams C6, C8 and C9 are completed here. Wire contracts C1 to C4 stay in [KDD-008](../../../../../../../../docs/kdd/008-board-contract.md).

Stories this Unit answers for (`unit-of-work-story-map.md`, `stories.md`): US5.3 (SCRUM-29), US5.6 (SCRUM-32), and the domain parts of US1.2 (SCRUM-11), US1.4 (SCRUM-13), US3.1 (SCRUM-17) and US3.4 (SCRUM-20). Screen copy, colours, catalogue names, paging, the strip UI and the saved copy belong to U5, U6 and U7 (`unit-of-work.md`, `components.md`, `requirements.md`, `contract-summary.md`).

## Glossary

| Term | Meaning |
|---|---|
| Pure step | Works only on the values handed to it. Clock reads, HTTP and logging are edges. |
| Legacy path | `getBoard(crs, toCrs)`, `DepartureRepository`, `StationBoardProjector`, `StationVBoard`. Unchanged. |
| New path | `BoardRepository.board`, `BoardProjector`, `ServiceDayClock`. |

## Components touched

| Component (`components.md`) | Change | What it holds |
|---|---|---|
| `ServiceDayClock` (new) | pure, `:domain` | BR1.1 to BR1.7 |
| `BoardProjector` (new) | pure, `:domain` | BR3.x, BR4.x, BR5.1; answer and row models |
| `LocalTimetableApiClient` (changed) | edge, `:app` | BR2.1 to BR2.3; optional `/board` params; optional `/service` `runDate` |
| `BoardRepository` (new) | edge, `:app` | BR6.1, BR6.2 |
| `BoardTimingRecorder` (new) | pure plus sink, `:domain` | BR7.1 to BR7.3 |
| `LegacyDepartureBoard` | unchanged | Characterisation only (AC5.3.3) |
| `StationVBoard` | unchanged | Explore fixture assertion only (BR8.1) |

C6, C8 and C9 member lists after this design (added, never removed):

- `BoardRequest`, `BoardMode`, `BoardResult`, `BoardFailure`, `BoardAnswer`, `BoardTrain`, `CallingPointsResult`, `BoardRepository` as C6, with `BoardAnswer` also carrying `calendarDate`, `crs` and `toCrs`, and `BoardTrain` carrying every existing wire field plus `runDate`, `callIndex` and `nextCalls`.
- `ServiceDayClock` and `BoardTimingSink` as C8. `BoardTimingRecorder` sits beside the sink.
- `BoardRowModel` as C9, plus `platformDisplay`, `wireDelayMinutes`, `operatorName`, `isCancelled`, `section` and `mode`. `RowStatus` includes `Scheduled`. `BoardProjection` keeps `rows` and `emptyState` and adds `upcomingRows`, `earlierRows`, `otherModeHasUpcoming` and the answer paging fields. `project(answer, mode, nowKey)` stays pure; cutover and service date come from the answer (BR1.2).

## Completed seam sketches

```kotlin
// :domain. C8, members completed.
interface ServiceDayClock {
    fun now(): java.time.ZonedDateTime
    fun serviceDate(cutover: String): String
    fun serviceDayKey(hhmm: String, cutover: String): Int
    fun windowKey(hhmm: String, cutover: String, end: Boolean): Int
    fun effectiveKey(scheduledHhmm: String, expectedHhmm: String?, cutover: String): Int
    fun nowKey(cutover: String): Int
}

enum class RowStatus { Scheduled, OnTime, Delayed, Cancelled, Deactivated }
enum class EmptyState { NoData, NoMoreToday, NoMatch }

object BoardProjector {
    fun project(answer: BoardAnswer, mode: BoardMode, nowKey: Int): BoardProjection
}
```

## Workflow W1: land the timing recorder

US5.6 lands first so later Units can call it.

1. Construct `BoardTimingRecorder(enabled, sink)`.
2. A caller records `tap_to_first_board` with `kind` warm or cold, `board_request`, or `poll_to_refresh` (BR7.1).
3. IF enabled THEN write one allow-listed line and store `lastLoadMs`. ELSE zero sink calls (BR7.2).
4. `median` uses the lower middle for an even count (BR7.3).

## Workflow W2: decode a board answer

1. The legacy `getBoard(crs, toCrs)` path is unchanged (BR2.2).
2. The new call adds `mode` and any of `toCrs`, `after`, `before`, `limit`.
3. Map HTTP outcomes to `BoardFailure` (BR2.3). Check the 503 reason list against C4.
4. Decode with additive defaults (BR2.1). Explore and Home ignore the new fields.

## Workflow W3: project one answer

Pure. The caller passes `nowKey` from `ServiceDayClock` (BR1.1, BR1.7).

1. Read cutover from the answer, else `0400` (BR1.2).
2. For each train, apply strict mode (BR3.2). Drop only when the mode time is absent.
3. Take scheduled and expected times apart (BR3.1). Compute delay at the call (BR3.3) and effective key (BR1.6).
4. Set status, platform display, calling hint, operator, cancelled flag (BR3.4 to BR3.6).
5. Keep cancelled and deactivated rows (BR4.3). Do not drop a blank place code (BR4.4).
6. Build the row key (BR4.2). Sort by display order (BR4.1).
7. Mark upcoming or earlier (BR4.5). Classify the empty state (BR5.1).
8. Copy paging fields from the answer onto the projection.

The projector does not window or limit. U7's planner asks the server for a window; this Unit still projects whatever rows the answer holds, which is what the Android fixture does.

## Workflow W4: raw repository

1. `board(request)`: load gate, then W2, then `BoardResult`. No cache (BR6.1).
2. `callingPoints(serviceGuid, runDate)`: refuse a blank guid; otherwise GET `/service` with `runDate` (BR6.2). Map public stops into `CallingPointsView`.

## Workflow W5: characterisation and fixture

1. Pin Home and the worker on the old repository and projector (AC5.3.3).
2. Assert every current `android` client case listed in `apps/local-timetable/contract/board/cases/` (BR8.1).
3. Assert `explore` cases against unchanged `StationVBoard`.
4. Every time test also runs with another JVM default zone (BR1.1).

## Empty-state and failure table

| Situation | Result | Rules |
|---|---|---|
| Known station, empty trains, no toCrs | emptyState NoData | BR5.1 |
| Empty trains and toCrs set | emptyState NoMatch | BR5.1 |
| Rows exist, none upcoming | emptyState NoMoreToday; earlierRows kept | BR5.1, BR4.5 |
| Upcoming cancelled row | Counts as a row; emptyState null | BR4.3, BR5.1 |
| 503 missing/deleted/locked/older-schema | Typed BoardFailure; no emptyState | BR2.3 |
| Decode failure | Decode | BR2.1, BR2.3 |
| Blank place or missing sort time on the new path | Row kept unless strict mode drops it | BR4.4, BR3.2 |

## Derived views

### Entity-relationship diagram (derived from `entities.md`)

```mermaid
erDiagram
    SERVICE_DAY_CLOCK ||--o{ BOARD_PROJECTION : "supplies nowKey"
    BOARD_REQUEST ||--|| BOARD_RESULT : "yields"
    BOARD_RESULT ||--o| BOARD_ANSWER : "success holds"
    BOARD_ANSWER ||--o{ BOARD_TRAIN : contains
    BOARD_TRAIN ||--o| BOARD_STOP_TIMES : has
    BOARD_TRAIN ||--o{ NEXT_CALL : "calling hint"
    BOARD_ANSWER ||--|| BOARD_PROJECTION : "projects to"
    BOARD_PROJECTION ||--o{ BOARD_ROW_MODEL : lists
    BOARD_REPOSITORY ||--|| BOARD_RESULT : returns
    BOARD_REPOSITORY ||--|| CALLING_POINTS_RESULT : returns
    CALLING_POINTS_RESULT ||--o| CALLING_POINTS_VIEW : "success holds"
    BOARD_TIMING_RECORDER ||--o{ BOARD_TIMING_RECORD : writes
    BOARD_TIMING_RECORDER ||--|| BOARD_TIMING_SINK : "debug lines"
```

Text fallback: the London clock supplies nowKey to a projection. A board request yields a result that holds an answer on success. An answer contains trains, each with stop times and optional next calls. The projector turns one answer into a projection of row models. The repository returns a board result or a calling-points result. The timing recorder writes records through the timing sink.

### Rules summary (derived from `rules.md`)

| Group | Rules | Subject |
|---|---|---|
| 1 | BR1.1 to BR1.7 | London clock, cutover, service date, keys, upcoming |
| 2 | BR2.1 to BR2.3 | Decode defaults, new versus legacy request, typed failures |
| 3 | BR3.1 to BR3.6 | Mode times, strict modes, delay, status, platform, hint |
| 4 | BR4.1 to BR4.5 | Display order, row key, cancelled kept, no silent drops, sections |
| 5 | BR5.1 | Empty-state class |
| 6 | BR6.1 to BR6.2 | Raw repository and calling points |
| 7 | BR7.1 to BR7.3 | Debug timings and median |
| 8 | BR8.1 | Fixture cases |

## How the design is tested

`:domain` tests cover the clock, keys, projection, empty-state class, median and allow-list, including the Android fixture cases (BR8.1). `:app` tests cover client decode, typed failures, the new request parameters, and a characterisation of the legacy repository. Test-after, Standard strategy, no line-coverage gate (`requirements.md` NFR6, team testing posture). Code Generation writes the tests after each layer.
