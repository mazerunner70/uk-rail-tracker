# Domain Design: Components

Release 0.5 "Stations & boards". The logical building blocks for the board work, across the server, the web screen, the Android `:domain` and `:app` modules, the shared contract and the delivery tooling. Inputs: `requirements.md` (FR1 to FR10, NFR1 to NFR10), `stories.md` (27 stories, decisions D1 to D22), the code knowledge base (`architecture.md`, `component-inventory.md`) and `team-practices.md`. The decisions behind the shape are in `decisions.md`.

## Glossary

| Term | Meaning |
|---|---|
| Service day | The run of times from the cutover to just before the next cutover. A train at 00:10 belongs to the evening's service day. Terms follow KDD-002. |
| Cutover | The clock time (default 04:00, set on the server only) at which one service day ends and the next begins. |
| `serviceDayKey` | The one pure comparator: minutes since the cutover for a clock time. Used for sorting, upcoming, windows and the strip. |
| Effective time | A row's expected time if known, else its scheduled time, never earlier than scheduled. Used for paging and upcoming (D14). Rows display in scheduled order (D1). |
| Strict mode | Departures lists only services that depart here; Arrivals lists only services that arrive here. |
| Board window | The time range of one `/board` request (`after` inclusive, `before` exclusive). Not the chart window of KDD-002 (a slice of the spine). |
| Mode, chip, filter | Mode is Departures or Arrivals. A chip is one control in the chip row; the filter is what the active chip applies (`All`, `Toward ★`, `Next 60 min`, `Calling at…`). |
| Navigation route | An app screen address such as `station/{crs}`. Not a KDD-002 Route (a Segment); the live-track screen is the live-track context. |
| Call | One public stop of a service at a station. A loop service can have two calls at one station, told apart by `callIndex`. |
| Physical time | The real date and time of a call: the schedule date plus the rollover of any stop whose time is earlier than the one before it. |
| `earlierCount` | Rows earlier than the board window, for the "Earlier · N trains" label. |
| `:domain`, `:app` | The two Android Gradle modules. `:app` depends on `:domain`, never the reverse. |
| Board answer | The raw `/board` response. The board model is what the app builds from it. |
| Saved copy | The on-device board cache entry for a station. |
| Pill | The short freshness label: Live, Cached or Stale with an age. |
| Strip | The collapsed "Earlier" rows above the upcoming rows. |
| `[new]` / `[changed]` / `[unchanged]` | Marks in each component summary: code written this release, code modified, or existing code listed only because new work depends on it. |

## Component Catalogue

The block below is the source of truth. 34 components: 18 new, 9 changed, 7 unchanged but depended on. Databases, the filesystem, DataStore, location and CI are external dependencies, not components.

