# Requirements — Release 0.5 "Stations & boards"

Inputs: the Release 0.5 Confluence pages (parent, Feature breakdown, Station boards UX deep dive, Jira epics), the code knowledge base (`business-overview`, `architecture`, `code-structure`), the approved `team-practices`, and the human's answers in `requirements-analysis-questions.md` (the eight questions, the three follow-ups and the six review follow-ups).

Revision 2 applies the six review follow-up answers (service day, strict modes, board cache, speed sign-off, web scope, smaller rules) and the findings of the first advisory review (R-01 to R-10).

## Glossary

| Term | Meaning |
|---|---|
| Board | The list of services at one station, in Departures or Arrivals mode. |
| Service day | The operating day. It starts at the cutover time (default 04:00 London time) and runs to the next cutover. Times from 00:00 to the cutover belong to the previous service day. |
| Cutover | The time the service day starts. Default 04:00, configurable at build time on Android and by an environment setting on the server. |
| Warm | The app process is running and a cached board for that station is on the device. Anything else is cold. |
| Board cache | A small on-device store of the last good board for each station recently opened. It is separate from the Room database. |
| Public call | A stop where passengers can board or alight. Operational and pass-through points are not public calls. |
| `BoardTiming` | The Logcat tag for debug-build load timings (FR10). |
| Upcoming | A service whose time for the active mode (departure or arrival, expected if known, else scheduled) is at or after now. |

## Intent Analysis

**Goal.** Make the station board the best glanceable live board on Android for the existing local-timetable app. A person opening any station sees, at once: the right station, departures or arrivals, the next few trains, platform, booked versus expected time, and whether each train is on time, late or cancelled. The page must stay honest when data is stale, missing or cancelled.

**Type and scope.** Enhancement of an existing multi-component system (Android app, server board endpoint, web screen). Depth: Standard.

**Shape of the change.**
- The Android Station Detail screen is reshaped into the board. There is no second board route.
- The Nearby list is enriched in place.
- The server board endpoint gains correctness fixes and an optional window and limit.
- The web screen gets behaviour fixes only (FR7). It does not adopt the window and limit.
- Android gains a small on-device board cache.

**Ground truth from the scan (what the requirements respond to).**
- Station search is client-side only (Android Room catalogue). The server has no station endpoint.
- The server board endpoint returns every West Midlands Trains service calling at a station for the whole day, with no mode, window or limit. Clients project arrivals and departures themselves.
- Android's Station Detail board is departures-only, shows only the first 4 rows, and has no "upcoming from now" filter. Its explore board does.
- Android has no board cache today (`fromCache` is hard-coded false). The board sort key is minutes of day with no overnight handling.
- Operational and pass-through stops can appear as board calls. Cancelled rows from the current endpoint carry no service identity.
- A favourites store already exists on the device: `FavouritesStore`, a DataStore string set with a toggle. Today `LoadFavouriteBoundDepartures` makes one request per favourite.
- The Android Room database uses a destructive migration and also holds the journey log.
- Only about 7% of the 2,612 catalogue stations have any timetable data in the loaded day (West Midlands Trains only).

**Traceability to Confluence.** Epic 1 = FR1, Epic 2 = FR3, Epic 3 = FR2 and FR5, Epic 4 = FR4. FR6 to FR10 are the server, web, data and instrumentation changes the answers added.

## Functional Requirements

### FR1 Board-first Station page (Epic 1; F2, F2b, F2c, F18)

- **FR1.1** Opening a station from Nearby, Search or the Home station tap lands on the reshaped Station Detail screen at the existing `station/{crs}` route. No second board destination is added.
- **FR1.2** The first view shows, top to bottom: header (station name, CRS, distance or "You're here", pin star, overflow menu, refresh), the Departures/Arrivals mode control, the filter chips, the freshness line, an optional disruption chip, then dense rows. Station information (address, accessibility, map link) is in a bottom sheet opened from the overflow menu and is not in the first view.
- **FR1.3** Each service is a dense row of at most two lines with a 3 px status strip on the left. Line one depends on the mode:
  - Departures: scheduled departure time, an arrow and the expected time with the delay (`+N`, `On time` or `Cancelled`), the destination, and the platform.
  - Arrivals: scheduled arrival time, an arrow and the expected time with the delay, the origin ("from …"), and the platform.
  Line two has the calling hint or "via" text, the operator and the status.
