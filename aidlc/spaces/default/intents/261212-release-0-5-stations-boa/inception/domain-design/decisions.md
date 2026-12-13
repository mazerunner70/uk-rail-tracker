# Domain Design: Architecture Decisions

Release 0.5 "Stations & boards". One ADR for each significant design choice. Questions Q1 to Q8 were answered in `domain-design-questions.md`; ADR-009 to ADR-016 are decisions taken without a question (listed in that file). ADR-017 to ADR-020 were added after the first architecture review (findings R-01 to R-05), and ADR-017 and ADR-019 were tightened after the second pass (findings R-17 to R-23). All of ADR-009 to ADR-020 are open to change at the gate. Component names are those in `components.md`.

## Glossary

| Term | Meaning |
|---|---|
| Service day, cutover | As in `components.md`: the run of times from the cutover (default 04:00, server setting) to just before the next one. |
| `serviceDayKey` | The pure comparator: minutes since the cutover for a clock time. |
| Effective time | Expected time if known, else scheduled, never earlier than scheduled (D14). |
| Saved copy | The on-device board cache entry for a station. |
| Board answer | The raw `/board` response. |
| D1 to D22 | The decisions in `stories.md`. |

## ADR-001: Server board code lives in a new `board/` folder

- **Context** — `buildBoardAnswer` in `trainViews.ts` is one function that loads every stop of every service for a station, with no window, limit or time filter. This release adds mode, calling-order filter, window, limit, hint, paging flags, cutover and service-day order to it. The pair and service views share the file.
- **Decision** — Create `server/src/board/` with a service-day module (`ServiceDayModule`), a board query (`BoardQueryService`) and a response shaper. `trainViews.ts` keeps the pair and service views and calls the new code. `TimetableHttpApi` validates parameters and calls `BoardQueryService`.
- **Consequences** — Each piece is tested alone and the comparator can be ported to Android and checked by fixture. One more folder and some moved code. The move is mechanical and reversible. The compatibility rule for requests without new parameters is in ADR-018.
- **Alternatives Rejected** — Extend `buildBoardAnswer` in place: smallest diff now, but one very large function and no clean place to test the rules. Put the rules in the shared `stopTime.ts`: this would tie the web copy to server changes, against D20.

## ADR-002: One `serviceDayKey` comparator; window times are `HHMM`; the server picks the service date

- **Context** — A board spans midnight: at 23:50 a train at 00:10 must sort after 23:55 and count as upcoming. Windows (`after`, `before`) and paging use the effective time (D14). The person asked whether a single comparator could do the sorting and take the cutover into account.
- **Decision** — One pure function `serviceDayKey(hhmm, cutover)` returns minutes since the cutover (a time before the cutover is later than the evening). It is used for sorting, upcoming, `Next 60 min`, the window and the strip boundary, on the server and on Android. `after` is inclusive and `before` is exclusive, both four-digit `HHMM` in service-day order, on the effective time. The date is not part of the comparator because the server selects only calls that fall inside one service day (ADR-017), so the key of every row is its offset from that day's start. Wire values (`after`, `before`) stay in 0 to 1440; the effective key (scheduled key plus delay, ADR-017) can exceed 1440 and is compared only on the server and on Android, so a delayed call whose effective key is at or past `before` is outside that window (this is part of the delayed 03:55 fixture case). The server chooses the service date with `serviceDate(now, cutover)` (before the cutover, now belongs to the previous day) and echoes it as `serviceDate`. A `before` equal to the cutover means the end of the service day (key 1440), so `Next 60 min` can end at the cutover; `after` later than `before` is checked on those keys. The clock-change nights stay an accepted inexactness (D15), recorded in the shared fixture.
- **Consequences** — The wire format stays simple and the same rule has one name in each language. A client cannot ask for another day; that is outside this release (no tomorrow view, D4). The saved copy is checked against `serviceDate` (ADR-007). Window values such as `2460`, `24:00` and `abc` are 400 `{error}`.
- **Alternatives Rejected** — An optional `date` parameter: more code, and the order does not depend on it. Minutes since the cutover as a number on the wire: unambiguous but hard to read and to test by eye. Absolute date-times: needs time-zone handling in every client for no gain.

## ADR-003: The cutover is set only on the server and is returned in every board answer