```yaml
components:
  - name: TimetableHttpApi
    summary: "[changed] HTTP surface: GET /board, GET /service, existing routes; parameter checks and error mapping."
    behaviour: >
      Parses and validates the new /board parameters (crs, toCrs, mode, after, before, limit) before any database access. Every invalid value is 400 with {error}; a failed database open is 503 with {reason} from the one shared reason list (missing, deleted, locked, older-schema). Parameter validation runs before the 503 check. A request with none of the new parameters is legacy mode: it keeps today's field names, plain London calendar date, minute ordering and a null service identity for cancelled rows. The one deliberate change on that path is FR6.1 (stops that are not public calls are dropped), recorded in the contract. Any new parameter selects service-day mode (ADR-017). No new non-GET route is added; the existing POST routes (/load, /pair) are untouched.
    responsibilities:
      - "Route and validate /board and /service requests"
      - "Map failures to the 400 {error} and 503 {reason} bodies"
      - "Add no new non-GET route"
    depends_on:
      - component: BoardQueryService
        interaction: "Build the board answer for a validated request"
        style: sync
      - component: ServiceDetailQuery
        interaction: "Build the calling points for one service"
        style: sync
    dependents:
      - component: WebScreen
        interaction: "GET /board and /service"
      - component: LocalTimetableApiClient
        interaction: "GET /board and /service over HTTP"
    entities:
      - name: ApiError
        identifier: "status+body"
        attributes: [status, error, reason]
  - name: BoardQueryService
    summary: "[changed] Builds the board answer: public calls only, service-day selection, mode, calling-order filter, window, limit, hint, paging flags."
    behaviour: >
      Legacy mode (no new parameter): today's selection by London calendar date and today's order, with non-public stops dropped (FR6.1). Service-day mode (any of mode, after, before, limit): selects calls by service day, not by calendar_date alone (ADR-017). It reads calendar_date rows for serviceDate and serviceDate plus one day, gives every call a physical date and time (a stop whose time is earlier than the previous stop's time in the service rolls over to the next day), and keeps the calls inside [serviceDate cutover, next day cutover). Then, in this order: public calls only; strict mode (Departures keeps calls that depart here, Arrivals keeps calls that arrive here); the second-station calling-order filter, which has its own public-call matcher and is separate from the matcher /pair uses; the window (after inclusive, before exclusive, on the effective time; before equal to the cutover means end of day); the limit. One row is returned per qualifying public call, so a loop that calls here twice gives two rows, told apart by an additive callIndex. A cancelled service has a null identity and is matched by the same rule when its calling points exist, otherwise left out of filtered results. Adds, all additive: serviceDate, cutover, nextCalls (next 3 public calls after this station in Departures, last 3 before it in Arrivals), hasMoreBefore, hasMoreAfter and earlierCount (rows of this mode and filter earlier than the window start, for the Earlier N trains label). calendarDate keeps its old meaning (London date of the request). Rows are chosen by effective time and ties are broken by scheduled time, destination, platform, then identity, so a larger limit always returns a superset. A server maximum row count (a contract value, set in Contract Design) is a hard ceiling on every service-day request, including windows with no limit; a request with no limit uses it as the default, hasMoreAfter stays true when the ceiling cuts a window, and appliedLimit tells the client the ceiling was reached. Forecasts, status and event tags are stored per service_guid, so a call from the next date is shown with forecasts only on the assumption that the daily load resets them (checked in Functional Design). Only the response size is bounded by the limit: the query still reads the station's services and their calling points and event tags, memoised per request.
    responsibilities:
      - "Own the board wire shape and its additive fields"
      - "Select calls by service day, then apply mode, filter, window and limit in that order"
      - "Return serviceDate, cutover, paging flags and earlierCount with every answer"
    depends_on:
      - component: ServiceDayModule
        interaction: "Service date, physical call time, effective time and key"
        style: sync
      - component: TimetableReader
        interaction: "Read-only access to calling points and service days"
        style: sync
      - component: BoardContractFixture
        interaction: "Test time: server asserts the shared board cases"
        style: sync
    dependents:
      - component: TimetableHttpApi
        interaction: "Build the board answer for a validated request"
    entities:
      - name: BoardAnswer
        identifier: "crs+serviceDate+request"
        attributes: [calendarDate, serviceDate, cutover, crs, toCrs, trains, hasMoreBefore, hasMoreAfter, earlierCount, appliedLimit]
      - name: BoardTrainRow
        identifier: "serviceGuid or trainUid, plus callIndex"
        attributes: [serviceGuid, trainUid, callIndex, originCrs, destCrs, statusLabel, problem, delayMinutes, boardTime, stopTimes, nextCalls, eventTags, cancellationLabel]
  - name: ServiceDayModule
    summary: "[new] Service-day rules for the server: cutover setting, service date, physical call time, effective time, one ordering key."
    behaviour: >
      Reads the cutover from a server environment setting (default 04:00). An invalid value (25:00, abc, empty) falls back to 04:00 with one logged warning at start-up. serviceDate(now, cutover) names the service day: before the cutover, now belongs to the previous day. physicalTime(calendar_date, call times in stop order) gives each call a real date and time by adding a day when a stop's scheduled public time is earlier than the previous stop's; forecast times are never used for this, stops with no public time are skipped, and at one stop the previous stop's departure (else arrival) is compared with this stop's arrival (else departure). serviceDayKey(hhmm, cutover) returns minutes since the cutover, so a time before the cutover sorts after the evening; for a call inside one service day it equals the physical offset from the service day start. A before value equal to the cutover means the end of the service day (key 1440). The effective key of a row is its scheduled key plus the delay in minutes (so it can pass 1440), or the scheduled key when the train is on time or early. A call is selected by its scheduled physical time, so a train delayed across the cutover leaves the board when the service day switches (accepted, recorded in the fixture). Pure functions with an injected clock; the clock-change nights are an accepted inexactness recorded in the shared fixture.
    responsibilities:
      - "Own the cutover setting and its fallback"
      - "Own serviceDate, physicalTime and serviceDayKey"
      - "Own the effective-time rule used for paging"
    depends_on:
      - component: BoardContractFixture
        interaction: "Test time: asserts the shared ordering cases"
        style: sync
    dependents:
      - component: BoardQueryService
        interaction: "Service date, physical call time, effective time and key"
    entities:
      - name: ServiceDay
        identifier: "serviceDate"
        attributes: [serviceDate, cutover]
  - name: ServiceDetailQuery
    summary: "[unchanged] Builds the service detail answer (all stops with times) for one service identity."
    behaviour: >
      Existing behaviour, used by an expanded board row for its calling points. Returns 404 {error} for an unknown identity. Not changed this release; it only gains tests that the board contract refers to.
    responsibilities:
      - "Return stops, updates and event tags for one service"
    depends_on:
      - component: TimetableReader
        interaction: "Read-only access to calling points"
        style: sync
    dependents:
      - component: TimetableHttpApi
        interaction: "Build the calling points for one service"
    entities:
      - name: ServiceDetailAnswer
        identifier: "serviceGuid"
        attributes: [stops, updates, eventTags, reachedCrs, nextCrs, scheduledTime, delayMinutes]
  - name: TimetableReader
    summary: "[unchanged] Read-only SQLite reader for the loaded timetable; reports why a read failed."
    behaviour: >
      Opens the timetable file read-only and never creates or rewrites it. A failed open is reported as one of missing, deleted, locked or older-schema. Nothing in the server imports schedule_poc.
    responsibilities:
      - "Open the timetable read-only"
      - "Classify read failures"
    depends_on: []
    dependents:
      - component: BoardQueryService
        interaction: "Read-only access to calling points and service days"
      - component: ServiceDetailQuery
        interaction: "Read-only access to calling points"
    external_dependencies:
      - name: "Timetable SQLite file"
        kind: database
        purpose: "Loaded West Midlands Trains timetable (read-only)"
    entities: []
  - name: BoardContractFixture
    summary: "[new] One shared folder of golden responses, board cases and the 503 reason list that all three copies of the board logic assert."
    behaviour: >
      Lives in apps/local-timetable/contract/board/. Each case has now, cutover, mode, rows, expected output and a scope of server, android, web or explore; a loader rejects an unknown scope. The explore scope records the explore projector's own current behaviour (not strict by mode, plus or minus 12 hours, 4 rows) so it is pinned without being forced to match the new rules. Minimum cases: midnight order, past cancelled, equal-time tie-break, no platform, strict modes, Next 60 min at 23:50, the 03:30 service day, the clock-change days with the known divergence, the delayed-train paging case, a before value equal to the cutover, a loop that calls twice, one train matching two favourites, a delayed 03:55 train at 04:00, a window cut by the row ceiling, a delayed call at or past before, a null-time stop and an early forecast that must not create a false rollover, a next-date instance, and the date-selection cases (a train dated the next day at 01:00, a train that crosses midnight, a 03:55 train at 04:00). The Android build copies the folder in; server and web read it directly. The written contract is a KDD in docs/kdd/ (glossary first).
    responsibilities:
      - "Own the case file format and its loader"
      - "Own the golden board responses and the shared 503 reason list"
    depends_on: []
    dependents:
      - component: BoardQueryService
        interaction: "Test time: server asserts the shared board cases"
      - component: ServiceDayModule
        interaction: "Test time: asserts the shared ordering cases"
      - component: WebBoardProjection
        interaction: "Test time: asserts the shared cases for web"
      - component: ServiceDayClock
        interaction: "Test time: asserts the shared ordering cases"
      - component: BoardProjector
        interaction: "Test time: asserts the shared board cases for android"
      - component: BoardPagePlanner
        interaction: "Test time: asserts the shared window and paging cases"
      - component: ExploreBoard
        interaction: "Test time: asserts the shared cases"
    entities:
      - name: BoardFixtureCase
        identifier: "caseId"
        attributes: [now, cutover, mode, rows, expected, scope]
      - name: GoldenBoardResponse
        identifier: "fileName"
        attributes: [body, statusKind]
  - name: WebBoardProjection
    summary: "[changed] Web copy of the board projection: keeps cancelled rows, shows upcoming only."
    behaviour: >
      Keeps a future cancelled row and hides a past cancelled row, matching the app. Sends no window or limit parameter and gains no new features (D20). Asserts every shared case whose scope names web. stopTime.ts stays a byte copy of the server copy.
    responsibilities:
      - "Project the board payload for the web board pane"
    depends_on:
      - component: BoardContractFixture
        interaction: "Test time: asserts the shared cases for web"
        style: sync
    dependents:
      - component: WebScreen
        interaction: "Project rows for display"
    entities: []
  - name: WebScreen
    summary: "[unchanged] Web route screen that polls and renders the station board pane."
    behaviour: >
      Existing behaviour. Must keep building and passing its tests after the additive server changes; gains a type-check script.
    responsibilities:
      - "Poll the board and render the board pane"
    depends_on:
      - component: WebBoardProjection
        interaction: "Project rows for display"
        style: sync
      - component: TimetableHttpApi
        interaction: "GET /board and /service"
        style: sync
    dependents: []
    entities: []
  - name: ServiceDayClock
    summary: "[new] Android copy of the service-day rules on one injected London clock."
    behaviour: >
      Wraps a java.time.Clock fixed to Europe/London (no device-zone reads) and replaces the unused-by-tests londonHhmm helpers for the new code (domain/time/LondonClock.kt stays for existing callers). serviceDate(now, cutover) names the current service day and is what the saved copy is checked against. serviceDayKey(hhmm, cutover) is the same pure comparator as the server's and is the only way the board orders, decides upcoming, applies Next 60 min and finds the strip boundary. The cutover comes from the board answer (04:00 for a saved copy or an old answer that lacks it). Every time test also passes with another JVM default zone.
    responsibilities:
      - "Own the injected London clock"
      - "Own serviceDate, serviceDayKey, upcoming and the strip boundary on the effective time"
    depends_on:
      - component: BoardContractFixture
        interaction: "Test time: asserts the shared ordering cases"
        style: sync
    dependents:
      - component: BoardProjector
        interaction: "Service-day key, upcoming and window tests"
      - component: BoardPagePlanner
        interaction: "Window bounds on the service-day key"
      - component: BoardSession
        interaction: "Window and strip boundaries"
      - component: StationBoardViewModel
        interaction: "Current time for events"
    entities: []
  - name: BoardProjector
    summary: "[new] Projects the raw server answer into the board model for Station Detail and the Nearby peek."
    behaviour: >
      Input is one board answer model (already merged and de-duplicated by BoardPagePlanner). Output rows keep scheduled and expected time apart, are strict by mode, are ordered by scheduled time then destination then platform (D1), keep cancelled and deactivated rows (never dropped), carry a stable row key (the service identity, or the train identity for a cancelled service, plus callIndex, so a loop gives two keys), a platform or the dash fallback, the calling hint, and an empty-state class (no data, no more today, no match). Upcoming and Next 60 min use the effective time. Pure and re-runnable against a clock, so a saved answer can be re-projected. Home, the refresh worker and the explore board keep their own projectors.
    responsibilities:
      - "Own the board row model and its ordering and keys"
      - "Own the Android board answer model"
      - "Classify empty states"
    depends_on:
      - component: ServiceDayClock
        interaction: "Service-day key, upcoming and window tests"
        style: sync
      - component: BoardContractFixture
        interaction: "Test time: asserts the shared board cases for android"
        style: sync
    dependents:
      - component: BoardPagePlanner
        interaction: "Answer model type for merged answers"
      - component: BoardSession
        interaction: "Project the merged answer into rows"
      - component: LocalTimetableApiClient
        interaction: "Decode into the answer model type"
      - component: BoardCache
        interaction: "Encode and decode the answer model type"
      - component: NearbyFeature
        interaction: "Pick the next non-cancelled departure"
    entities:
      - name: BoardAnswerModel
        identifier: "crs+serviceDate+request"
        attributes: [serviceDate, cutover, crs, toCrs, trains, hasMoreBefore, hasMoreAfter, earlierCount, appliedLimit, formatVersion]
        references:
          - entity: BoardAnswer
            owned_by: BoardQueryService
            relationship: "each model is decoded from one wire answer"
      - name: BoardRowModel
        identifier: "rowKey"
        attributes: [rowKey, callIndex, serviceGuid, scheduledTime, expectedTime, effectiveKey, platform, status, delayMinutes, callingHint, operatorName, isCancelled, mode]
        references:
          - entity: BoardTrainRow
            owned_by: BoardQueryService
            relationship: "each row model is projected from one wire row"
      - name: BoardModel
        identifier: "crs+mode+filter"
        attributes: [rows, earlierRows, hasMoreBefore, hasMoreAfter, earlierCount, emptyState, serviceDate]
        references:
          - entity: BoardAnswer
            owned_by: BoardQueryService
            relationship: "each board model is projected from one or more wire answers"
  - name: BoardPagePlanner
    summary: "[new] Plans the board requests and assembles the answers: windows, paging, favourites fan-out, merge."
    behaviour: >
      Pure. Turns the session state and the clock into the requests to make, and turns the answers back into one answer model. Upcoming window: after is now (minute resolution), limit is 10 times the page count k; Show more raises k and re-requests, so the new answer is always a superset (stateless paging, no cursor, ties cannot split). Refresh re-asks with the same k, so at least the loaded rows come back. Next 60 min: after now, before now plus 60 minutes, or no before when that passes the cutover, no limit. Earlier strip: one request per answer needed (one for All and Calling at, one per favourite for Toward star), each with after at now minus 60 times the strip page count (not before the service day start) and before now. Toward star: one request per favourite (at most 5, not this station, D6), each with the same window and limit; the answers are merged in effective-time order and de-duplicated by row key, so the first 10 of the merge equal the first 10 of the union. At most 5 favourite requests per window, so up to 10 per refresh while the strip is open on Toward star (an amendment to AC3.6.5 flagged for the gate). Under Toward star the collapsed strip reads Earlier with no count, because earlierCount from several answers cannot be de-duplicated; the count appears once the strip is opened and its rows are merged (an amendment to AC3.4.2, flagged for the gate); with Calling at, which uses one answer, the count is shown. The answer echoes the limit it actually applied (appliedLimit); when that is below the limit requested, the ceiling cut the window, so Show more is hidden and the board says it is showing the first rows. Mode switch: asks for one page if the loaded rows do not fill the new mode (D8). Owns the empty-hour rule for the strip (the control stays while hasMoreBefore is true).
    responsibilities:
      - "Own the request windows and limits for every view"
      - "Own merge and de-duplication of answers"
      - "Own the per-refresh request cap"
    depends_on:
      - component: ServiceDayClock
        interaction: "Window bounds on the service-day key"
        style: sync
      - component: BoardProjector
        interaction: "Answer model type for merged answers"
        style: sync
      - component: BoardContractFixture
        interaction: "Test time: asserts the shared window and paging cases"
        style: sync
    dependents:
      - component: BoardSession
        interaction: "Plan requests and merge answers"
      - component: StationBoardViewModel
        interaction: "Requests for each effect"
    entities:
      - name: BoardRequest
        identifier: "crs+toCrs+mode+after+before+limit"
        attributes: [crs, toCrs, mode, after, before, limit]
      - name: BoardRequestPlan
        identifier: "crs+viewKey"
        attributes: [requests, purpose, pageCount, stripPageCount]
  - name: BoardSession
    summary: "[new] Pure reducer for the board screen state: events in, state and effects out, no clock or I/O inside."
    behaviour: >
      Holds mode, active filter (one at a time), page count, expanded rows with their calling points (loading, loaded or failed), strip state and page count, chip dismissal, loading, error and freshness. Returns the new state and a list of effects (requests from BoardPagePlanner, calling-points fetches) that the view model executes. Rules: switching to Arrivals resets Toward star or Calling at to All; switching mode keeps All and Next 60 min, collapses the strip and resets its page count (D17); a refresh replaces rows but keeps depth, expansion, strip and scroll anchor (FR2.11); a failed refresh keeps the last good board with its age; the not-ready 503 reasons never clear a good board; opening a station, or returning from Track train, starts in Departures, All, strip collapsed. Time comes in as an event value, never read inside.
    responsibilities:
      - "Own the board screen state and its transitions"
      - "Own the filter, depth, strip and expansion rules"
      - "Choose loading, error and empty states"
      - "Emit effects instead of doing I/O"
    depends_on:
      - component: BoardPagePlanner
        interaction: "Plan requests and merge answers"
        style: sync
      - component: BoardProjector
        interaction: "Project the merged answer into rows"
        style: sync
      - component: BoardFreshnessPolicy
        interaction: "Choose Live, Cached or Stale"
        style: sync
      - component: BoardDisruptionRule
        interaction: "Derive the disruption chip from upcoming rows"
        style: sync
      - component: ServiceDayClock
        interaction: "Window and strip boundaries"
        style: sync
    dependents:
      - component: StationBoardViewModel
        interaction: "Reduce loaded data and user events into state and effects"
    entities:
      - name: BoardSessionState
        identifier: "crs"
        attributes: [mode, filter, pageCount, expandedRows, callingPointsState, stripState, stripPageCount, freshness, chipDismissed, loadState, errorKind]
        references:
          - entity: BoardModel
            owned_by: BoardProjector
            relationship: "each session state holds the current board model"
  - name: BoardFreshnessPolicy
    summary: "[new] Chooses the freshness state shown in the pill."
    behaviour: >
      First rule that applies: Cached (the board came from the saved copy and no live refresh has completed), Stale (the last live refresh failed or the board is older than 90 s), else Live. Produces the age used in the short pill text. Pure.
    responsibilities:
      - "Own the Cached, Stale and Live rules and the 90 s threshold"
    depends_on: []
    dependents:
      - component: BoardSession
        interaction: "Choose Live, Cached or Stale"
    entities: []
  - name: BoardDisruptionRule
    summary: "[new] Pure disruption severity rule over the upcoming board rows, in :domain."
    behaviour: >
      Same thresholds as the existing DeriveBoardDisruption (red for any cancellation, a delay of 15 minutes or more, or at least half delayed; amber for any delay) but reads BoardRowModel rows, and reads only the upcoming rows of the active mode, never the Earlier strip, so a morning cancellation does not keep the chip red all day. The existing DeriveBoardDisruption and its DisruptionSummary stay in the :app module for Home and journey options and are not changed; the shared thresholds are covered by a test that both agree on the same rows.
    responsibilities:
      - "Own the severity thresholds for the board"
    depends_on: []
    dependents:
      - component: BoardSession
        interaction: "Derive the disruption chip from upcoming rows"
    entities:
      - name: BoardDisruption
        identifier: "crs"
        attributes: [severity, cancelledCount, maxDelayMinutes]
  - name: RowPhraseBuilder
    summary: "[new] Builds the one spoken phrase for a board row."
    behaviour: >
      One phrase per row, for example: 18:42 to Birmingham New Street, platform 4, two minutes late. Arrivals uses from and the arrival time. A cancelled service is announced as cancelled. No platform says platform not known. Status is always in words.
    responsibilities:
      - "Own the TalkBack phrase wording for rows"
    depends_on: []
    dependents:
      - component: StationBoardScreen
        interaction: "One spoken phrase per row"
    entities: []
  - name: YouAreHereRule
    summary: "[new] Decides when the You're here label is shown."
    behaviour: >
      Shown only for the single closest station when it is within 200 m and the location fix has an accuracy of 100 m or better. Otherwise never shown. Pure; location stays on the device.
    responsibilities:
      - "Own the 200 m and 100 m thresholds"
    depends_on: []
    dependents:
      - component: StationBoardViewModel
        interaction: "You're here decision"
      - component: NearbyFeature
        interaction: "You're here decision"
    entities: []
  - name: BoardTimingRecorder
    summary: "[new] Debug-only recorder for BoardTiming log lines."
    behaviour: >
      Records tap to first board (warm when a saved copy existed at the tap, else cold), board request time and poll to refreshed screen, and the last load time for the refresh line. Every line matches an allow-list pattern with no location. It writes through a log sink interface defined in :domain (the module is plain Kotlin with no android.util.Log) and implemented in :app; with the recorder disabled (release builds) there are zero sink calls and no timing text. median(values) uses the lower middle for even counts.
    responsibilities:
      - "Own the timing lines and the median"
    depends_on: []
    dependents:
      - component: StationBoardViewModel
        interaction: "Debug timings"
    entities:
      - name: TimingRecord
        identifier: "name+crs+sequence"
        attributes: [name, kind, ms, crs]
  - name: GetNearbyStations
    summary: "[unchanged] Existing use case: device location to the nearest stations."
    behaviour: >
      Existing behaviour in the :app module (package domain.usecase): reads the current location and asks the station catalogue for the nearest stations by distance. Works with no network. Gains no new behaviour; callers also read the fix accuracy. The location read can take several seconds, so callers on the board screen run it off the first-paint path.
    responsibilities:
      - "Return nearby stations with distance and the location fix"
    depends_on:
      - component: StationCatalogue
        interaction: "Nearest stations from the on-device catalogue"
        style: sync
    dependents:
      - component: StationBoardViewModel
        interaction: "Location fix for You're here"
      - component: NearbyFeature
        interaction: "Nearby stations and location fix"
    external_dependencies:
      - name: "Fused location provider"
        kind: third-party-api
        purpose: "Device location (on the device only)"
    entities: []
  - name: LocalTimetableApiClient
    summary: "[changed] HTTP client for the local timetable server."
    behaviour: >
      Gains the optional /board parameters (toCrs, mode, after, before, limit) and decodes the additive fields (serviceDate, cutover, callIndex, nextCalls, hasMoreBefore, hasMoreAfter, earlierCount); old fields decode as before, and a missing field decodes to its default so an older server or saved copy still works. The existing 503 reason mapping is kept; its reason list is checked against the shared one. Owns the wire decoding (BoardAnswerDto) that produces the board answer model.
    responsibilities:
      - "Build requests and decode answers"
      - "Keep the typed failure mapping and check its reasons against the shared list"
    depends_on:
      - component: TimetableHttpApi
        interaction: "GET /board and /service over HTTP"
        style: sync
      - component: BoardProjector
        interaction: "Decode into the answer model type"
        style: sync
    dependents:
      - component: BoardRepository
        interaction: "Send the board and service requests"
      - component: LegacyDepartureBoard
        interaction: "Existing board request"
      - component: ExploreBoard
        interaction: "Existing board and service requests"
    entities:
      - name: BoardAnswerDto
        identifier: "crs+serviceDate+request"
        attributes: [body, statusKind]
        references:
          - entity: BoardAnswer
            owned_by: BoardQueryService
            relationship: "each dto is the decoded body of one wire answer"
  - name: BoardRepository
    summary: "[new] Raw-board repository: pages, modes, filters and calling points."
    behaviour: >
      Exposes a raw-board call (the server answer, no UI shaping) with window, limit, mode and second-station parameters, and a calling-points call for an expanded row. Goes through the existing load gate and keeps the typed failure kinds. Does not cache; the cache is separate. Home and the worker keep the old departure repository. The silent drops of the old path (blank place code, missing sort time) are not reproduced here.
    responsibilities:
      - "Fetch raw board pages"
      - "Fetch calling points for one service"
    depends_on:
      - component: LocalTimetableApiClient
        interaction: "Send the board and service requests"
        style: sync
    dependents:
      - component: StationBoardViewModel
        interaction: "Live board pages and calling points"
      - component: NearbyFeature
        interaction: "One peek request"
    entities:
      - name: CallingPointsView
        identifier: "serviceGuid"
        attributes: [stops, scheduledTimes, expectedTimes, platforms]
        references:
          - entity: ServiceDetailAnswer
            owned_by: ServiceDetailQuery
            relationship: "each calling-points view is read from one service detail answer"
  - name: LegacyDepartureBoard
    summary: "[unchanged] Existing departure repository and projector used by Home, the refresh worker and journey options."
    behaviour: >
      DepartureRepositoryImpl, McaBoardMappers and StationBoardProjector stay as they are. A characterisation test pins their behaviour so the new board work cannot change them silently.
    responsibilities:
      - "Keep the Home and worker board path unchanged"
    depends_on:
      - component: LocalTimetableApiClient
        interaction: "Existing board request"
        style: sync
      - component: StationCatalogue
        interaction: "Destination names"
        style: sync
    dependents: []
    entities:
      - name: DepartureBoard
        identifier: "crs"
        attributes: [departures, fetchedAt, fromCache]
  - name: BoardCache
    summary: "[new] On-device saved copy of recent boards, outside Room."
    behaviour: >
      One small JSON file per station in the app's private files folder, written atomically (write then rename), keeping the 10 most recently opened stations (least recently used is removed). Each entry stores the decoded board answer model (re-encoded with a format version, because the client does not keep the response text), its serviceDate, cutover and fetch time, so it can be re-projected against the clock. Only the latest default-view answer is saved (Departures, All, the upcoming window, at any Show more depth); filtered and strip answers are not. The caller passes the current serviceDate; a copy is used only if it matches. A corrupt, old-format-version or other-day entry is a miss and is deleted. No location or personal data. Never touches Room or the journey log.
    responsibilities:
      - "Read, write and evict saved boards"
      - "Treat a corrupt or old entry as a miss"
    depends_on:
      - component: BoardProjector
        interaction: "Encode and decode the answer model type"
        style: sync
    dependents:
      - component: StationBoardViewModel
        interaction: "Saved copy read and write"
    external_dependencies:
      - name: "App private files folder"
        kind: other
        purpose: "One JSON file per recent station"
    entities:
      - name: BoardCacheEntry
        identifier: "crs"
        attributes: [serviceDate, cutover, fetchedAt, lastOpenedAt, answerModel, formatVersion]
        references:
          - entity: BoardAnswerModel
            owned_by: BoardProjector
            relationship: "each entry stores one encoded board answer model"
  - name: FavouritesStore
    summary: "[changed] Device-only favourite stations, now an ordered list."
    behaviour: >
      Adds an ordered key beside the old set and a new ordered accessor for Toward star. The existing favouritesFlow and getFavourites() stay alphabetical, so the commute code sees no change in order. The old set is read once when the ordered key is absent (alphabetical), then writes go to the ordered key; new pins are most recent. Toggle, remove and replace keep working, and the CommuteFavouritesAccess interface is unchanged. Nothing is sent to the server.
    responsibilities:
      - "Pin, unpin and list favourites"
      - "Provide the most-recent-first ordered list"
      - "Migrate the old set on first read"
    depends_on: []
    dependents:
      - component: StationBoardViewModel
        interaction: "Pin state and Toward star favourites"
    external_dependencies:
      - name: "Preferences DataStore"
        kind: other
        purpose: "favourites file on the device"
    entities:
      - name: FavouriteStation
        identifier: "crs"
        attributes: [crs, pinOrder]
  - name: StationCatalogue
    summary: "[changed] On-device station catalogue and its mapper."
    behaviour: >
      Entity to domain mapper trims station names, so the six names with trailing spaces display and sort correctly in Kotlin without bumping the asset version and without touching the journey log. Room SQL ordering and LIKE search still see the untrimmed names; that residual is named in AC5.5.1. The Room schema (version 2, destructive migration) is not changed this release. Any later change to the stations table must leave the journey log table alone.
    responsibilities:
      - "Serve stations by code, name and distance"
      - "Trim names in the mapper"
    depends_on: []
    dependents:
      - component: GetNearbyStations
        interaction: "Nearest stations from the on-device catalogue"
      - component: LegacyDepartureBoard
        interaction: "Destination names"
      - component: StationBoardViewModel
        interaction: "Station name, code and position"
      - component: SearchFeature
        interaction: "Search the catalogue"
    external_dependencies:
      - name: "Room database local_timetable.db"
        kind: database
        purpose: "Stations table (and the separate journey log table)"
      - name: "stations.xml asset"
        kind: other
        purpose: "Station catalogue source"
    entities:
      - name: Station
        identifier: "crs"
        attributes: [crs, name, latitude, longitude, address, accessibility]
  - name: StationBoardViewModel
    summary: "[new] Thin ViewModel for the board screen: timer, repository, cache and session."
    behaviour: >
      Opens a station: paints the saved copy first (if valid), then requests live at once. Runs the 15 s refresh (give or take 3 s) only while the screen is started, so there is no background polling. Loads calling points for an expanded row. Asks for one more page when a mode switch leaves a page unfilled (D8). Feeds events to BoardSession and executes the effects it returns (requests from BoardPagePlanner, calling-points fetches), passing the current serviceDate to BoardCache. Writes the default-view answer to the cache. Resets the session when the screen is entered again after Track train. Records timings in debug builds. Resolves the You're here header asynchronously from the device location fix, so it never delays the first board.
    responsibilities:
      - "Own the refresh timer and its lifecycle"
      - "Coordinate cache, repository and session"
      - "Expose the screen state"
    depends_on:
      - component: BoardSession
        interaction: "Reduce loaded data and user events into state and effects"
        style: sync
      - component: BoardPagePlanner
        interaction: "Requests for each effect"
        style: sync
      - component: BoardRepository
        interaction: "Live board pages and calling points"
        style: sync
      - component: BoardCache
        interaction: "Saved copy read and write"
        style: sync
      - component: FavouritesStore
        interaction: "Pin state and Toward star favourites"
        style: sync
      - component: StationCatalogue
        interaction: "Station name, code and position"
        style: sync
      - component: ServiceDayClock
        interaction: "Current time for events"
        style: sync
      - component: BoardTimingRecorder
        interaction: "Debug timings"
        style: sync
      - component: GetNearbyStations
        interaction: "Location fix for You're here"
        style: sync
      - component: YouAreHereRule
        interaction: "You're here decision"
        style: sync
    dependents:
      - component: StationBoardScreen
        interaction: "Observe state and send events"
    entities: []
  - name: BoardDesignSystem
    summary: "[new] Theme additions and reusable board composables."
    behaviour: >
      Adds the NeonOutlineStrong (4.1:1) and NeonRow tokens, the board typography styles and the shared pieces: BoardRow, FreshnessPill, ModeSwitch, ChipRow, EarlierStrip, DisruptionChip and the message panes. Delayed uses amber, cancelled uses magenta. Rows are LED-style lines, not cards. Tap targets are at least 48 dp; a unit test checks the contrast of the colour tokens (AC1.1.8). Dimmed controls use a dashed outline and muted text, never opacity.
    responsibilities:
      - "Own the new colour tokens and board text styles"
      - "Own the reusable board composables"
    depends_on: []
    dependents:
      - component: StationBoardScreen
        interaction: "Rows, pill, chips and tokens"
      - component: NearbyFeature
        interaction: "Peek styling"
      - component: BoardUiTestHarness
        interaction: "Test time: render and assert the pieces"
    entities: []
  - name: StationBoardScreen
    summary: "[changed] The reshaped Station Detail screen at station/{crs}."
    behaviour: >
      Board first: header (name, CRS, distance or You're here, pin star, overflow, refresh) with the freshness pill, mode switch, chips, optional disruption chip, then dense rows. Station information moves to a bottom sheet from the overflow menu. Tapping a row expands its calling points and a Track train action (disabled for a cancelled service) and a disabled Alert stub. Emits navigation events (Calling at picker, Track train, back); it does not navigate itself. Keeps the existing route and entry points.
    responsibilities:
      - "Lay out and render the board state"
      - "Emit user events and navigation events"
    depends_on:
      - component: StationBoardViewModel
        interaction: "Observe state and send events"
        style: sync
      - component: BoardDesignSystem
        interaction: "Rows, pill, chips and tokens"
        style: sync
      - component: RowPhraseBuilder
        interaction: "One spoken phrase per row"
        style: sync
    dependents:
      - component: AppNavigation
        interaction: "Host the board screen"
      - component: BoardUiTestHarness
        interaction: "Test time: render and assert the screen"
    entities: []
  - name: NearbyFeature
    summary: "[changed] Nearby screen and view model with You're here and the next-departure peek."
    behaviour: >
      The list still comes from the on-device catalogue and location and works with no network. The closest station shows its distance and You're here when the rule allows. Once the closest station is known, one Departures request (3 rows, upcoming only) fills a one-line peek (time, destination, platform). The peek is not polled, is cancelled when the user leaves, and is omitted on failure or no data. It never delays the list.
    responsibilities:
      - "Show nearby stations with distance and You're here"
      - "Show the closest station's next-departure peek"
    depends_on:
      - component: GetNearbyStations
        interaction: "Nearby stations and location fix"
        style: sync
      - component: YouAreHereRule
        interaction: "You're here decision"
        style: sync
      - component: BoardRepository
        interaction: "One peek request"
        style: sync
      - component: BoardProjector
        interaction: "Pick the next non-cancelled departure"
        style: sync
      - component: BoardDesignSystem
        interaction: "Peek styling"
        style: sync
    dependents:
      - component: AppNavigation
        interaction: "Host Nearby"
    entities: []
  - name: SearchFeature
    summary: "[unchanged] Search screen, reused as a station picker."
    behaviour: >
      Existing behaviour: returns a station code to its caller. The Calling at picker is one more route on the same screen.
    responsibilities:
      - "Find stations by name and code"
    depends_on:
      - component: StationCatalogue
        interaction: "Search the catalogue"
        style: sync
    dependents:
      - component: AppNavigation
        interaction: "Host Search and the pickers"
    entities: []
  - name: ExploreBoard
    summary: "[unchanged] Explore route screen and its own board projector (StationVBoard)."
    behaviour: >
      Not changed this release. The screen is in the :app module and its projector (StationVBoard) is in the :domain module; it is a port of the web projector. It is added to the shared fixture under its own explore scope, which pins its current behaviour (not strict by mode, plus or minus 12 hours, 4 rows), and it is the target of the Track train action.
    responsibilities:
      - "Keep the explore board and the live route working"
    depends_on:
      - component: LocalTimetableApiClient
        interaction: "Existing board and service requests"
        style: sync
      - component: BoardContractFixture
        interaction: "Test time: asserts the shared cases"
        style: sync
    dependents:
      - component: AppNavigation
        interaction: "Track train target"
    entities: []
  - name: AppNavigation
    summary: "[changed] Navigation graph (AppNavHost) and the picker result contract."
    behaviour: >
      Keeps station/{crs}. Adds one route for the Calling at picker that returns the chosen code through the previous back stack entry's saved state under a new key, like the other Pick routes. Track train opens the existing explore route with the service identity. Before navigating there it sets a reset flag on the station entry's saved state, and the board view model resets the session when the screen is entered again (a new visit, D17); the Calling at picker sets no flag, so the board keeps its state through a pick.
    responsibilities:
      - "Own the route table and the pending pick results"
    depends_on:
      - component: StationBoardScreen
        interaction: "Host the board screen"
        style: sync
      - component: NearbyFeature
        interaction: "Host Nearby"
        style: sync
      - component: SearchFeature
        interaction: "Host Search and the pickers"
        style: sync
      - component: ExploreBoard
        interaction: "Track train target"
        style: sync
    dependents: []
    entities:
      - name: PickResult
        identifier: "savedStateKey"
        attributes: [key, crs]
  - name: CatalogueAgreementCheck
    summary: "[new] Script and comparator that checks the three station lists agree."
    behaviour: >
      check:catalogue compares station codes, trimmed names and coordinates within 0.01 degrees across stations.xml, the web name map and the server geo file, with BUU as the one allow-listed exception. The comparator is unit-tested with synthetic lists (0.0100 passes, 0.0101 fails). The known BUU longitude error and the stations.xml source and licence are recorded in a named file.
    responsibilities:
      - "Compare the three station lists"
      - "Record the BUU known issue and the stations.xml source"
    depends_on: []
    dependents:
      - component: DeliveryGuardrails
        interaction: "Run check:catalogue when a list changes"
    external_dependencies:
      - name: "stations.xml, web name map, server geo file"
        kind: other
        purpose: "The three station lists compared"
    entities: []
  - name: DeliveryGuardrails
    summary: "[new] Type-check script, path-limited CI workflow, editorconfig and repository settings."
    behaviour: >
      A web type-check script that passes and fails on a deliberate type error; a path-limited GitHub Actions workflow for server, web, shared-fixture and catalogue paths (the Android workflow also watches the fixture folder and runs the UI tests); an .editorconfig; secret scanning and dependency alerts on (the pasted gh output is recorded). No new secrets.
    responsibilities:
      - "Run tests and type-check on a pull request"
      - "Run the catalogue check"
    depends_on:
      - component: CatalogueAgreementCheck
        interaction: "Run check:catalogue when a list changes"
        style: sync
    dependents: []
    external_dependencies:
      - name: "GitHub Actions"
        kind: third-party-api
        purpose: "Runs the path-limited workflows"
    entities: []
  - name: BoardUiTestHarness
    summary: "[new] JVM Compose UI test setup and fakes for the board screen."
    behaviour: >
      Robolectric plus the Compose test rule in app/src/test, no device or emulator. Drives the screen from a fake UI state. Covers: both lines visible at default and 1.5 times font scale, 48 dp targets, one merged element per row, names and states of the pin star, chips and strip, scroll position kept on refresh, and one announcement per Stale/Live change. Cannot prove real font rendering or a real TalkBack run; that is a stated residual.
    responsibilities:
      - "Provide the Compose test rule, fake state and accessibility assertions"
    depends_on:
      - component: StationBoardScreen
        interaction: "Test time: render and assert the screen"
        style: sync
      - component: BoardDesignSystem
        interaction: "Test time: render and assert the pieces"
        style: sync
    dependents: []
    entities: []
```