- **FR1.4** Scheduled and expected times are carried separately from the projector to the UI model and shown separately. They are not collapsed into one label.
- **FR1.5** The platform is always on the row. When no platform is known it shows "—". It is never hidden behind a tap.
- **FR1.6** Cancelled and deactivated services stay in the list with a cancelled style (magenta strip, strikethrough destination or origin). The projector and the mappers never drop them, including when the service time is already past.
- **FR1.7** Status colours are fixed: on time is cyan, delayed is amber, cancelled is magenta. Delayed no longer uses magenta. Status is also given in words (FR1.3, NFR2).
- **FR1.8** Each row is one TalkBack focus stop with one phrase, for example "18:42 to Birmingham New Street, platform 4, two minutes late". In Arrivals mode the phrase uses "from" and the arrival time. A cancelled service is announced as cancelled. A row with no platform says "platform not known".
- **FR1.9** No ticket, fee, advert or railcard chrome appears on the board or on Nearby.
- **FR1.10** The existing neon theme is kept (dark canvas, cyan accent). The board reads like a station LED board, not a card stack.

### FR2 Modes, filters and row depth (Epic 3; F2a, F2d, F2e, F2f, F2i)

- **FR2.1** A Departures/Arrivals control switches the projection of the same board payload.
- **FR2.1a** Modes are strict. Departures lists only services that depart from this station, so a service that ends here is not listed. Arrivals lists only services that arrive at this station, so a service that starts here is not listed. "Upcoming", the `Next 60 min` filter and the ordering all use the time of the active mode (the departure time in Departures, the arrival time in Arrivals).
- **FR2.2** Filter chips: `All`, `Toward ★`, `Next 60 min`, and `Calling at…`. Only one filter is active at a time. `All` is the default. `Toward ★` and `Calling at…` are about where a train goes next, so they apply in Departures mode only. In Arrivals mode those two chips are disabled.
- **FR2.3** `Next 60 min` keeps services whose time for the active mode is within 60 minutes of now (expected time if known, else scheduled), using London time and the service-day ordering of FR2.10. It has no row cap and lists every matching service, with no "Show more".
- **FR2.4** `Toward ★` shows trains that call at one of the user's favourite stations after this station. It is available only when at least one favourite exists. With none, the chip is disabled with a hint to pin a station.
- **FR2.5** `Calling at…` opens station search. After the user picks a station, the board lists only trains that call at the chosen station after this station (trains that end there are included). A visible control clears the filter. The server's existing second-station parameter supplies the data. It matches public calls only. A train that only passes through the chosen station without a public call is not matched. This is a known limit: the "passes through" wish in the answers is met only for public calls. `Toward ★` stays as a shortcut for favourites.
- **FR2.6** Row depth for `All`: the board shows the next 10 upcoming services, with a "Show more" control that loads further upcoming services. Cancelled upcoming services count toward the 10.
- **FR2.7** An "Earlier today" strip sits above the upcoming rows and is collapsed by default. When expanded it shows the last 60 minutes of departed services as dimmed rows. A "Show earlier" control loads another 60 minutes each time it is used, and it stops at the start of the service day (the cutover). Cancelled services are shown even when past. Just after midnight the strip shows services from before midnight that are still in the same service day.
- **FR2.7a** "Show more" and the earlier strip also work while `Toward ★` or `Calling at…` is active, and then apply to the filtered list.
- **FR2.8** A calling hint on the secondary line ("via …" or the next stops) is shown when the board data supports it. Otherwise it is omitted and the full calling points appear only on expand.
- **FR2.9** Tapping a row expands it to show the calling points with booked and expected times, fetched from the service detail endpoint. The expanded row has a `Track train` action that opens the existing explore route when the service identity is present. It also has an `Alert` action shown disabled with the label "Coming soon". A cancelled service has no service identity, so its row cannot expand and `Track train` is disabled for it.
- **FR2.10** Service-day ordering. Board times from 00:00 up to the cutover are treated as later than times before midnight, so the order of a service day runs from the cutover to just before the next cutover. Consequences:
  - At 23:50, `Next 60 min` includes services at 00:10.
  - A service at 00:10 sorts after one at 23:55 in the same board.
  - At 00:20, the earlier strip lists departures from 23:xx of the same service day, and "Show earlier" stops at the cutover.
  - At 03:30 (before the cutover) "now" is part of the previous service day, so the board shows that service day's remaining services.