- **Context** — FR6.5 needs the server and the app to use the same cutover. The server reads it from an environment setting (default 04:00, D19). The person asked for the setting to be kept only on the server, possibly fetched at app start.
- **Decision** — `BoardQueryService` adds `cutover` (and `serviceDate`) to every board answer. `ServiceDayClock` on Android uses that value. A saved copy stores it. 04:00 is used only if an answer or saved copy lacks it. An invalid server setting (`25:00`, `abc`, empty) falls back to 04:00 with one logged warning, so a typo cannot stop the server, and the answer shows the value that was actually used.
- **Consequences** — No new route, no extra request, no stored config and no stale value. The two sides cannot disagree about an answer, because the answer carries its own cutover. A change of the setting reaches the app on its next board request. A startup call can still be added later as a separate component if more settings arrive.
- **Alternatives Rejected** — A startup `GET /config`: a new route, a failure path, local storage and a possible stale value. A hard-coded constant on both sides: the two can drift, and the person wants the setting only on the server. An app-side build setting: duplicates the setting by hand.

## ADR-004: The server supplies the calling hint as an additive list

- **Context** — US3.8 shows "via …" or the next stops on line two when the data supports it. The board payload has `reachedCrs` and `nextCrs` (live tracking) but no onward calls. The server already loads every stop of each service.
- **Decision** — `BoardQueryService` adds an additive list with up to 3 next public calls after this station in Departures, and up to 3 previous calls in Arrivals. Clients show it as the hint and omit it if absent. The field name and shape are set in Contract Design.
- **Consequences** — No extra request per row. The payload grows slightly, which the limit bounds. Old clients ignore the field. Older answers (a saved copy from before the change) simply have no hint.
- **Alternatives Rejected** — Fetching service detail for each visible row: an extra request per row and a slow first view. No hint this release: loses US3.8 for no saving, since the server has the data.

## ADR-005: One new `BoardProjector`; three projectors coexist

- **Context** — Two projectors exist. `StationBoardProjector` feeds Home, Station Detail, the refresh worker and journey options (first N rows in server order, past trains included). `projectStationVBoard` feeds only the explore screen (upcoming filter, minute wrap, mode toggle, 4 rows). Neither has strict modes, service-day order or separate scheduled and expected times. AC5.3.3 says Home and the worker keep the old call.
- **Decision** — Add `BoardProjector` in `:domain`, built on `ServiceDayClock`, for Station Detail and the Nearby peek. Home, the worker and journey options keep `StationBoardProjector` (pinned by a characterisation test, `LegacyDepartureBoard`). The explore screen keeps `StationVBoard` and is added to the shared fixture.
- **Consequences** — Lowest regression risk and a small blast radius. The cost is a third projector, so the shared fixture (ADR-013) is what keeps the copies honest. A later release can move the explore screen onto `BoardProjector` and delete its copy. Home keeps showing past trains until then.
- **Alternatives Rejected** — Replace the explore projector too: changes explore behaviour, outside the release goal. Replace every projector: contradicts AC5.3.3 and changes Home.

## ADR-006: Board screen state is a pure `BoardSession` reducer behind a thin view model

- **Context** — The new screen has many rules: filter reset on mode change (D5), page top-up (D8), strip and depth kept through refresh (FR2.11, D17), failed refresh keeps the last good board, not-ready reasons never clear a board, and a 15 s refresh that runs only while visible. Unit tests are the main verification (NFR6).
- **Decision** — `BoardSession` is a reducer: events in, state and effects out, no clock, I/O or Android types. `BoardPagePlanner` (also pure) turns the state into the requests to make and merges the answers (ADR-019). `StationBoardViewModel` owns the timer (only while the screen is started), executes the effects through `BoardRepository`, `BoardCache` and `FavouritesStore`, and feeds results back to the reducer as events. `StationBoardScreen` renders the state and emits events; `AppNavigation` handles navigation.
- **Consequences** — The state rules are tested directly and fast. The screen can be driven by a fake state in UI tests. There are more types than a single view model. `StationDetailViewModel` is replaced by `StationBoardViewModel`; the route and entry points are kept.
- **Alternatives Rejected** — Grow `StationDetailViewModel`: mixes timer, I/O and rules, so tests need coroutines and fakes everywhere. A separate controller class: one more owner of lifecycle without a gain.

## ADR-007: The board cache is a file per station, ten stations, outside Room