## Component Diagram

```mermaid
graph LR
  subgraph L0["Server"]
    TimetableHttpApi
    BoardQueryService
    ServiceDayModule
    ServiceDetailQuery
    TimetableReader
  end
  subgraph L1["Contract"]
    BoardContractFixture
  end
  subgraph L2["Web"]
    WebBoardProjection
    WebScreen
  end
  subgraph L3["Android :domain"]
    ServiceDayClock
    BoardProjector
    BoardPagePlanner
    BoardSession
    BoardFreshnessPolicy
    BoardDisruptionRule
    RowPhraseBuilder
    YouAreHereRule
    BoardTimingRecorder
  end
  subgraph L4["Android :app"]
    GetNearbyStations
    LocalTimetableApiClient
    BoardRepository
    LegacyDepartureBoard
    BoardCache
    FavouritesStore
    StationCatalogue
    StationBoardViewModel
    BoardDesignSystem
    StationBoardScreen
    NearbyFeature
    SearchFeature
    ExploreBoard
    AppNavigation
  end
  subgraph L5["Delivery"]
    CatalogueAgreementCheck
    DeliveryGuardrails
    BoardUiTestHarness
  end
  TimetableHttpApi -->|"Build the board answer for a validated request"| BoardQueryService
  TimetableHttpApi -->|"Build the calling points for one service"| ServiceDetailQuery
  BoardQueryService -->|"Service date, physical call time, effective time and key"| ServiceDayModule
  BoardQueryService -->|"Read-only access to calling points and service days"| TimetableReader
  BoardQueryService -->|"Test time: server asserts the shared board cases"| BoardContractFixture
  ServiceDayModule -->|"Test time: asserts the shared ordering cases"| BoardContractFixture
  ServiceDetailQuery -->|"Read-only access to calling points"| TimetableReader
  WebBoardProjection -->|"Test time: asserts the shared cases for web"| BoardContractFixture
  WebScreen -->|"Project rows for display"| WebBoardProjection
  WebScreen -->|"GET /board and /service"| TimetableHttpApi
  ServiceDayClock -->|"Test time: asserts the shared ordering cases"| BoardContractFixture
  BoardProjector -->|"Service-day key, upcoming and window tests"| ServiceDayClock
  BoardProjector -->|"Test time: asserts the shared board cases for android"| BoardContractFixture
  BoardPagePlanner -->|"Window bounds on the service-day key"| ServiceDayClock
  BoardPagePlanner -->|"Answer model type for merged answers"| BoardProjector
  BoardPagePlanner -->|"Test time: asserts the shared window and paging cases"| BoardContractFixture
  BoardSession -->|"Plan requests and merge answers"| BoardPagePlanner
  BoardSession -->|"Project the merged answer into rows"| BoardProjector
  BoardSession -->|"Choose Live, Cached or Stale"| BoardFreshnessPolicy
  BoardSession -->|"Derive the disruption chip from upcoming rows"| BoardDisruptionRule
  BoardSession -->|"Window and strip boundaries"| ServiceDayClock
  GetNearbyStations -->|"Nearest stations from the on-device catalogue"| StationCatalogue
  LocalTimetableApiClient -->|"GET /board and /service over HTTP"| TimetableHttpApi
  LocalTimetableApiClient -->|"Decode into the answer model type"| BoardProjector
  BoardRepository -->|"Send the board and service requests"| LocalTimetableApiClient
  LegacyDepartureBoard -->|"Existing board request"| LocalTimetableApiClient
  LegacyDepartureBoard -->|"Destination names"| StationCatalogue
  BoardCache -->|"Encode and decode the answer model type"| BoardProjector
  StationBoardViewModel -->|"Reduce loaded data and user events into state and effects"| BoardSession
  StationBoardViewModel -->|"Requests for each effect"| BoardPagePlanner
  StationBoardViewModel -->|"Live board pages and calling points"| BoardRepository
  StationBoardViewModel -->|"Saved copy read and write"| BoardCache
  StationBoardViewModel -->|"Pin state and Toward star favourites"| FavouritesStore
  StationBoardViewModel -->|"Station name, code and position"| StationCatalogue
  StationBoardViewModel -->|"Current time for events"| ServiceDayClock
  StationBoardViewModel -->|"Debug timings"| BoardTimingRecorder
  StationBoardViewModel -->|"Location fix for You're here"| GetNearbyStations
  StationBoardViewModel -->|"You're here decision"| YouAreHereRule
  StationBoardScreen -->|"Observe state and send events"| StationBoardViewModel
  StationBoardScreen -->|"Rows, pill, chips and tokens"| BoardDesignSystem
  StationBoardScreen -->|"One spoken phrase per row"| RowPhraseBuilder
  NearbyFeature -->|"Nearby stations and location fix"| GetNearbyStations
  NearbyFeature -->|"You're here decision"| YouAreHereRule
  NearbyFeature -->|"One peek request"| BoardRepository
  NearbyFeature -->|"Pick the next non-cancelled departure"| BoardProjector
  NearbyFeature -->|"Peek styling"| BoardDesignSystem
  SearchFeature -->|"Search the catalogue"| StationCatalogue
  ExploreBoard -->|"Existing board and service requests"| LocalTimetableApiClient
  ExploreBoard -->|"Test time: asserts the shared cases"| BoardContractFixture
  AppNavigation -->|"Host the board screen"| StationBoardScreen
  AppNavigation -->|"Host Nearby"| NearbyFeature
  AppNavigation -->|"Host Search and the pickers"| SearchFeature
  AppNavigation -->|"Track train target"| ExploreBoard
  DeliveryGuardrails -->|"Run check:catalogue when a list changes"| CatalogueAgreementCheck
  BoardUiTestHarness -->|"Test time: render and assert the screen"| StationBoardScreen
  BoardUiTestHarness -->|"Test time: render and assert the pieces"| BoardDesignSystem
```