- **FR2.11** When the 15-second refresh (FR3.1) replaces the board, it keeps the "Show more" depth, which rows are expanded, the earlier-strip state (collapsed or expanded, and how far back) and the scroll position.

### FR3 Live freshness and disruption (Epic 2; F2g, F2h)

- **FR3.1** While the board screen is visible in the foreground, the board refreshes every 15 seconds, give or take 3 seconds. It does not poll in the background.
- **FR3.2** A freshness line shows "Updated Ns ago" and one state. The state is chosen by the first rule that applies:
  1. `Cached`: the board on screen came from the board cache and no live refresh has completed yet.
  2. `Stale`: the last live refresh failed, or the board is older than 90 seconds.
  3. `Live`: otherwise (the board is 90 seconds old or less and came from the server).
- **FR3.3** If a refresh fails, the last good board stays on screen with its age. The page is never blank because of a network error.
- **FR3.4** The documented timetable-not-ready responses (`missing`, `deleted`, `locked`, `older-schema`) show the existing "timetable not ready" handling and do not clear a good board.
- **FR3.5** A thin disruption chip appears only when the existing disruption derivation finds a disruption affecting this station. It can be dismissed, and the dismissal lasts for that station for the session.
- **FR3.6** Board cache. The app keeps the last good board for each station recently opened, on the device, in a store separate from the Room database (so the destructive Room migration cannot clear it and the journey log is unaffected). A cached board is used to paint the screen first when the station is opened, and a live request follows at once. The cache is bounded in size (the limit is a design decision) and holds no location or personal data.
- **FR3.7** Empty states. The board shows exactly one message when it has no rows:
  - No data: the station has no services in the loaded timetable (FR8.1).
  - No more today: the station has data, but there are no upcoming services in the active mode and no filter is active.
  - No match: a filter is active and nothing matches it, with a control to clear the filter.

### FR4 Nearby walk-up polish (Epic 4; F13, F13a, F13b)

- **FR4.1** The Nearby list continues to come from the on-device station catalogue and the device location. The list works with no network. Denied location permission keeps the current call-to-action to open settings or search.
- **FR4.2** The closest station shows its distance. "You're here" is shown only for the single closest station when it is within 200 m and the location fix has an accuracy of 100 m or better. Then the Nearby card and the board header show "You're here" (header subtitle: `CRS · distance · You're here`). With no good fix, "You're here" is not shown.
- **FR4.3** The closest Nearby card shows a one-line next-departure peek (time, destination, platform). It comes from one board request for the closest station only, made in parallel with the list. It never delays painting the list and is cancelled when the user leaves the screen. If the request fails or the station has no data, the peek is omitted.
- **FR4.4** Every entry path (Nearby, Search, Home station tap) opens the reshaped board.

### FR5 Favourite stations (pin)

- **FR5.1** The board header has a pin star that adds or removes the station from the user's favourites. It uses the existing `FavouritesStore` (many favourites, toggle on and off). No second store is added.
- **FR5.2** Favourites are stored on the device and survive app restarts. Nothing about them is sent to the server.
- **FR5.3** Favourites feed the `Toward ★` filter (FR2.4). `Toward ★` makes one server request per favourite (each with that favourite as the second station) and merges the results into one list in service-day order.

### FR6 Server board endpoint (`/board`)