- **Context** — FR3.6 needs a saved copy for recent stations, outside Room, with no location or personal data. D7: valid only in the current service day; a corrupt or old entry is a miss and is deleted. Room is version 2 with a destructive migration.
- **Decision** — `BoardCache` writes one JSON file per station to the app's private files folder, atomically (write then rename), keeping the 10 most recently opened stations and removing the least recently used. The client decodes the response and does not keep its text, so each entry holds the decoded board answer model re-encoded with a format version, plus `serviceDate`, `cutover`, fetch time and last-opened time. Only the latest default-view answer (Departures, All, upcoming window, at any Show more depth) is saved. The view model passes the current `serviceDate` (from `ServiceDayClock`) and a copy is used only when it matches. A corrupt, old-format or other-day entry is a miss and is deleted.
- **Consequences** — Entries are independent, so a bad one is removed without touching others. The decoded answer can be re-projected against the clock, so the saved view is not frozen; a change to the answer model needs a format-version bump. The cost is some file code that DataStore would have avoided. Nothing here touches Room or the journey log (NFR5). Filtered and strip views are not saved, so a cold open always shows the default view first.
- **Alternatives Rejected** — A Preferences DataStore entry per station: one file for everything, so one bad write can cost every entry, and values are large strings. A second Room database: adds a schema and migration problem this release is avoiding.

## ADR-008: Board UI tests use JVM Robolectric with the Compose test rule

- **Context** — D21 puts UI tests in scope and leaves the runner to design. The tests must run in CI without a physical device. The practices file says "no Robolectric or instrumented tests".
- **Decision** — `BoardUiTestHarness` uses Robolectric and the Compose test rule in `app/src/test`, driven by a fake UI state. It covers layout at default and 1.5 times font scale, 48 dp targets, merged row semantics, control names and states, scroll position kept on refresh, and one announcement per Stale/Live change. The practices file is amended to allow Robolectric for the board UI tests only.
- **Consequences** — Fast, no emulator in CI, and the NFR1 statement that the timing record is the only on-device check stays true. The tests cannot prove real font rendering or a real TalkBack run; those are a stated residual risk. Robolectric adds a test dependency and some start-up time.
- **Alternatives Rejected** — Emulator tests in `androidTest`: closer to a device but slow, needs an emulator job and would also amend NFR1. Screenshot comparison on the JVM: covers layout only, not semantics.

## ADR-009: The "Calling at…" picker reuses the Search-as-picker pattern

- **Context** — `SearchRoute` returns a bare station code to its caller through `savedStateHandle`; the existing `Pick*` routes each use a `pending_*_crs` key. The board needs one more pick.
- **Decision** — `AppNavigation` adds one route and one new pending key for the board's `Calling at…` pick. The board screen emits a navigation event; the navigation graph opens Search and hands the result back. The station screen stays on the back stack during the pick, so its state survives. Track train is different (D17: returning is a new visit): before navigating to the explore route, `AppNavigation` sets a reset flag on the station entry's saved state, and `StationBoardViewModel` resets the session when the screen is entered again. The picker sets no flag.
- **Consequences** — Consistent with the other pickers and small. It adds one more string key rather than a typed result contract.
- **Alternatives Rejected** — A dialog or sheet embedding search in the board screen: a new component and duplicate search code. A typed result contract for all pickers: wider than this release needs.

## ADR-010: Favourites become an ordered list through a new key in `FavouritesStore`

- **Context** — `FavouritesStore` keeps an unordered string set, listed alphabetically. D6 needs the 5 most recent pins for `Toward ★`.
- **Decision** — Add an ordered key beside the old set and a new ordered accessor used by `Toward ★`. `favouritesFlow` and `getFavourites()` stay alphabetical, so the commute code sees no change in order. When the ordered key is absent, read the old set once (alphabetical) and write the ordered key from then on. New pins are most recent. The `CommuteFavouritesAccess` interface and the toggle, remove and replace operations keep their behaviour.
- **Consequences** — No data loss for existing installs; a one-time migration read. Existing commute code keeps working. An old app version reading the new key would not see it, which does not apply because there is no downgrade path.
- **Alternatives Rejected** — Overwrite the same key with an ordered string: breaks readers of the old format. A second store: forbidden by FR5.1.

## ADR-011: The disruption chip uses the existing derivation over the loaded rows