Edges marked "Test time" are not runtime calls: they show which components assert the shared fixture. The graph has no cycle.

## Component Summary

| Component | Module | Purpose | Depends On | Dependents | Entities Owned |
|---|---|---|---|---|---|
| TimetableHttpApi | Server | [changed] HTTP surface: GET /board, GET /service, existing routes; parameter checks and error mapping. | BoardQueryService, ServiceDetailQuery | WebScreen, LocalTimetableApiClient | ApiError |
| BoardQueryService | Server | [changed] Builds the board answer: public calls only, service-day selection, mode, calling-order filter, window, limit, hint, paging flags. | ServiceDayModule, TimetableReader, BoardContractFixture | TimetableHttpApi | BoardAnswer, BoardTrainRow |
| ServiceDayModule | Server | [new] Service-day rules for the server: cutover setting, service date, physical call time, effective time, one ordering key. | BoardContractFixture | BoardQueryService | ServiceDay |
| ServiceDetailQuery | Server | [unchanged] Builds the service detail answer (all stops with times) for one service identity. | TimetableReader | TimetableHttpApi | ServiceDetailAnswer |
| TimetableReader | Server | [unchanged] Read-only SQLite reader for the loaded timetable; reports why a read failed. | none | BoardQueryService, ServiceDetailQuery | none |
| BoardContractFixture | Contract | [new] One shared folder of golden responses, board cases and the 503 reason list that all three copies of the board logic assert. | none | BoardQueryService, ServiceDayModule, WebBoardProjection, ServiceDayClock, BoardProjector, BoardPagePlanner, ExploreBoard | BoardFixtureCase, GoldenBoardResponse |
| WebBoardProjection | Web | [changed] Web copy of the board projection: keeps cancelled rows, shows upcoming only. | BoardContractFixture | WebScreen | none |
| WebScreen | Web | [unchanged] Web route screen that polls and renders the station board pane. | WebBoardProjection, TimetableHttpApi | none | none |
| ServiceDayClock | Android :domain | [new] Android copy of the service-day rules on one injected London clock. | BoardContractFixture | BoardProjector, BoardPagePlanner, BoardSession, StationBoardViewModel | none |
| BoardProjector | Android :domain | [new] Projects the raw server answer into the board model for Station Detail and the Nearby peek. | ServiceDayClock, BoardContractFixture | BoardPagePlanner, BoardSession, LocalTimetableApiClient, BoardCache, NearbyFeature | BoardAnswerModel, BoardRowModel, BoardModel |
| BoardPagePlanner | Android :domain | [new] Plans the board requests and assembles the answers: windows, paging, favourites fan-out, merge. | ServiceDayClock, BoardProjector, BoardContractFixture | BoardSession, StationBoardViewModel | BoardRequest, BoardRequestPlan |
| BoardSession | Android :domain | [new] Pure reducer for the board screen state: events in, state and effects out, no clock or I/O inside. | BoardPagePlanner, BoardProjector, BoardFreshnessPolicy, BoardDisruptionRule, ServiceDayClock | StationBoardViewModel | BoardSessionState |
| BoardFreshnessPolicy | Android :domain | [new] Chooses the freshness state shown in the pill. | none | BoardSession | none |
| BoardDisruptionRule | Android :domain | [new] Pure disruption severity rule over the upcoming board rows, in :domain. | none | BoardSession | BoardDisruption |
| RowPhraseBuilder | Android :domain | [new] Builds the one spoken phrase for a board row. | none | StationBoardScreen | none |
| YouAreHereRule | Android :domain | [new] Decides when the You're here label is shown. | none | StationBoardViewModel, NearbyFeature | none |
| BoardTimingRecorder | Android :domain | [new] Debug-only recorder for BoardTiming log lines. | none | StationBoardViewModel | TimingRecord |
| GetNearbyStations | Android :app | [unchanged] Existing use case: device location to the nearest stations. | StationCatalogue | StationBoardViewModel, NearbyFeature | none |
| LocalTimetableApiClient | Android :app | [changed] HTTP client for the local timetable server. | TimetableHttpApi, BoardProjector | BoardRepository, LegacyDepartureBoard, ExploreBoard | BoardAnswerDto |
| BoardRepository | Android :app | [new] Raw-board repository: pages, modes, filters and calling points. | LocalTimetableApiClient | StationBoardViewModel, NearbyFeature | CallingPointsView |
| LegacyDepartureBoard | Android :app | [unchanged] Existing departure repository and projector used by Home, the refresh worker and journey options. | LocalTimetableApiClient, StationCatalogue | none | DepartureBoard |
| BoardCache | Android :app | [new] On-device saved copy of recent boards, outside Room. | BoardProjector | StationBoardViewModel | BoardCacheEntry |
| FavouritesStore | Android :app | [changed] Device-only favourite stations, now an ordered list. | none | StationBoardViewModel | FavouriteStation |
| StationCatalogue | Android :app | [changed] On-device station catalogue and its mapper. | none | GetNearbyStations, LegacyDepartureBoard, StationBoardViewModel, SearchFeature | Station |
| StationBoardViewModel | Android :app | [new] Thin ViewModel for the board screen: timer, repository, cache and session. | BoardSession, BoardPagePlanner, BoardRepository, BoardCache, FavouritesStore, StationCatalogue, ServiceDayClock, BoardTimingRecorder, GetNearbyStations, YouAreHereRule | StationBoardScreen | none |
| BoardDesignSystem | Android :app | [new] Theme additions and reusable board composables. | none | StationBoardScreen, NearbyFeature, BoardUiTestHarness | none |
| StationBoardScreen | Android :app | [changed] The reshaped Station Detail screen at station/{crs}. | StationBoardViewModel, BoardDesignSystem, RowPhraseBuilder | AppNavigation, BoardUiTestHarness | none |
| NearbyFeature | Android :app | [changed] Nearby screen and view model with You're here and the next-departure peek. | GetNearbyStations, YouAreHereRule, BoardRepository, BoardProjector, BoardDesignSystem | AppNavigation | none |
| SearchFeature | Android :app | [unchanged] Search screen, reused as a station picker. | StationCatalogue | AppNavigation | none |
| ExploreBoard | Android :app | [unchanged] Explore route screen and its own board projector (StationVBoard). | LocalTimetableApiClient, BoardContractFixture | AppNavigation | none |
| AppNavigation | Android :app | [changed] Navigation graph (AppNavHost) and the picker result contract. | StationBoardScreen, NearbyFeature, SearchFeature, ExploreBoard | none | PickResult |
| CatalogueAgreementCheck | Delivery | [new] Script and comparator that checks the three station lists agree. | none | DeliveryGuardrails | none |
| DeliveryGuardrails | Delivery | [new] Type-check script, path-limited CI workflow, editorconfig and repository settings. | CatalogueAgreementCheck | none | none |
| BoardUiTestHarness | Delivery | [new] JVM Compose UI test setup and fakes for the board screen. | StationBoardScreen, BoardDesignSystem | none | none |