- **FR6.1** Board calls exclude stops that are not public calls (operational stops and pass-through points).
- **FR6.2** The response carries every field the new board needs: scheduled and expected arrival and departure times, platform, cancellation, status and the identity of each service (absent for cancelled services, as today). Where a needed field is already present, it is unchanged.
- **FR6.3** The endpoint accepts an optional time window and an optional row limit so a client can ask for rows after a given time or before a given time. Paging forwards (FR2.6) and paging back for departed services (FR2.7) both use it. Window times are interpreted in service-day order (FR2.10). A request without these parameters behaves as it does today.
- **FR6.4** The existing second-station parameter keeps its meaning (trains calling at the board station and then at the second station) and works together with the window and limit. A cancelled service is matched by the same calling-order rule when the timetable has its calling points. If it cannot be matched, it is left out of filtered results (design confirms which).
- **FR6.5** Ordering in a window follows the service day: the cutover is read from a server environment setting with the default 04:00, and services after midnight sort after services before midnight. The server and Android use the same cutover. A shared fixture proves both orderings agree (FR7.2).
- **FR6.6** The reader stays read-only, and failures keep the existing `503` body with a `reason`. Any new parameter error returns the existing `{error}` shape with a 400.

### FR7 Web screen parity

- **FR7.1** The web board keeps cancelled rows listed and shows only upcoming services by default, matching the Android board semantics for those two behaviours. This is the whole web change. The web does not use the window and limit parameters and does not gain the new board features.
- **FR7.2** The board logic copied between web, server-side helpers and Android (including the service-day ordering) is covered by a shared test fixture so the copies cannot drift unnoticed (see NFR6).

### FR8 Stations with no timetable data

- **FR8.1** A station with no services in the loaded timetable shows an empty board with a clear message that says the timetable data covers West Midlands Trains only. It does not show a fake or placeholder board.
- **FR8.2** Nearby and Search lists are unchanged by data coverage.

### FR9 Station catalogue loading

- **FR9.1** Station names are trimmed when the Android catalogue is loaded, so the six names with trailing spaces (East Croydon, Highbury & Islington, Motherwell, Scunthorpe, St Neots, Yatton) match and sort correctly. The web name map and the server geo file are not changed.
- **FR9.2** The catalogue agreement test (NFR6) compares station codes, trimmed names and coordinates within 0.01 degrees across the three copies. Names are trimmed on every side before comparing.
- **FR9.3** The wrong Burnham-on-Crouch (`BUU`) longitude is recorded as a known issue and is not fixed in this release.

### FR10 Load-time instrumentation (debug builds)

- **FR10.1** In debug builds only, the app logs timings to Logcat under one tag (`BoardTiming`): time from tapping a station to the first board on screen (separately for warm and cold), the board request time, and the time from a poll to the refreshed screen.
- **FR10.2** In debug builds only, the board's refresh line also shows the last load time.
- **FR10.3** Release builds log no timings and show no timing text. No location or personal data is logged.

## Non-Functional Requirements

- **NFR1 Performance.** The median time from tapping a station to the first board on screen is 1 second or less when warm. The foreground refresh interval is 15 seconds give or take 3 (FR3.1). Acceptance: the `BoardTiming` numbers are recorded once on the emulator in the test report (at least 5 warm taps for the median; the cold numbers are recorded as information, with no pass line). This is the only on-device check.
- **NFR2 Accessibility.** Every board row is one TalkBack focus stop with a single phrase that includes platform, delay and cancellation (FR1.8). Status is never conveyed by colour alone. Acceptance: a unit test on the phrase builder, including the no-platform and cancelled cases. No device TalkBack run is required.
- **NFR3 Reliability and offline.** The board never goes blank because of a network or timetable-load error. The last good board is kept and its age is shown, and a cached board paints first on open (FR3.6). Station search and the Nearby list work without a network.
- **NFR4 Compatibility.** Server changes are backward compatible for existing clients. The web screen, the Android client and the server types and error bodies that mirror each other are updated in the same change.
- **NFR5 Data integrity.** The HTTP reader never creates or rewrites the timetable database. Nothing in the timetable server or the apps imports `schedule_poc`. The board cache never touches the Room database or the journey log.
- **NFR6 Quality (team practices).**
  - A layer is done when its tests pass and, for TypeScript layers, the type-check passes. The web app gets a type-check script.
  - Every changed Android behaviour has a new or characterisation test tied to its story's acceptance criteria. Android verification is by unit tests, plus the one-off timing record in NFR1. There is no required manual device checklist.
  - A shared fixture checks the board logic copies agree, including strict modes and service-day ordering.
  - A test checks that the three station lists (`stations.xml`, the web name map, the server geo file) agree (FR9.2). Tests use small synthetic fixtures, not the 54.7 MB catalogue.
  - A path-limited GitHub Actions workflow runs the server and web tests and type-check. This is a delivery task, because the classic scope skips the CI-pipeline stage.
  - An `.editorconfig` file is added. GitHub secret scanning and dependency alerts are turned on.