- **Context** — `DeriveBoardDisruption` works on the old departure model and is used by Home and journey options. FR3.5 needs the chip to match what is on the board.
- **Decision** — `DeriveBoardDisruption` and its `DisruptionSummary` live in the `:app` module and stay as they are for Home and journey options. A new pure rule, `BoardDisruptionRule`, in `:domain` has the same thresholds over `BoardRowModel` rows and reads only the upcoming rows of the active mode, never the Earlier strip. `BoardSession` calls it. A test checks both rules agree on the same rows. Dismissal lasts for that station for the session and is held in session state.
- **Consequences** — The thresholds exist twice (the `:domain` module cannot call `:app`), kept equal by a test. The chip can differ from Home's severity for the same station because the loaded rows can differ (a window rather than a first-N list); this is accepted and noted for the test cases.
- **Alternatives Rejected** — A separate derivation for the board: two rules to keep equal.

## ADR-012: One injected London clock for the new code

- **Context** — Today there is no shared clock. Many callers read `System.currentTimeMillis()` or `LocalDateTime.now()` in the device zone. Time tests must pass with another JVM default zone (stories' test conventions).
- **Decision** — `ServiceDayClock` wraps a `java.time.Clock` fixed to `Europe/London`. The new board code (projector, session events, view model, cache validity) uses it. Existing callers are not migrated.
- **Consequences** — The new board is testable at any time and in any zone. Two time styles live in the app until a later clean-up; the "Updated HH:mm" label in the old Station Detail goes away with the old screen.
- **Alternatives Rejected** — Migrate every caller now: wide change with no board benefit.

## ADR-013: One shared contract and fixture folder, asserted by every copy

- **Context** — The board rules exist in the server, the web and Android (and the explore projector), and `stopTime.ts` is a byte copy on server and web. US5.9 and FR7.2 require one fixture so copies cannot drift.
- **Decision** — Create `apps/local-timetable/contract/board/` with golden responses, board cases (`now`, `cutover`, `mode`, rows, expected, `scope`) and the shared 503 reason list. `BoardContractFixture` owns the format and loader. The Android build copies the folder in; server and web read it directly. The written contract is a KDD in `docs/kdd/` with the glossary first. Scopes are `server`, `android`, `web` and `explore`; the `explore` scope pins the explore projector's own current behaviour (not strict by mode, plus or minus 12 hours, 4 rows) so it is covered without being forced to match the new rules. Server, `ServiceDayClock`, `BoardPagePlanner`, `BoardProjector`, `WebBoardProjection` and `ExploreBoard` each assert the cases whose scope names them.
- **Consequences** — A change to one copy that breaks agreement fails a test. The fixture is a new place to maintain, and the clock-change nights record a known divergence.
- **Alternatives Rejected** — One implementation shared across languages: not possible here. A fixture under the server tests: the Android and web builds would depend on the server's test folder.

## ADR-014: Room is not changed; the journey log is protected by a boundary rule

- **Context** — Room is version 2 with `fallbackToDestructiveMigration()`, `exportSchema = false` and no migrations. The journey log lives in the same database. Practices say to flag this in design.
- **Decision** — No Room change this release. Names are trimmed in the mapper (D10), favourites stay in DataStore and the board cache is a set of files. The rule recorded here: a later change to the stations table must not clear the journey log table, and adding a migration is a precondition.
- **Consequences** — The hazard is not triggered now. It remains for the next change to the stations table, which must bring a migration and a test.
- **Alternatives Rejected** — Add schema export and a migration now: no change here needs it.

## ADR-015: Design tokens and the pill position follow the approved mockups

- **Context** — The approved mockups need two new tokens (the control outline at 4.1:1 and a row background), amber for Delayed (FR1.7) and a short freshness pill in the header row. FR1.2 and US1.1 list the freshness line after the chips.
- **Decision** — `BoardDesignSystem` adds `NeonOutlineStrong` and `NeonRow`, the board text styles and the reusable composables. Delayed is amber, cancelled is magenta, on time is cyan, and dimmed controls use a dashed outline, not opacity. The pill sits in the header row as in the mockups. The one-line amendment to the story wording is listed in `components.md` for the gate.
- **Consequences** — The design reads as in the images and meets the contrast checks (AC1.1.8). The requirement and story text differ from the mockup on the pill position until amended.
- **Alternatives Rejected** — Keep the pill after the chips: adds height to the first view and conflicts with the 3 full rows pass line (D9).

## ADR-016: The web screen gets no new server parameters

- **Context** — D20: the app is first; the web may fall behind but must not break. US5.4 is Should Have.
- **Decision** — `WebBoardProjection` keeps cancelled future rows and hides past cancelled rows, sends no window or limit parameter, and asserts the shared cases for web. `WebScreen` keeps working because every server change is additive and a request without new parameters stays in legacy mode (ADR-018).
- **Consequences** — The web does not gain modes, chips or the cache. A bug in the additive contract would show first in the web tests, which still run.
- **Alternatives Rejected** — Move the web to the window and limit now: outside the release goal.

## ADR-017: Calls are selected by service day using physical time, not by `calendar_date` alone

- **Context** — `service_day.calendar_date` is the date a train's schedule starts, and the loader writes one row per train per date across the whole run window. Today the board reads `calendar_date` equal to the London date. A train that starts at 00:10 on date D has `calendar_date` D, but under a 04:00 cutover 00:10 belongs to the end of service day D minus 1. A train that starts at 23:50 on D and calls at 00:20 has `calendar_date` D but calls on the next real day. Selecting by `calendar_date` alone would hide the 00:10 train at 23:50, hide the 03:40 and 03:55 trains of AC3.4.7 at 03:30 and list a finished 03:55 train as upcoming at 04:00. The review (R-01) found this; the decision to run a spike on the loaded run dates (D19) does not remove it.
- **Decision** — In service-day mode (ADR-018) `BoardQueryService` reads `calendar_date` rows for `serviceDate` and for the day after. `ServiceDayModule.physicalTime` gives each call a real date and time: the schedule date, plus one day for every stop whose scheduled public time is earlier than the stop before it in stop order. Only scheduled public times are compared (a forecast that runs early must not create a false extra day), stops with no public time are skipped, and at one stop the previous stop's departure (else arrival) is compared with this stop's arrival (else departure). A call belongs to service day S when its physical time is in the half-open range from S at the cutover to S plus one day at the cutover. The window, ordering and `serviceDayKey` then work on those rows. The same rule works when the loaded timetable holds a single date or many.
- **Consequences** — After-midnight services, 03:30 boards and the 04:00 switch behave as AC3.4.6 and AC3.4.7 say. The query reads up to two dates and must detect rollover per service, which is more work than today's query and is called out as a performance point. The shared fixture gets the date-selection cases. The spike (D19) still settles which run dates the data holds and the clock-back night, but nothing in this design waits on it. Only `calendar_date` S and S plus one are read, so a schedule dated S minus one that calls here after the cutover on S is missed; that needs a run longer than the cutover hours past midnight, none is loaded, and a fixture case records the bound. A call is selected by its scheduled physical time, so a train delayed across the cutover (a 03:55 train expected at 04:05) leaves the board when the service day switches; the effective key is the scheduled key plus the delay, so it can pass 1440 and keeps its full delay inside the day. Forecasts, status and event tags are stored per `service_guid`, not per date, so a next-date call shows the right forecast only if the daily load resets them; this is assumed and checked in Functional Design.
- **Alternatives Rejected** — A single-date assumption (only the load day is in the timetable): simplest, but wrong whenever more than one date is loaded, and the assumption cannot be tested until the spike runs. Selecting by `calendar_date` and sorting by key only: shows the wrong trains around midnight. Storing a physical date column at load time: a data and loader change this release does not need.

## ADR-018: Legacy mode keeps today's answer; service-day mode is selected by any new parameter

- **Context** — D20 and AC5.2.2 say a request without new parameters returns today's answer. FR6.1 and AC5.1.1 say non-public stops are dropped. The service-day selection and ordering (ADR-017) would change which rows come back around midnight. Today a cancelled row has `serviceGuid: null` (a present key), not an absent key, and `calendarDate` is the London date. The review (R-02) found that "unchanged" could not be true for every request.
- **Decision** — A request with none of `mode`, `after`, `before`, `limit` is legacy mode: today's field names, `calendarDate` selection, minute ordering and `serviceGuid: null`. The one deliberate change on that path is FR6.1 (non-public stops are removed), recorded in the contract; tests that asserted operational stops are amended. Any new parameter selects service-day mode (ADR-017). `toCrs` alone keeps its old meaning and stays legacy. Answers in both modes carry `serviceDate` and `cutover` (in legacy mode `serviceDate` equals `calendarDate`). `calendarDate` keeps its meaning (the London date of the request). Decoders treat a null and an absent identity the same.
- **Consequences** — The web keeps working without changes (D20) and the app always sends `mode`, so it always gets service-day semantics. The server has two selection paths until the web moves; the shared fixture covers both. The AC wording that says "absent key" and "unchanged" needs the amendments listed in `components.md`.
- **Alternatives Rejected** — Apply the corrections to every request and amend the web fixtures: simpler server, but it breaks D20. Keep legacy output with the non-public stops too: leaves FR6.1 unmet for the web.

## ADR-019: Stateless paging with a growing limit, planned by `BoardPagePlanner`

- **Context** — The board needs Show more (10 at a time), an Earlier strip in hour pages, `Next 60 min`, `Toward ★` over up to 5 favourites, and a 15 s refresh that must keep the user's depth. The paging key is minute resolution (`HHMM`), and AC3.2.2 has three services sharing one time across a page boundary. The review (R-04) found that nothing owned request planning, that a minute cursor cannot step past ties and that "Earlier · N trains" had no source.
- **Decision** — `BoardPagePlanner` (pure, `:domain`) owns the requests and the merge. Upcoming: `after` is now, `limit` is 10 times the page count; Show more raises the count and re-asks, so the answer is a superset (the server orders by effective time with a fixed tie-break, ADR-017). Refresh re-asks with the same count. `Next 60 min`: `after` now, `before` now plus 60 minutes (the cutover caps it, ADR-002), no limit. Strip: one request per answer needed (one for `All` and `Calling at…`, one per favourite for `Toward ★`), each with `after` at now minus 60 times the strip page count (not before the service day start) and `before` now. `Toward ★`: one request per favourite (at most 5, not this station), merged in effective-time order and de-duplicated by row key, so the first 10 of the merge equal the first 10 of the union. The server adds `earlierCount` so the collapsed strip can read "Earlier · N trains" without a request. Under `Toward ★` several answers cannot be counted without double-counting a train that calls at two favourites, so the collapsed strip reads "Earlier" with no count there and the count appears once the strip is opened and its rows are merged (an amendment to AC3.4.2). `Calling at…` uses one answer and keeps the count. A server maximum row count (a contract value, set in Contract Design) is a hard ceiling on every service-day request, including `Next 60 min` and strip windows that send no `limit`; with no `limit` the maximum is the default; the answer echoes the limit it actually applied (`appliedLimit`), and when that is below the requested limit the ceiling cut the window, so the planner hides Show more and the board says it is showing the first rows. `BoardSession` returns the requests as effects; the view model executes them.
- **Consequences** — No cursor to keep correct, and no loss or duplication across a page boundary. A larger Show more costs a larger response each refresh; the response size is bounded by the server ceiling. With the strip open on `Toward ★` there can be up to 10 requests per refresh (5 per board window), which amends AC3.6.5 as listed in `components.md`. Displayed order is by scheduled time (D1) while selection is by effective time (D14), so a delayed train can sit slightly out of order across a page edge, as D14 says.
- **Alternatives Rejected** — A forward cursor (last key plus tie-break): more server and client state and a new parameter. One request per strip page: more requests per refresh. A per-station server cache of the day's rows: not needed for one user and adds invalidation.

## ADR-020: Android components are placed in the module they can actually reach

- **Context** — In the real code, `StationBoardProjector`, `StationVBoard`, `BoardModels.kt`, `UserLocation` and `time/LondonClock.kt` are in the `:domain` module. `DeriveBoardDisruption`, `GetNearbyStationsUseCase`, `LocationProvider` and `DepartureBoard` are in `:app` (package `domain.*` under `app/src/main/java`). `:app` depends on `:domain` and never the reverse. The first catalogue put pure board code in `:domain` that called `:app` code (review R-03).
- **Decision** — The catalogue records the module of every Android component (`Android :domain` or `Android :app`). New pure board code (`ServiceDayClock`, `BoardProjector`, `BoardPagePlanner`, `BoardSession`, `BoardFreshnessPolicy`, `BoardDisruptionRule`, `RowPhraseBuilder`, `YouAreHereRule`, `BoardTimingRecorder`) goes in `:domain` and depends only on `:domain`. Android-bound code (`StationBoardViewModel`, the screens, `BoardRepository`, `BoardCache`, `FavouritesStore`, `GetNearbyStations`) goes in `:app`. `ExploreBoard` spans both (the screen in `:app`, `StationVBoard` in `:domain`).
- **Consequences** — The dependency graph compiles. Some thresholds exist in both modules (ADR-011). Moving the existing `:app` use cases into `:domain` is left out of this release.
- **Alternatives Rejected** — Move `DeriveBoardDisruption` and its models into `:domain`: a wider change to Home and journey options for no board benefit.