## Entity Ownership

Shape and ownership only. Types, constraints and cardinality belong to Functional Design.

| Entity | Owning Component | Identifier | Attributes | References |
|---|---|---|---|---|
| ApiError | TimetableHttpApi | status+body | status, error, reason | none |
| BoardAnswer | BoardQueryService | crs+serviceDate+request | calendarDate, serviceDate, cutover, crs, toCrs, trains, hasMoreBefore, hasMoreAfter, earlierCount, appliedLimit | none |
| BoardTrainRow | BoardQueryService | serviceGuid or trainUid, plus callIndex | serviceGuid, trainUid, callIndex, originCrs, destCrs, statusLabel, problem, delayMinutes, boardTime, stopTimes, nextCalls, eventTags, cancellationLabel | none |
| ServiceDay | ServiceDayModule | serviceDate | serviceDate, cutover | none |
| ServiceDetailAnswer | ServiceDetailQuery | serviceGuid | stops, updates, eventTags, reachedCrs, nextCrs, scheduledTime, delayMinutes | none |
| BoardFixtureCase | BoardContractFixture | caseId | now, cutover, mode, rows, expected, scope | none |
| GoldenBoardResponse | BoardContractFixture | fileName | body, statusKind | none |
| BoardAnswerModel | BoardProjector | crs+serviceDate+request | serviceDate, cutover, crs, toCrs, trains, hasMoreBefore, hasMoreAfter, earlierCount, appliedLimit, formatVersion | BoardAnswer (BoardQueryService) |
| BoardRowModel | BoardProjector | rowKey | rowKey, callIndex, serviceGuid, scheduledTime, expectedTime, effectiveKey, platform, status, delayMinutes, callingHint, operatorName, isCancelled, mode | BoardTrainRow (BoardQueryService) |
| BoardModel | BoardProjector | crs+mode+filter | rows, earlierRows, hasMoreBefore, hasMoreAfter, earlierCount, emptyState, serviceDate | BoardAnswer (BoardQueryService) |
| BoardRequest | BoardPagePlanner | crs+toCrs+mode+after+before+limit | crs, toCrs, mode, after, before, limit | none |
| BoardRequestPlan | BoardPagePlanner | crs+viewKey | requests, purpose, pageCount, stripPageCount | none |
| BoardSessionState | BoardSession | crs | mode, filter, pageCount, expandedRows, callingPointsState, stripState, stripPageCount, freshness, chipDismissed, loadState, errorKind | BoardModel (BoardProjector) |
| BoardDisruption | BoardDisruptionRule | crs | severity, cancelledCount, maxDelayMinutes | none |
| TimingRecord | BoardTimingRecorder | name+crs+sequence | name, kind, ms, crs | none |
| BoardAnswerDto | LocalTimetableApiClient | crs+serviceDate+request | body, statusKind | BoardAnswer (BoardQueryService) |
| CallingPointsView | BoardRepository | serviceGuid | stops, scheduledTimes, expectedTimes, platforms | ServiceDetailAnswer (ServiceDetailQuery) |
| DepartureBoard | LegacyDepartureBoard | crs | departures, fetchedAt, fromCache | none |
| BoardCacheEntry | BoardCache | crs | serviceDate, cutover, fetchedAt, lastOpenedAt, answerModel, formatVersion | BoardAnswerModel (BoardProjector) |
| FavouriteStation | FavouritesStore | crs | crs, pinOrder | none |
| Station | StationCatalogue | crs | crs, name, latitude, longitude, address, accessibility | none |
| PickResult | AppNavigation | savedStateKey | key, crs | none |