- **NFR7 Security.** No new endpoint with side effects is added. The server stays behind the existing gateway. No new secrets are added to the repository. Device location is used on the device only and is never sent to the server. The board cache holds no location data.
- **NFR8 Observability.** Timing output exists in debug builds only (FR10).
- **NFR9 Usability and density.** On a typical phone (the emulator's default phone size) the first view shows 3 to 6 dense rows without scrolling. Every row shows a platform or the "—" fallback, so platform is on 100% of rows (FR1.5). No ticket, fee or advert chrome appears. Acceptance: the row-model tests cover the platform fallback; the visible row count is noted once on the emulator with the NFR1 record.
- **NFR10 Efficiency.** With the window and limit (FR6.3), a request for a busy station does not need to return the whole day.

## Constraints

- Android work is in `apps/local-timetable/android/` (the local timetable app), not the root `android/` app.
- Station Detail is reshaped in place. The existing `station/{crs}` route and its entry points are kept.
- The timetable data covers West Midlands Trains only. Boards for other operators are empty.
- New server and web code is TypeScript under `apps/local-timetable/`. The reader stays outside `server/poc/live-sched`.
- The Android local database uses a destructive migration and also stores the journey log. The board cache is kept outside Room so the migration is not an issue for it. A change to the stations table must not wipe the journey log.
- The release ships on local Docker and the existing hand-deployed AWS stack, with no new environments.
- All changes reach `main` through a squash-merged pull request.

## Assumptions

- The server board payload already carries both arrival and departure times, so Arrivals mode needs no new fields. (Rationale: the web and Android explore boards already project both.)
- The existing service detail endpoint supplies the calling points for an expanded row.
- A usable calling hint may not be available from the board payload; FR2.8 allows omitting it.
- The `Track train` action can use the existing explore route when the service identity is present.
- The loaded timetable is a single service day. The server reads the same cutover as Android from an environment setting (default 04:00), so both agree where the service day ends. This is the human's "configurable" answer extended to the server and is confirmed in design.
- `Toward ★` and `Calling at…` are Departures-only (FR2.2). This is a proposal; the answers did not say what these chips mean in Arrivals mode.
- The board cache is keyed by station and bounded in size. A warm board needs the process to be running and a cached board for that station.

## Out of Scope

- Tickets, adverts, railcard upsells, geographic map and widgets.
- Full live train tracking (release 0.7), smart alerts (0.8), Delay Repay (0.9) and Home/Away commute automation (0.6). The `Alert` action stays a disabled stub.
- Coverage of operators beyond West Midlands Trains.
- Fixing the wrong `BUU` coordinates (kept as a known issue).
- Linters and formatters beyond `.editorconfig`, local secret and dependency scanners, and instrumented or Compose UI tests.
- Closing the AWS origin port, adding token checks to the Node server, or other server security changes.
- A required manual device checklist, and a device TalkBack run.
- The web screen adopting the window and limit, the modes, chips or the cache.
- Matching a pass-only point (a station a train passes without a public call) in `Calling at…`.

## Open Questions

- Which board fields can supply a calling hint without an extra request, and what does the calling-points response return for an expanded row? (Design.)
- How should the window parameters be expressed so that service-day and after-midnight ordering stay correct? (Design.)
- Where is the board cache stored (DataStore, a file, or another store) and how many stations does it keep? (Design.)
- Can the server match a cancelled service for `Calling at…` when it has no identity? (Design.)
- What is the source and licence of `stations.xml`, and where should it be recorded?