## External Dependencies

| Component | Dependency | Kind | Purpose |
|---|---|---|---|
| TimetableReader | Timetable SQLite file | database | Loaded West Midlands Trains timetable (read-only) |
| GetNearbyStations | Fused location provider | third-party-api | Device location (on the device only) |
| BoardCache | App private files folder | other | One JSON file per recent station |
| FavouritesStore | Preferences DataStore | other | favourites file on the device |
| StationCatalogue | Room database local_timetable.db | database | Stations table (and the separate journey log table) |
| StationCatalogue | stations.xml asset | other | Station catalogue source |
| CatalogueAgreementCheck | stations.xml, web name map, server geo file | other | The three station lists compared |
| DeliveryGuardrails | GitHub Actions | third-party-api | Runs the path-limited workflows |

## Rationale

| Component | Why it is a separate building block |
|---|---|
| TimetableHttpApi | The one place that validates requests and maps failures, so the 400 and 503 bodies cannot differ between routes. Changes when the contract changes. |
| BoardQueryService | Distinct concern (what rows a board holds) with the highest change rate this release. Separate from the HTTP layer so it can be tested without a server and from the service-day rules so those can be shared by fixture. |
| ServiceDayModule | Pure rules with their own tests and their own setting (the cutover). Kept out of the query so the comparator is small, shared by fixture and easy to port. |
| ServiceDetailQuery | Existing and separate lifecycle (calling points for one service). Listed because the expanded row depends on it. |
| TimetableReader | Existing read-only data access; one owner of the never-write rule (NFR5). |
| BoardContractFixture | Data and a loader, not logic. Distinct lifecycle: it is the contract all three copies are held to, so none of them may own it. |
| WebBoardProjection | Existing web copy with its own, smaller scope (D20: keep working, fix two behaviours). |
| WebScreen | Existing; listed to show the web depends on the server only through the additive contract. |
| ServiceDayClock | The Android copy of the same rules. Separate from the projector because it is also needed by the session and the view model for the strip and the clock. |
| BoardProjector | Pure projection with its own change rate (rows, modes, ordering). Separate from the session so rows can be re-projected from a saved answer without screen state. |
| BoardPagePlanner | Distinct concern: which requests a view needs and how answers combine. Kept out of the reducer so the reducer stays small, and out of the view model so the paging rules are unit-tested without Android. |
| BoardSession | Distinct concern: screen state and its transitions. A pure reducer so the many state rules are unit-testable without Android. |
| BoardFreshnessPolicy | Three small rules with a threshold that changes independently of the rest. Kept pure and separate so the pill can be tested alone. |
| BoardDisruptionRule | A pure :domain copy of the severity thresholds over board rows. The existing rule lives in :app (it cannot be called from :domain), so a new one is needed, and a test keeps the two equal. |
| RowPhraseBuilder | Accessibility wording changes on its own and is tested on its own (NFR2). |
| YouAreHereRule | Shared by Nearby and the board header; two thresholds that must not be copied. |
| BoardTimingRecorder | Debug-only concern that must be switchable off as a whole (FR10). |
| GetNearbyStations | Existing use case; listed because both Nearby and the board header read the location fix through it. |
| LocalTimetableApiClient | Existing single owner of the wire contract on Android. |
| BoardRepository | New raw-board access, separate from the legacy repository so Home and the worker are not changed (AC5.3.3). |
| LegacyDepartureBoard | Existing path kept intact and pinned by a characterisation test. |
| BoardCache | Distinct lifecycle (device storage, eviction, validity by service day) and distinct data ownership; outside Room by requirement. |
| FavouritesStore | Existing owner of favourites; one store only (FR5.1). |
| StationCatalogue | Existing owner of station data and the only place names are trimmed. |
| StationBoardViewModel | Owns the timer and I/O so that the reducer can stay pure; Android lifecycle concern. |
| BoardDesignSystem | Reusable pieces and tokens, shared by the board screen and the Nearby peek; changes with the visual design, not with the screen logic. |
| StationBoardScreen | Layout and events only. Separate from the view model so it can be driven by a fake state in UI tests. |
| NearbyFeature | Existing screen with its own change (You're here, peek). |
| SearchFeature | Existing; reused as the Calling at picker. |
| ExploreBoard | Existing; has its own projector that is deliberately not changed. |
| AppNavigation | The one place that knows route names and pick-result keys. |
| CatalogueAgreementCheck | A script with its own run trigger (a list change) and its own tests. |
| DeliveryGuardrails | Build and repository configuration with a different change rate from product code. |
| BoardUiTestHarness | Test-only code with its own dependencies (Robolectric, Compose test) that must not leak into the app. |

### Component-boundary options

**Server board code.** Option A: a `server/src/board/` folder of small modules. Option B: grow `buildBoardAnswer` in place. Option C: put the rules in the shared `stopTime.ts`. Recommendation and choice: A. The service-day rules and the query have different change rates and the comparator must be ported and tested alone. B is cheaper now but makes one 500-line function. C would couple the web copy to server changes. Reversible: yes (a move of functions).

**Android board projection.** Option A: one new `BoardProjector` for Station Detail and the Nearby peek; Home, the worker and the explore board keep their projectors. Option B: replace the explore projector as well. Option C: replace every projector. Recommendation and choice: A. It leaves three projectors, but Home and the worker are pinned by AC5.3.3 and the explore board is outside the release goal; the shared fixture covers the explore copy. Reversible: yes, a later release can migrate the explore board onto `BoardProjector` and delete the copy.

**Screen state.** Option A: pure `BoardSession` reducer plus a thin view model. Option B: grow `StationDetailViewModel`. Option C: a separate controller class. Recommendation and choice: A. The state rules (D5, D8, D17, FR2.11) are many and are tested without Android only if no I/O sits inside them. Reversible: yes.

**Saved copy.** Option A: a file per station. Option B: a Preferences DataStore entry per station. Option C: a second Room database. Recommendation and choice: A, because entries are separate and a corrupt one is deleted without touching the rest, and nothing shares the Room destructive migration. Reversible: yes (the cache is disposable).

### Alternatives Rejected

- **A startup configuration call for the cutover.** Needs a new route, a stored value and a fallback, and can go stale. The value is returned in each board answer instead (ADR-003).
- **An optional `date` parameter on `/board`.** The order never depends on the date, and the server picks the service date itself (ADR-002).
- **Merging the web and Android copies of the rules into one source.** The languages differ (TypeScript, Kotlin). The shared fixture is the guard (ADR-013).
- **Splitting `BoardDesignSystem` into separate components per composable.** They change together with the visual design and are used by two screens; separate components would add edges without separate change rates.
- **Treating tests, CI and the fixture as outside the catalogue.** They are code that this release writes and that has owners and dependents, so they are listed (`BoardContractFixture`, `DeliveryGuardrails`, `BoardUiTestHarness`, `CatalogueAgreementCheck`).

## Story Realisation

Each story has one primary component and the components that support it. `traceability.json` records the primary one.

| Story | Primary component | Supporting components |
|---|---|---|
| US1.1 | StationBoardScreen | BoardDesignSystem, AppNavigation |
| US1.2 | BoardDesignSystem | BoardProjector, BoardQueryService |
| US1.3 | RowPhraseBuilder | StationBoardScreen |
| US1.4 | BoardSession | BoardDesignSystem, BoardRepository |
| US2.1 | StationBoardViewModel | BoardFreshnessPolicy, BoardSession |
| US2.2 | BoardCache | StationBoardViewModel, BoardFreshnessPolicy |
| US2.3 | BoardDisruptionRule | BoardSession, BoardDesignSystem |
| US3.1 | BoardProjector | BoardQueryService, BoardSession |
| US3.2 | BoardSession | BoardPagePlanner, BoardDesignSystem, BoardProjector |
| US3.3 | AppNavigation | SearchFeature, BoardQueryService, BoardSession |
| US3.4 | ServiceDayClock | BoardPagePlanner, BoardSession, BoardQueryService, ServiceDayModule |
| US3.5 | FavouritesStore | StationBoardScreen |
| US3.6 | BoardPagePlanner | StationBoardViewModel, FavouritesStore, BoardQueryService |
| US3.7 | BoardRepository | ServiceDetailQuery, StationBoardScreen |
| US3.8 | BoardQueryService | BoardProjector, BoardDesignSystem |
| US4.1 | YouAreHereRule | NearbyFeature, StationBoardViewModel |
| US4.2 | NearbyFeature | BoardRepository, BoardProjector |
| US5.1 | BoardQueryService | TimetableHttpApi, BoardContractFixture |
| US5.2 | ServiceDayModule | BoardQueryService, TimetableHttpApi, BoardPagePlanner |
| US5.3 | BoardProjector | BoardRepository, ServiceDayClock, LegacyDepartureBoard |
| US5.4 | WebBoardProjection | WebScreen |
| US5.5 | StationCatalogue | CatalogueAgreementCheck |
| US5.6 | BoardTimingRecorder | StationBoardViewModel |
| US5.7 | DeliveryGuardrails | CatalogueAgreementCheck |
| US5.8 | BoardQueryService | TimetableHttpApi |
| US5.9 | BoardContractFixture | ServiceDayModule, ServiceDayClock, WebBoardProjection, ExploreBoard |
| US5.10 | BoardUiTestHarness | StationBoardScreen, BoardDesignSystem |

## Upstream Amendments Proposed for the Gate

The design departs from, or sharpens, some upstream wording. None changes what the user sees. Each is a one-line edit if you approve.

| Where | Current wording | Proposed | Reason |
|---|---|---|---|
| Requirements assumptions and stories (cutover) | Cutover "configurable at build time on Android" | The cutover is set only on the server and returned in each board answer (ADR-003) | Your Q3 answer |
| AC5.2.2, AC5.4.3, D20 | A request without new parameters returns today's answer | The same, except stops that are not public calls are dropped on every request (FR6.1); the contract records this (ADR-018) | FR6.1 and AC5.1.1 apply to all clients |
| AC5.1.3 | The service identity is an absent key for cancelled services | It stays a present key with a null value, as today; decoders treat null and absent the same | The review found today's output has `serviceGuid: null` |
| AC3.6.5, D6 | At most 5 requests per refresh | At most 5 per board window, so up to 10 per refresh while the strip is open on `Toward ★` (ADR-019) | AC3.4.9 re-requests the strip on refresh |
| FR1.2, US1.1 order | The freshness line after the chips | The pill sits in the header row, as in the approved mockups (ADR-015) | Approved mockups |
| D17, AC "returning from Track train" | A new visit | Unchanged; ADR-009 names the mechanism (a reset flag) | The back stack keeps the station screen otherwise |
| Stories carried item (Room) | Room version 3 | Room is version 2 and is not changed (ADR-014) | The code |
| AC3.4.2 | "Earlier · N trains" | N comes from an additive `earlierCount` in the answer (ADR-019) | No existing field gives it |
| AC3.4.2 under `Toward ★` | "Earlier · N trains" | "Earlier" with no count until the strip is opened (ADR-019) | A count from several answers cannot be de-duplicated |

## Open Points Carried to Later Stages

- **Delayed colour.** Amber (FR1.7), recorded with the colour tokens in `BoardDesignSystem` (ADR-015).
- **Service-day spike (D19).** Run after this release's work. It settles which run dates the loaded timetable holds and the clock-back night. The design does not depend on its answer: ADR-017 selects calls by physical time and works with a timetable of one date or many.
- **Practices amendment.** D21 and ADR-008 amend the practice "no Robolectric or instrumented tests" so the board UI tests can use JVM Robolectric. NFR1's "only on-device check" stays true because those tests run on the JVM. The amendment is recorded in the practices file at the start of Construction.
- **Room hazard.** No Room change this release. The boundary rule is in `StationCatalogue` and ADR-014.
- **Performance.** The board query still reads a station's services and their calling points; the limit bounds the response, not the work. A service-day request may read two dates. With up to 10 requests per refresh, the NFR1 timing record is the check; a SQL prefilter is the first remedy if it is slow.
- **Forecasts for next-date calls.** Forecasts and event tags are stored per service identity, not per date. ADR-017 assumes the daily load resets them; check in Functional Design (N-05 of the second review).
- **Server row ceiling.** The maximum and default `limit` are contract values to be set in Contract Design.
- **Detailed shapes.** Request and response field types, the `nextCalls` and `callIndex` names, the cache file format and the reducer's event and effect lists are for Functional Design and Contract Design.
