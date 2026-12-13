# User Stories — Release 0.5 "Stations & boards"

Source: the approved `requirements.md` (FR1 to FR10, NFR1 to NFR10) and the story plan answers (three personas, breakdown by epic, MoSCoW, five edge-case rulings accepted). Personas are in `personas.md`. Requirement-to-story coverage and test levels are in `traceability.json`.

## Glossary

| Term | Meaning |
|---|---|
| Board | The list of services at one station, in Departures or Arrivals mode. |
| Effective time | The later of the scheduled and the expected time; the scheduled time when there is no forecast. A train running early therefore keeps its scheduled time, which matches D2 (it shows On time). Used for "upcoming", `Next 60 min`, the strip boundary and the server window and paging key (D14). |
| Upcoming | A service whose effective time for the active mode is at or after now. "Now" is truncated to the minute and compared at whole-minute resolution. |
| Service day | The operating day. It starts at the cutover and runs to the next cutover. Times before the cutover belong to the previous service day. |
| Cutover | The time the service day starts. 04:00 London time by default, configurable at build time on Android and by an environment setting on the server. |
| Saved copy | The on-device copy of the last good default board per station, kept as one file per station outside Room. Also called the board cache in the requirements. |
| Cached / Stale / Live | The three freshness states (rules in US2.1). The words shown to the user are these. Design may refine the wording. |
| Public call | A stop where passengers can board or alight. |
| Jira type | Story for a user-visible change. Task for backend or invisible work (Jira ways of working). A Task blocks the Story it enables. |
| Size | T-shirt size from the developer review: XS under 0.5 day, S 0.5 to 1, M 1 to 2, L 3 to 5, XL over a week. Sizes are set pessimistically: where the review gave a range, the upper size is used (D22). |
| MoSCoW | Must, Should, Could, Won't. |
| Test levels | `[U]` Android JVM unit test. `[C]` server contract test. `[W]` web test. `[F]` shared fixture asserted by each implementation. `[I]` Android UI test (Compose); the runner is chosen in design (D21). `[R]` the one-off emulator record. `[E]` repository, CI or GitHub-setting evidence. `[N]` not verifiable under the team practice; kept as a constraint or a residual risk. |

## Test conventions (apply to every story)

- Time tests use an injected clock and the fixed zone `Europe/London`. Each must also pass with the JVM default zone set to another zone.
- Android verification is by unit tests against a pure state model (UI state, row model, sections list, navigation event). Layout, the TalkBack semantics merge and scroll position cannot be unit-tested and are covered by the UI tests in US5.10 (D21); Room migrations and `BuildConfig.DEBUG` wiring remain residual risks named in the AC that has them.
- Tests use small synthetic fixtures. The real catalogue is used only by the one-off check in US5.5.

## Decisions taken while writing the stories

These are the lead's rulings on gaps the mob found. Each is recorded so the gate can overturn any of them.

| # | Decision |
|---|---|
| D1 | **Row order.** Within a mode, rows are ordered by scheduled time, then destination name, then platform. A delay changes the expected time shown, not the row's place. "Upcoming" and `Next 60 min` use the effective time (D14). Confirmed by the human (Q6 = A). |
| D2 | A train with no live forecast is labelled "Scheduled", never "On time". A train running earlier than booked shows "On time". |
| D3 | The strip is labelled "Earlier" (or "Earlier arrivals" in Arrivals mode), because "Earlier today" is wrong after midnight. |
| D4 | Before the cutover, now belongs to the previous service day. The board shows only what the loaded timetable holds; there is no "tomorrow" divider (Won't Have this release). `Next 60 min` ends at the cutover. |
| D5 | Switching to Arrivals resets an active `Toward ★` or `Calling at…` filter to `All`. Switching back does not restore it. |
| D6 | Favourites become an ordered list (old set loads alphabetically; new pins are most recent). `Toward ★` uses at most the 5 most recent, excludes the board's own station, and makes one request per favourite (the favourite is the second-station parameter), at most 5 per refresh. A comma-separated list is not used. |
| D7 | A saved copy is used only if it was written in the current service day. Anything else is a miss. A corrupt or old-format entry is a miss and is deleted. |
| D8 | Switching mode re-projects the loaded rows. If they do not fill a page for the new mode, one page request is made, and the available rows show meanwhile. The server may gain a `mode` parameter and `hasMore` flags (additive). |
| D9 | **Rows on screen (human ruling).** NFR9's "3 to 6" depends on phone page size and resolution. For now the pass line is at least 3 full rows; the count seen on each test device is noted, and 6 is an expectation on larger screens, not a limit. |
| D10 | Station names are trimmed in the Android mapper (entity to domain), so existing installs are fixed without bumping the asset version and without touching the journey log. |
| D11 | The Nearby peek starts as soon as the closest station is known (it cannot run before the list) and shows the next non-cancelled departure. Its request is a Departures request limited to 3 rows. |
| D12 | On the web, past cancelled rows follow the upcoming-only default and are hidden. Future cancelled rows are shown. |
| D13 | "Neon theme kept" and "LED-style rows" are design constraints, not acceptance checks. |
| D14 | **Paging key (gate ruling, R-03).** The server picks the window and pages rows (`after`, `before`, `limit`) on the effective time. The client uses the same effective time for "upcoming", `Next 60 min` and the strip boundary, so no train is lost or shown twice between the upcoming list, "Show more" pages and strip pages. Rows still display in scheduled order (D1); a delayed train can sit slightly out of order across a page boundary, which the contract documents. |
| D15 | **Clock-change days (gate ruling, R-04).** The inexactness on the two clock-change days is accepted. The shared fixture records the expected values on those days, including the known divergence. |
| D16 | **Peek is not polled (gate ruling, R-07).** The Nearby peek makes one Departures request (limited to 3 rows, windowed to upcoming services) when the closest station becomes known or changes. It does not refresh on a timer. FR4.3 is unchanged. |
| D17 | **Interactions (R-14).** Switching mode keeps `All` and `Next 60 min`, collapses the strip and resets its page count. Returning from `Track train` is a new visit (Departures, `All`, strip collapsed). Strip state is not kept per mode. |
| D18 | **Priorities order delivery, they do not cut scope (human ruling).** Time is not expected to run short, so MoSCoW is not used to drop stories. The pin star and `Toward ★` strings and names are asserted in US3.5 and US3.6 only (R-15), so a story that ships later never leaves a dead control behind. |
| D19 | **Cutover (human ruling).** The service-day cutover is 04:00 and configurable (AC5.2.3). A spike after this release's work completes settles the value and the clock-back night, when 01:00 to 02:00 repeats; that is one hour a year and is not worth effort now (D15). The spike is no longer a step inside US5.2. |
| D20 | **App first (human ruling).** The Android app is the priority. The web board may fall behind the app but must not break: the server changes are additive and a request without new parameters returns today's answer (AC5.2.2), and the web build and existing tests keep passing (AC5.4.3). US5.4, the web catch-up, is Should Have. |
| D21 | **UI tests added (human ruling).** UI tests are in scope (US5.10). This amends the team practice "Android unit tests only, no Robolectric or instrumented tests" and the NFR1 note that the timing record is the only on-device check. The runner (JVM Robolectric or emulator) is chosen in design; if it is an emulator, the practices file and NFR1 are amended then. |
| D22 | **Pessimistic sizes (human ruling).** Where a size was a range it is set to the upper end. Sizes do not need to be tight at this stage. |

## Shared board behaviour (referenced by the stories)

1. Status is never conveyed by colour alone (words are always present).
2. Every tappable control is at least 48 dp. Status text and strip colours read at 4.5:1 contrast or better on the dark canvas (unit-tested on the colour tokens, AC1.1.8).
3. A refresh, a late-arriving chip or a peek never moves the row the user is touching.
4. Opening a station starts in Departures, `All`, the strip collapsed, scrolled to the top. Mode and filter are kept through refresh while the user stays on the station.
5. Every error or empty message says what happened and offers one action (Try again, Clear filter, Show all, Search).
6. No empty-state message shows while a load is running. A saved copy never hides that it is a saved copy.

## Epics

| Epic | Jira epic name | Stories |
|---|---|---|
| 1 | Board-first Station page (dense rows) | US1.1 to US1.4 |
| 2 | Live board freshness & disruption | US2.1 to US2.3 |
| 3 | Board modes, filters & row depth | US3.1 to US3.8 |
| 4 | Nearby walk-up polish | US4.1, US4.2 |
| 5 | Release 0.5 enablers: server, web, catalogue, UI tests & instrumentation | US5.1 to US5.10 |

Epics 1 to 4 match the Confluence epics page. Epic 5 is specific to release 0.5: it holds the enabling work (server, web, catalogue, UI tests, guardrails) that this release's Stories need, not a standing platform layer. It is added to the Confluence epics page with the story mapping.

## Epic 1 Board-first Station page (dense rows)

### US1.1 Board-first layout with station info demoted

**As** Alex, **I want** a station to open on its board, not its address, **so that** I see the next trains without scrolling or tapping.

- Persona: P1. Priority: Must Have. Jira: Story. Size: M. Requirements: FR1.1, FR1.2, FR1.9, FR1.10, FR4.4, NFR9.
- This story is a layout contract. It delivers the header, the overflow bottom sheet and reserved slots for the mode control, chips, freshness line, disruption chip and the row list. Each of those controls is filled by its own story.
- **AC1.1.1** *Given* entry events from Nearby, Search and the Home station tap for `BHM`, *when* each is handled, *then* each produces the same navigation request `station/BHM` from one route builder and there is exactly one board destination. `[U]` Residual: navigation graph wiring.
- **AC1.1.2** *Given* a board screen state, *then* its ordered sections are Header, ModeControl, Chips, Freshness, DisruptionChip (only when present), Rows; the header model has station name, CRS, distance (omitted, not "0 m", when no good fix), a pin star slot (its behaviour is US3.5), overflow menu and refresh. `[U]` Residual: pixel order.
- **AC1.1.3** *Given* a fresh board state, *then* it has no address, accessibility or map-link field, and *when* "Station info" is chosen from the overflow menu, *then* the sheet model holds those three fields. `[U]`
- **AC1.1.4** *Given* the app's string resources and the board and Nearby UI models, *then* none contains `ticket`, `fare`, `advert`, `railcard` or `upgrade`. `[U]` (proxy; the rest is a design constraint)
- **AC1.1.5** *Given* a station with at least 3 services shown, *when* the board first appears on the emulator's default phone with no strip or chip expanded, *then* at least 3 full rows are visible without scrolling and the count is noted in the NFR1 record. `[R]`
- **AC1.1.6** *Given* a lower-case or unknown code (`bhm`, `ZZZ`), *then* `bhm` is normalised to `BHM` and `ZZZ` shows "Station not found" with no request and no crash. `[U]`
- **AC1.1.7** *Given* every tappable control on the board, *then* its touch target is at least 48 dp. `[U]` on the dimension constants. Residual: rendered size.
- **AC1.1.8** *Given* the board colour tokens (On time cyan, Delayed amber, Cancelled magenta, text on the dark canvas), *then* each status colour and the text colour reach 4.5:1 contrast on the canvas colour (luminance arithmetic), and the strip width constant equals the value in FR1.3. `[U]`
- Dependencies: none. Constraint (not an AC): the existing neon theme (dark canvas, cyan accent) is kept and rows read as LED-style lines, not cards.

### US1.2 Dense rows with booked and expected time, platform and status

**As** Alex, **I want** each train in one dense row showing booked time, expected time, platform and status, **so that** I can tell at a glance whether to hurry.

- Persona: P1. Priority: Must Have. Jira: Story. Size: M (after US5.3). Requirements: FR1.3 to FR1.7, FR9.1, NFR9.
- **AC1.2.1** *Given* a Departures row, *then* the row model exposes two lines: line one has scheduled time, expected time with the delay figure (`+N`), destination and platform; line two has the operator and the status word (`On time`, `Delayed`, `Scheduled` or `Cancelled`). The delay figure is on line one only and the status word on line two only, so nothing is shown twice. `[U]` (Arrivals content is in US3.1.)
- **AC1.2.2** *Given* a service with scheduled 18:42 and expected 18:42, *then* both times are present and separate in the row. A service with no expected time shows the scheduled time only and the word "Scheduled", never "On time". `[U]`
- **AC1.2.3** *Given* a platform that is null, empty or whitespace, *then* the row shows "—". *Given* `4`, `1A` or `10B`, *then* it is shown unchanged. `[U]`
- **AC1.2.4** *Given* delay arithmetic across midnight, *then* scheduled 23:58 and expected 00:03 is +5; scheduled 00:02 and expected 23:59 is not delayed (it shows `On time`); equal times show `On time`. Delayed means at least 1 minute later. A gap of more than 12 hours between the two clock times is read as a midnight wrap. `[U]` `[F]`
- **AC1.2.5** *Given* the statuses, *then* On time maps to cyan, Delayed to amber, Cancelled to magenta, amber is not magenta, and each status has a non-empty text label. `[U]`
- **AC1.2.6** *Given* a cancelled or deactivated service (the existing deactivated field), *then* the row is marked cancelled with a magenta strip and a struck-through destination, and the row model sets `isCancelled`. `[U]` Residual: strike rendering.
- **AC1.2.7** *Given* a cancelled service whose time is before now, in Departures, Arrivals and `Next 60 min`, *when* the projector, the server mapper and the web mapper run over the same fixture, *then* it is not dropped. On Android it appears in the earlier partition and never in the upcoming one; on the web it is hidden (D12); the fixture `scope` field carries each expectation. `[U]` `[F]`
- **AC1.2.8** *Given* a destination or origin CRS, *then* the row shows the trimmed catalogue name, or the CRS code when not in the catalogue; never blank. `[U]`
- **AC1.2.9** *Given* two rows with the same time, *then* order is by scheduled time, then destination name, then platform. Each row has a key that is stable across refreshes: the service identity when present, else `scheduledTime|destinationCrs|originCrs|n`. `[U]`
- Dependencies: Task US5.1 (clean calls), Task US5.3 (board domain), Task US5.9 (shared fixture).

### US1.3 One spoken phrase per row

**As** Alex using TalkBack, **I want** each row read as one phrase, **so that** I can move down the board one train at a time.

- Persona: P1. Priority: Must Have. Jira: Story. Size: S. Requirements: FR1.8, NFR2.
- **AC1.3.1** *Given* a row model, *then* it exposes exactly one `spokenPhrase` and no per-element descriptions. `[U]` Residual: the semantics merge into one focus stop.
- **AC1.3.2** *Given* each case, *then* the phrase is exactly: on time `18:42 to Birmingham New Street, platform 4, on time`; one minute late `…, one minute late`; two minutes late `…, two minutes late`; no platform `…, platform not known, …`; cancelled `18:42 to Birmingham New Street, cancelled`; Arrivals `18:42 from Wolverhampton, platform 2, on time`; no forecast `…, platform 4, scheduled`. `[U]`
- **AC1.3.3** *Given* any phrase, *then* it never contains "—", `null` or `NaN`, and uses "minute" for exactly one. `[U]`
- **AC1.3.4** *Given* every status value, *then* it maps to a non-empty spoken fragment, so status is never colour alone. `[U]`
- **AC1.3.5** *Given* the mode control, a chip, the pin star and an expandable row, *then* each has an accessible name and state (for example "Departures, selected"; "Next 60 minutes"; "collapsed"). The names for the pin star and `Toward ★` are asserted in US3.5 and US3.6. `[U]`
- **AC1.3.6** *Given* a 15-second refresh, *then* it does not move TalkBack focus. A change to Stale or back to Live is announced once. `[U]` on the announcement events. Residual: platform focus behaviour.
- Dependencies: US1.2.

### US1.4 Loading, error and empty states

**As** Alex, **I want** a clear message when a board has no rows, **so that** I know whether it is loading, failed, has no data, or has no more trains.

- Persona: P1. Priority: Must Have. Jira: Story. Size: S. Requirements: FR3.3, FR3.4, FR3.7, FR8.1, FR8.2.
- Alex often opens a station outside West Midlands Trains coverage (only about 7% of stations have data), so "no data" is a first-class path.
- **AC1.4.1** *Given* the precedence Loading, FirstLoadError, NotReady, Rows, NoData, NoMoreToday, *then* exactly one of them shows for any state and a message never shows while a load is running. `[U]`
- **AC1.4.2** *Given* no saved copy and a load in progress, *then* the board shows placeholder rows, with the header and controls usable, and no empty message; after 5 seconds the freshness line says "Still loading…". `[U]`
- **AC1.4.3** *Given* no saved copy and a failed load, *then* the board shows "Couldn't load the board. Check your connection." with Try again, not a blank screen and not an empty message. `[U]`
- **AC1.4.4** *Given* a successful response with zero rows for the station, *then* the message says the timetable covers West Midlands Trains only, offers Search stations, and the mode control, chips and freshness line are hidden. A failure or a not-ready reason never shows this message. `[U]`
- **AC1.4.5** *Given* a station with data and no upcoming rows in the active mode and no filter, *then* the message is "No more departures today" or "No more arrivals today", mentions the other mode if it still has upcoming trains, and the Earlier strip stays available. A row at exactly now counts as upcoming; cancelled upcoming rows count as rows. `[U]`
- **AC1.4.6** *Given* a not-ready reason (`missing`, `deleted`, `locked`, `older-schema`) and no good board, *then* the message is "Timetable is being updated. Try again in a moment." with Try again. With a good board on screen, the board stays and the freshness is Stale. `[U]`
- **AC1.4.7** *Given* Nearby and Search for a station with no board data, *then* both still list it (characterisation). `[U]`
- **AC1.4.8** *Given* no network, *then* Search still lists and filters stations from the catalogue (Search is local). `[U]`
- Dependencies: Task US5.3 (the empty-state classifier). The "no match" empty state is in US3.2.

## Epic 2 Live board freshness & disruption

### US2.1 Board refreshes itself and shows how fresh it is

**As** Alex, **I want** the board to refresh on its own and tell me how old it is, **so that** I can trust it and never see a blank screen.

- Persona: P1. Priority: Must Have. Jira: Story. Size: M. Requirements: FR3.1 to FR3.4, FR2.11, NFR3.
- **AC2.1.1** *Given* the screen is in the foreground with virtual time, *then* a refresh starts about every 15 seconds (15 plus or minus 3), and with the screen not visible for 120 seconds there are no repository calls. `[U]`
- **AC2.1.2** *Given* a refresh is in flight, *then* no second refresh starts; the next tick is skipped. A tick never waits on a full timetable load-gate cycle: a failed tick reports Stale and the next tick retries. `[U]`
- **AC2.1.3** *Given* source and age, *then* the state is chosen by the first rule that applies: Cached (from the saved copy, no live refresh completed yet), Stale (last refresh failed or age over 90 seconds), else Live. Exactly 90 seconds is Live; 90 seconds and 1 ms is Stale. Age counts from receipt on the device for live boards and from the stored write time for saved copies. `[U]`
- **AC2.1.4** *Given* a saved copy whose first live refresh fails, *then* the state is Stale (not Cached) and the rows stay; the next success gives Live. `[U]`
- **AC2.1.5** *Given* a failed refresh, *then* the last good board stays with its age; a not-ready reason counts as a failed refresh and polling continues. `[U]`
- **AC2.1.6** *Given* depth 20, two expanded rows, the strip expanded three pages back, and an active mode and filter, *when* a new board arrives, *then* all are unchanged; a row whose key is gone is dropped silently. The refresh asks for at least the loaded rows. `[U]` Residual: scroll position (row keys are stable per AC1.2.9). This AC covers the refresh mechanics; US3.1, US3.4 and US3.7 each add their own preserved-across-refresh case.
- **AC2.1.7** *Given* the screen returns to the foreground after more than 15 seconds, *then* one refresh starts at once and the freshness state follows AC2.1.3 (a gap under 90 seconds is still Live; over 90 seconds is Stale). The header refresh control starts exactly one refresh and restarts the timer. `[U]`
- **AC2.1.8** *Given* age text, *then* under 60 seconds reads "Ns ago", then "N min ago", then "N h ago" past 60 minutes; a negative age (clock moved back) is clamped to 0. `[U]`
- **AC2.1.9** *Given* the last good payload and no network, *then* rows are re-evaluated against the clock at least once a minute, so a train whose time has passed moves out of upcoming. `[U]`
- Dependencies: none. US2.2 flips the `fromCache` input.

### US2.2 Board opens instantly from the saved copy

**As** Alex, **I want** a station I opened before to appear straight away, **so that** I am not waiting on the network.

- Persona: P1. Priority: Must Have. Jira: Story. Size: M. Requirements: FR3.6, NFR1, NFR3, NFR5, NFR7.
- **AC2.2.1** *Given* a successful live response for the default page (Departures mode, `All`, no window, no second station, first page of 10 rows), *then* it is written as the saved copy for that station. Filtered responses, Arrivals responses, deeper pages after "Show more", earlier-strip pages and the Nearby peek are never written; a failure or a not-ready response never overwrites a good copy; an empty successful response does. `[U]`
- **AC2.2.2** *Given* a saved copy and a repository that suspends, *then* the state is `Board(Cached)` and the repository was called once, both before the repository completes. With no copy the state is Loading. `[U]`
- **AC2.2.3** *Given* a copy written before the last cutover, a corrupt or truncated copy, or one in an old format, *then* it is a miss and is deleted, with no crash. The storage format has a version constant. `[U]`
- **AC2.2.4** *Given* a copy opened now, *then* its rows are evaluated against the current time, so a train that has already left is not listed as upcoming. `[U]`
- **AC2.2.5** *Given* N+1 distinct stations, where N is a constant recorded in design, *then* the least recently used is evicted, opening an old station refreshes its recency, and re-writing the same station never grows the count. `[U]`
- **AC2.2.6** *Given* the cache class and the wiring, *then* it takes a storage directory and has no Room dependency, the directory is not inside the Room database directory, and the stored entry holds only the server payload fields (no location). `[U]` Residual: the Room destructive migration cannot be run in a unit test.
- **AC2.2.7** *Given* the emulator's default phone and at least 5 warm taps, *then* the median time from tapping a station to the first board on screen is 1 second or less, taken from `BoardTiming` and recorded once in the test report with the AVD, API level and Logcat excerpt. Cold numbers are recorded for information. `[R]`
- Dependencies: Task US5.3 (raw board and repository), Task US5.6 (timing helper).
- Design note: one JSON file per station under the app files directory, written atomically, schema-versioned.

### US2.3 Dismissible disruption chip

**As** Alex, **I want** a thin chip when something is disrupting this station, **so that** I notice it without a national banner.

- Persona: P1. Priority: Could Have. Jira: Story. Size: S. Requirements: FR3.5.
- **AC2.3.1** *Given* the existing disruption derivation (named and pinned by a characterisation test first), *when* it finds a disruption affecting this station, *then* the chip shows a one-line summary "Disruption affecting <station>"; otherwise there is no chip section. `[U]`
- **AC2.3.2** *Given* the chip is dismissed with its close control, *then* it stays dismissed for that station until the app process ends, does not hide the chip at other stations, and does not return for a different disruption at that station. A new process shows it again. `[U]`
- **AC2.3.3** *Given* a chip that appears during a visit, *then* the first visible row keeps its place. `[U]` on the scroll anchor. Residual: rendering.
- Dependencies: US1.1.

## Epic 3 Board modes, filters & row depth

### US3.1 Switch between Departures and Arrivals

**As** Sam, **I want** to switch between departures and arrivals, **so that** I can see who is leaving or who is coming in.

- Persona: P2. Priority: Must Have. Jira: Story. Size: S. Requirements: FR2.1, FR2.1a, FR1.3.
- **AC3.1.1** *Given* the data rule that a call is a departure when it has a scheduled or expected departure time and an arrival when it has an arrival time, *then* for a fixture with a start-here, an end-here, a through, a loop (calls here twice) and cancelled start and end services, Departures lists only departures and Arrivals only arrivals, with the expected rows per mode. `[U]` `[F]`
- **AC3.1.2** *Given* an Arrivals row, *then* line one has the arrival time, expected time with delay, the origin ("from …") and the platform, and "upcoming" uses the effective arrival time while ordering uses the scheduled arrival time. `[U]`
- **AC3.1.3** *Given* loaded rows that already fill a page for the other mode, *when* the mode is switched, *then* no request is made and the list shows at once at the top. Otherwise one page request is made and the available rows show meanwhile. `[U]`
- **AC3.1.4** *Given* a new board, *then* it opens in Departures with `All`; the mode survives a refresh and is not kept across app restarts. `[U]`
- **AC3.1.5** *Given* `Toward ★` or `Calling at X` is active, *when* the mode becomes Arrivals, *then* the filter resets to `All`, the two chips are dimmed with "Departures only", and the selection is discarded; switching back does not restore it. `[U]`
- **AC3.1.6** *Given* now is 18:42:30, *then* an 18:42 service is upcoming; at 18:43:00 it is not; scheduled 18:30 and expected 18:50 at 18:45 is upcoming. `[U]` `[F]`
- **AC3.1.7** *Given* a station that only starts services, *then* Arrivals says "No more arrivals today", not a generic message. `[U]`
- **AC3.1.8** *Given* `Next 60 min` is active and the mode is switched, *then* the chip stays; the strip collapses and its page count resets; and the loaded mode, chip and depth survive the next refresh. `[U]`
- Dependencies: Tasks US5.2 (window), US5.8 (mode parameter), US5.3, US5.9 (shared fixture), US1.2.

### US3.2 Filter chips and row depth

**As** Sam, **I want** to filter the board and load more rows, **so that** I see only trains that matter.

- Persona: P2 (the default 10 rows and "Show more" also serve P1). Priority: Must Have. Jira: Story. Size: M. Requirements: FR2.2, FR2.3, FR2.6, FR2.7a, FR3.7.
- The `Toward ★` chip joins the row when US3.6 ships; `Calling at…` is US3.3.
- **AC3.2.1** *Given* the chips, *then* one is active at a time, `All` is the default, tapping the active chip is a no-op, and the filter is kept through refresh and reset when leaving the station. `[U]`
- **AC3.2.2** *Given* 25 upcoming services, *then* `All` shows 10; with 6 it shows 6 and no "Show more"; "Show more" adds 10 and disappears when no more exist. Cancelled upcoming services count toward the 10. Three services sharing one time that straddle the boundary neither duplicate nor drop, and a delayed train that crosses a page boundary appears once (AC5.2.4). `[U]` `[C]`
- **AC3.2.3** *Given* `Next 60 min`, *then* it keeps services from now to now plus 60 minutes inclusive (now+59 in, now+60 in, now+61 out) in service-day order, ends at the cutover when before it, and has no row cap and no "Show more". A station with 25 trains in 60 minutes shows 25. `[U]` `[F]`
- **AC3.2.4** *Given* a filter that needs a new request, *then* the list shows placeholder rows while loading and not an empty message. `[U]`
- **AC3.2.5** *Given* an active filter with no matching rows, *then* the message is per filter ("No trains in the next 60 minutes." with Show all; "No trains toward your pinned stations." with Show all (when US3.6 ships); "No trains from here stop at <X>. Only trains that stop there are shown." with Clear filter), never "No more today". `[U]`
- **AC3.2.6** *Given* a "Show more" request and the earlier strip, *then* both also work while `Toward ★` or `Calling at…` is active and apply to the filtered list. `[U]`
- Dependencies: US1.1, US1.2, Tasks US5.2 (window, limit), US5.3, US5.9 (shared fixture).

### US3.3 Filter by a station the train calls at

**As** Sam, **I want** to filter to trains that call at a chosen station, **so that** I only see trains going my way.

- Persona: P2. Priority: Must Have. Jira: Story. Size: M. Requirements: FR2.5, FR6.4.
- **AC3.3.1** *Given* `Calling at…` is tapped, *then* station search opens; after a pick the chip reads "Calling at <Station>" with a close mark; backing out of search leaves the previous filter. Picking this station itself is refused; picking a station with no data gives the no-match message. `[U]`
- **AC3.3.2** *Given* train A calls at X after this station, B ends at X, C calls at X before this station, and D passes X without a public call, *then* A and B are listed and C and D are not. `[U]` `[C]`
- **AC3.3.3** *Given* an active choice, *then* it persists across refreshes and clears on leaving the screen. A visible control clears it. `[U]`
- **AC3.3.4** *Given* the search picker used from the board, *then* it returns the chosen station through a result contract and does not change the existing search behaviour elsewhere. `[U]`
- Dependencies: US3.2, Tasks US5.2, US5.8 (calling-order filter).

### US3.4 Earlier strip across midnight

**As** Sam, **I want** to scroll back to trains that already left, **so that** I can tell whether I missed one or it was cancelled.

- Persona: P2. Priority: Must Have. Jira: Story. Size: M (client). Requirements: FR2.7, FR2.10, FR6.3, FR6.5.
- **AC3.4.1** *Given* a train due at 18:42 that was cancelled, *when* the strip is opened at 18:50, *then* it is listed as Cancelled, in the strip only (also in Arrivals). `[U]`
- **AC3.4.2** *Given* the board opens, *then* the strip is collapsed; the label is "Earlier" ("Earlier arrivals" in Arrivals); collapsed it reads "Earlier · N trains". `[U]`
- **AC3.4.3** *Given* the strip is expanded, *then* it shows services whose time for the active mode is before now, 60 minutes per page, pages `[now−60k, now−60(k−1))` so none appears twice or also in the upcoming list; "Show earlier" loads the next page. The upcoming rows stay in view below a "Now" divider. `[U]` `[C]`
- **AC3.4.4** *Given* an empty hour with earlier services beyond it, *then* the control stays and the next press loads the next hour. At the cutover with no more rows, the control is replaced by "Start of today's timetable". `[U]`
- **AC3.4.5** *Given* the cutover is 04:00 or a different configured value, *then* "Show earlier" stops at it in both cases. `[U]` `[F]`
- **AC3.4.6** *Given* now is 23:50, *then* `Next 60 min` includes 00:10 and 00:50, excludes 00:51 and 23:45, and a 00:10 service sorts after a 23:55 service; a string sort of `"0010" < "2355"` is never used. `[U]` `[F]`
- **AC3.4.7** *Given* now is 00:20, *then* the strip lists departures from 23:xx of the same service day. *Given* now is 03:30, then 03:40 and 03:55 are upcoming, 23:10 and 01:00 are in the strip, and the strip's start is the previous 04:00; at 04:00:00 the new service day starts and 03:55 is not listed. `[U]` `[F]`
- **AC3.4.8** *Given* the clock change days (last Sunday of March and of October), *then* the shared fixture records the expected values for `Next 60 min` and the strip, including the known divergence accepted in D15 and AC5.3.2. `[U]` `[F]`
- **AC3.4.9** *Given* a refresh, *then* the strip is re-requested with the same page count and a failed refresh keeps the loaded strip rows. `[U]`
- Dependencies: Tasks US5.2 (window parameters, service-day order), US5.3 (London clock) and US5.9 (shared fixture).

### US3.5 Pin a station

**As** Sam, **I want** to pin favourite stations with a star, **so that** my usual stations are one tap away.

- Persona: P2. Priority: Should Have. Jira: Story. Size: S. Requirements: FR5.1, FR5.2.
- **AC3.5.1** *Given* a station in the favourites store, *then* the header star is filled; otherwise an outline. Tapping toggles at once and updates the store once. A short message says "Pinned <station>" or "Removed <station> from pins". The star has the accessible name "Pin <station>" or "Unpin <station>" with its state. `[U]`
- **AC3.5.2** *Given* an old favourites set with no order, *then* all load with no loss in alphabetical order; a new pin is the most recent. The existing store is extended; no second store is added. `[U]`
- **AC3.5.3** *Given* favourites, *then* nothing about them is uploaded: no request body and no request carries more than one favourite. `[U]` (MockWebServer)
- Dependencies: US1.1.

### US3.6 Filter trains toward favourites

**As** Sam, **I want** a `Toward ★` chip, **so that** I only see trains heading to my pinned stations.

- Persona: P2. Priority: Should Have. Jira: Story. Size: M. Requirements: FR2.4, FR5.3.
- **AC3.6.1** *Given* no favourite other than this station, *then* the chip is dimmed and tapping it says "Pin a station with the star to use this"; its accessible name is "Toward favourites, unavailable: pin a station first". `[U]`
- **AC3.6.2** *Given* 6 favourites, *then* the 5 most recent are used, this station is excluded, and unpinning one brings the sixth in at the next refresh; if more than 5 exist the board says "Showing trains toward your 5 latest pins". `[U]`
- **AC3.6.3** *Given* a train that calls at two favourites, *then* it is shown once (de-duplicated by identity, or by the AC1.2.9 key), in service-day order; the first 10 of the merge equal the first 10 of the union. `[U]`
- **AC3.6.4** *Given* one favourite request fails, *then* the other results show with a note "1 pinned station couldn't be checked" and the state is Stale; if all fail it is a failed refresh and the last good board stays. `[U]`
- **AC3.6.5** *Given* the poll fires, *then* the same favourite requests are re-issued: one request per favourite, at most 5 per refresh, each limited by the window and limit parameters. `[U]`
- Dependencies: US3.2, US3.5, Tasks US5.2, US5.8.

### US3.7 Expand a row for calling points

**As** Sam, **I want** to tap a row to see its calling points, **so that** I know where the train stops.

- Persona: P2. Priority: Should Have. Jira: Story. Size: M. Requirements: FR2.9.
- **AC3.7.1** *Given* a row with a service identity, *when* tapped, *then* the calling points show with booked and expected times, marking this station and dimming stops already passed (and the `Calling at` station when active); a second tap collapses it with no request; several rows can be open. `[U]`
- **AC3.7.2** *Given* the calling points load, *then* the area shows "Loading stops…", and on failure (including 404) "Couldn't load stops" with Try again; the board is unchanged; a second tap while loading makes no second request. `[U]`
- **AC3.7.3** *Given* a row without a service identity (cancelled), *then* it has no chevron, does not expand, and `Track train` is disabled. `[U]`
- **AC3.7.4** *Given* an expanded row, *then* `Track train` produces the existing explore route with its arguments, and `Alert` is disabled with the label "Coming soon" and does nothing. `[U]`
- **AC3.7.5** *Given* a refresh, *then* expanded rows stay and their loaded calling points are not re-fetched. If an expanded train becomes cancelled, its row collapses and shows Cancelled. `[U]`
- **AC3.7.6** *Given* the user returns from `Track train`, *then* the board is a new visit (Departures, `All`, strip collapsed, no row expanded). `[U]`
- Dependencies: US1.2.

### US3.8 Calling hint on the second line

**As** Sam, **I want** a short "via …" hint on each row, **so that** I can spot my route without expanding.

- Persona: P2. Priority: Could Have. Jira: Story. Size: S (spike first). Requirements: FR2.8.
- **AC3.8.1** *Given* a fixture where the board data has the needed field, *then* `callingHint(row)` returns "via A, B" with at most 3 stops, truncated deterministically; with the field absent it returns null and no service-detail request is made. `[U]`
- **AC3.8.2** *Given* Arrivals, *then* the hint shows the stops it came through or is omitted. `[U]`
- Dependencies: US1.2. Open design point: which board fields can supply the hint.

## Epic 4 Nearby walk-up polish

### US4.1 "You're here" on Nearby and the board header

**As** Alex, **I want** Nearby to tell me when I am at a station, **so that** I can open its board in one tap.

- Persona: P1. Priority: Must Have. Jira: Story. Size: S. Requirements: FR4.1, FR4.2, FR4.4, NFR3, NFR7.
- **AC4.1.1** *Given* a fake catalogue, a fake location and a client that throws on any call, *then* the Nearby list still comes out. Permission denied, location services off, and approximate-only permission each keep the current call-to-action or state. `[U]`
- **AC4.1.2** *Given* a closest station, *then* it shows its distance (metres under 1 km, one decimal in km above); with two equally close stations the tie is broken deterministically. `[U]`
- **AC4.1.3** *Given* distance and accuracy, *then* "You're here" shows only for the single closest station at 200.0 m or less with accuracy 100.0 m or better (200.1 m and 100.1 m do not), and not with no accuracy value or a fix older than 2 minutes. Two stations within 200 m: only the closest. `[U]`
- **AC4.1.4** *Given* the board header, *then* the subtitle is `CRS · distance · You're here` only for that closest station; opening the second-closest from Search shows distance without it; with no fix or permission it shows the CRS only. `[U]` (verified after US1.1)
- **AC4.1.5** *Given* the app makes board requests, *then* no request carries latitude, longitude, accuracy or distance. `[U]` (MockWebServer)
- Dependencies: US1.1 (header).

### US4.2 Next-departure peek on the closest Nearby card

**As** Alex, **I want** a one-line next train on the closest card, **so that** I know the next departure before opening the board.

- Persona: P1. Priority: Could Have. Jira: Story. Size: S. Requirements: FR4.3.
- **AC4.2.1** *Given* the closest station is known, *then* one Departures board request limited to 3 rows and windowed to upcoming services (so cancelled past rows cannot fill the three) starts for it, the list is never delayed by it, and location updates that keep the same closest station do not re-request. A change of closest station cancels the old request and starts one. `[U]`
- **AC4.2.2** *Given* the board answer, *then* the peek shows the time, destination and platform of the next non-cancelled departure with `+N` if delayed; if every upcoming row is cancelled, none exist, or the station has no data, the peek is omitted. `[U]`
- **AC4.2.3** *Given* the user leaves the screen, *then* the request is cancelled. `[U]`
- **AC4.2.4** *Given* a request failure, *then* the peek is omitted and nothing else changes. `[U]`
- **AC4.2.5** *Given* Nearby stays open with the same closest station for several minutes of virtual time, *then* no further peek request is made; a new request starts only when the closest station changes or the screen is reopened (D16). `[U]`
- Dependencies: US4.1, Tasks US5.3, US5.2 (limit), US5.8 (mode).

## Epic 5 Release 0.5 enablers: server, web, catalogue, UI tests & instrumentation

Epic 5 stories are Jira Tasks. Each names the user outcome it enables.

### US5.1 Server returns only real calls, with a written contract

**As** Dev, **I want** `/board` to return only public calls and a documented shape, **so that** clients stop showing operational stops and drifting from the server.

- Persona: P3. Priority: Must Have. Jira: Task (blocks US1.2, US5.2). Size: S. Requirements: FR6.1, FR6.2, FR6.6, NFR4, NFR5. Outcome: Alex sees only trains that really stop here.
- **AC5.1.1** *Given* one synthetic `.mca` fixture with an operational location, a pass-through, a stop with a public time, a stop with activities but no public time, an origin and a terminus, *then* the response lists only calls with a public arrival or departure time. `[C]`
- **AC5.1.2** *Given* the contract file `docs/kdd/` entry (glossary first) and one golden JSON response, *then* the server output equals it, the web parser accepts it and the Kotlin client decodes it, including the empty case, each `503 {reason}` and `400 {error}`; added fields are additive only. `[C]` `[W]` `[U]`
- **AC5.1.3** *Given* the pre-change response for a fixed fixture, *then* all old fields are unchanged. The service identity is an absent key for cancelled services. `[C]`
- **AC5.1.4** *Given* each 503 reason (`missing`, `deleted`, `locked`, `older-schema`), *then* the body is `{reason}`, and the Kotlin, web and server tests read one shared list of reasons. `[C]` `[F]`
- **AC5.1.5** *Given* a set of requests including every error path, *then* the fixture file's SHA-256 is identical before and after, a missing file is not created, and no source file imports `schedule_poc`. A route inventory test shows any new route is `GET`. `[C]` `[E]`
- Dependencies: none.

### US5.2 Server window, limit, paging key and service-day order

**As** Dev, **I want** `/board` to accept a window and a limit on one paging key, with service-day order, **so that** busy stations send less and midnight sorts correctly.

- Persona: P3. Priority: Must Have. Jira: Task (blocks US3.1 to US3.4, US3.6, US4.2, US5.8). Size: L. Requirements: FR6.3, FR6.5, NFR4, NFR10. Outcome: Sam can page forward and back and gets the right order across midnight.
- The run dates the loaded timetable holds are not checked in this story. A spike after this release's work settles them (D19); until then the wording is "services present in the loaded timetable".
- **AC5.2.1** *Given* the parameter table, *then* each of these is tested: valid `after`, valid `before`, both, `after` later than `before`, bad times (`2460`, `24:00`, `abc`, empty), `limit` of 0, -1, 1.5, `abc` and over the cap, an unknown CRS. Every invalid case is 400 `{error}`; `after` is inclusive and `before` is exclusive, both on the effective time (D14); the contract states this; parameter validation runs before the 503 check. `[C]`
- **AC5.2.2** *Given* a fixture of 300 calls, *then* `limit=10` returns 10 rows and a much smaller body than unbounded, and a request without parameters equals today's. `[C]`
- **AC5.2.3** *Given* the cutover environment setting (D19), *then* unset gives 04:00; `03:00` is used; an invalid value (`25:00`, `abc`, empty) is refused at start-up or falls back with a logged warning (decided in design); the same shared cases run with two cutovers. `[C]` `[F]`
- **AC5.2.4** *Given* a train scheduled 18:30 and expected 18:50 and now 18:45, and pages whose boundary falls between 18:45 and 18:55, *then* it appears in exactly one page, at its effective time 18:50, and never in the strip. *Given* a train scheduled 18:45 and expected 18:40 (early), *then* its effective time is 18:45. Loss or duplication across the now boundary and across page boundaries fails the test. `[C]` `[F]`
- Dependencies: Task US5.1, Task US5.9 (shared fixture).

### US5.8 Server mode flag and calling-order filter

**As** Dev, **I want** `/board` to take a mode and to apply the second-station filter before the limit, **so that** Departures, Arrivals and `Calling at…` pages are full and correct.

- Persona: P3. Priority: Must Have. Jira: Task (blocks US3.1, US3.3, US3.6, US4.2). Size: M. Requirements: FR2.1, FR2.1a, FR6.4, NFR4, NFR10. Outcome: Sam sees full, correct pages in each mode and filter.
- **AC5.8.1** *Given* a `mode` of departures or arrivals, *then* it applies before the limit, the response says whether more rows exist before and after (additive flags), and a request without the new parameters behaves exactly as today. `[C]`
- **AC5.8.2** *Given* the limit and a second-station filter, *then* the limit applies after the filter and the window, and a filtered page is full when more matches exist. `[C]`
- **AC5.8.3** *Given* calling-order matching, *then* a train 23:50 here and 00:20 at X is matched; the same train with X before here is not; a loop that calls here twice with X between is matched once per qualifying call; a cancelled service is matched when its calling points exist and otherwise left out of filtered results; `/pair` is unchanged. `[C]`
- Dependencies: Task US5.2, Task US5.9 (shared fixture).

### US5.3 Android board domain and repository

**As** Dev, **I want** the Android board built on the raw server answer with service-day logic and a London clock, **so that** modes, the cache, filters and the strip can re-project against the clock.

- Persona: P3. Priority: Must Have. Jira: Task (blocks US1.2, US1.4, US2.2, US3.1, US3.2, US3.4, US4.2, US5.10). Size: L. Requirements: FR1.4, FR1.6, FR2.1a, FR2.10, NFR6. Outcome: Alex and Sam see consistent rows in every mode.
- **AC5.3.1** *Given* the domain module tests, *then* they assert: scheduled and expected kept separate; strict modes; the service-day sort key; the upcoming test on the effective time; cancelled rows retained; the empty-state classifier; stable row keys; and no UI file changed. `[U]`
- **AC5.3.2** *Given* `serviceDayKey(boardTime, cutover)`, *then* it is a pure function, tested from the shared fixture; the clock-change nights are an accepted inexactness (D15) stated in the contract and recorded in the fixture. `[U]` `[F]`
- **AC5.3.3** *Given* the repository, *then* it exposes a raw-board call, and Home and the refresh worker keep working on the old call (characterisation test). The silent drops (blank place code, missing sort time) are removed. `[U]`
- **AC5.3.4** *Given* any "now", *then* it comes from an injected London clock, and each time test also passes with another JVM default zone. `[U]`
- Dependencies: Task US5.9 (shared fixture).

### US5.4 Web board fixes

**As** Dev, **I want** the web board to keep cancelled rows and show upcoming services, **so that** the web screen tells the same story as the phone.

- Persona: P3. Priority: Should Have. Jira: Task. Size: M. Requirements: FR7.1, NFR6. Outcome: the web screen tells the same story as the phone.
- **AC5.4.1** *Given* the web board, *then* a future cancelled row is shown, a past cancelled row follows the upcoming-only default and is hidden, and no request carries a window or limit parameter. `[W]`
- **AC5.4.2** *Given* the shared fixture (US5.9), *then* the web mapper asserts every case whose scope names `web`, and any skipped case states why. `[W]` `[F]`
- **AC5.4.3** *Given* the server changes of US5.2 and US5.8 (new optional parameters, `mode`, `hasMore`), *then* the existing web board and its existing tests pass unchanged and the web type-check passes, whether or not AC5.4.1 and AC5.4.2 have landed (D20). `[W]` `[E]`
- Dependencies: Task US5.9 (shared fixture). Lowest priority of the Epic 5 Tasks; it may land after the app (D20).

### US5.9 Shared board fixture

**As** Dev, **I want** one shared fixture of board cases that server, Android and web all assert, **so that** the three copies of the board logic cannot drift.

- Persona: P3. Priority: Must Have. Jira: Task (blocks US5.2, US5.3, US5.4, US5.8, US1.2, US3.1, US3.2, US3.4). Size: S. Requirements: FR7.2, NFR6. Outcome: server, phone and web agree on the same cases.
- **AC5.9.1** *Given* the shared fixture file (cases with `now`, `cutover`, `mode`, rows, expected output and a `scope` of `server`, `android` or `web`), *then* a loader validates that shape and rejects a case with an unknown scope. The minimum set is midnight order, past cancelled, equal-time tie-break, no platform, strict modes (Android), `Next 60 min` at 23:50, the 03:30 service day, the clock-change days (with the known divergence recorded, D15) and the delayed-train paging case of AC5.2.4. `[F]`
- **AC5.9.2** *Given* the Android test setup, *then* it reads the fixture from outside `android/` by a Gradle copy or a system property. `[U]`
- **AC5.9.3** *Given* each implementation story, *then* it asserts the cases that name its scope (US5.2 and US5.8 server, US5.3 Android, US5.4 web); this Task proves only the file, its shape and the Android read path. `[F]`
- Dependencies: none.

### US5.5 Station catalogue trimming and agreement check

**As** Dev, **I want** station names trimmed and the three station lists checked for agreement, **so that** names match and the lists cannot drift.

- Persona: P3. Priority: Must Have. Jira: Task. Size: M. Requirements: FR9.1 to FR9.3, NFR6. Outcome: Alex finds stations by name.
- **AC5.5.1** *Given* the six names with trailing spaces, *then* the Android mapper trims them, internal spacing is kept, sort order is correct and a search for "Motherwell" matches. The existing rows are fixed without bumping the asset version (D10; FR9.1 said "when the catalogue is loaded", the mapper does this at read time). Residual: the Room `ORDER BY` and search run in SQL and are not unit-tested. `[U]`
- **AC5.5.2** *Given* synthetic fixtures with a missing code, a name mismatch after trimming, and coordinates differing by 0.0100 (passes) and 0.0101 (fails), *then* the comparator behaves as stated. `[W]`
- **AC5.5.3** *Given* the three real lists (`stations.xml`, the web name map, the server geo file), *then* a separate `check:catalogue` script compares codes, trimmed names and coordinates within 0.01 degrees, with `BUU` as the one allow-listed exception; the CI workflow runs it when any of the three paths change. `[E]`
- **AC5.5.4** *Given* the known `BUU` longitude error, *then* it is recorded as a known issue in a named file, and the source and licence of `stations.xml` are recorded there too. `[E]`
- Dependencies: Task US5.7 (the CI workflow that runs the check).

### US5.6 Debug timing logs

**As** Dev, **I want** load timings logged in debug builds, **so that** I can check the 1-second goal on the emulator.

- Persona: P3. Priority: Must Have. Jira: Task. Size: S. Requirements: FR10.1 to FR10.3, NFR1, NFR8. Outcome: the speed claim is evidence, not opinion. Land the timing helper first so other stories can call it.
- **AC5.6.1** *Given* a fake logger and clock, *then* the recorder writes lines such as `BoardTiming: tap_to_first_board ms=420 kind=warm crs=BHM` for tap to first board (warm means a saved copy existed at the tap), board request time, and poll to refreshed screen. `[U]`
- **AC5.6.2** *Given* the recorder enabled for debug, *then* the refresh line also shows the last load time; with it disabled there are zero log calls and no timing text. `[U]` Residual: `BuildConfig.DEBUG` wiring.
- **AC5.6.3** *Given* every log line, *then* it matches an allow-list pattern with no latitude or longitude. `[U]`
- **AC5.6.4** *Given* `median(values)`, *then* it is correct for odd, even (the lower middle) and single values. `[U]`
- Dependencies: none.

### US5.7 Delivery guardrails

**As** Dev, **I want** a type-check, CI and basic repository hygiene, **so that** changes are safe to merge.

- Persona: P3. Priority: Must Have. Jira: Task (blocks US5.5, US5.10). Size: M. Requirements: NFR6, NFR7. Outcome: every later change lands safely.
- **AC5.7.1** *Given* the web app, *then* a type-check script (`tsc --noEmit`) exists, passes, and fails on a deliberate type error. The first-run error count is unknown, so the work is time-boxed and scoped by a `tsconfig` if needed. `[E]`
- **AC5.7.2** *Given* a pull request touching the server, web or shared-fixture paths, *then* a path-limited GitHub Actions workflow runs their tests and type-check. The Android workflow's paths also include the shared-fixture directory. `[E]`
- **AC5.7.3** *Given* the repository, *then* an `.editorconfig` exists. `[E]`
- **AC5.7.4** *Given* the GitHub settings, *then* the pasted `gh api` output in the test report shows secret scanning and dependency alerts on. `[E]`
- **AC5.7.5** *Given* the repository, *then* no new secrets are added. `[E]`
- Dependencies: none.
### US5.10 Board UI tests

**As** Dev, **I want** UI tests of the board screen, **so that** layout, accessibility semantics and refresh behaviour that unit tests cannot reach are checked on every change.

- Persona: P3. Priority: Must Have. Jira: Task. Size: L. Requirements: NFR6. Outcome: Alex and Sam get a board that stays readable, announced correctly and steady under refresh. Added at the gate revision (D21).
- **AC5.10.1** *Given* the board screen and a fake UI state, *then* a UI test renders it and asserts the rows, chips and strip, and the tests run in CI without a physical device. The runner is chosen in design (D21). `[I]`
- **AC5.10.2** *Given* a row with a long destination and a status word, *then* lines one and two are both visible and do not overlap at the default and at 1.5 times font scale, and each tappable control is at least 48 dp. `[I]`
- **AC5.10.3** *Given* the accessibility tree, *then* each row is one merged element, and the pin star, chips and strip expose the names and states stated in AC3.5.1, AC3.6.1 and AC1.3.x. `[I]`
- **AC5.10.4** *Given* a refresh that changes the rows, *then* the scroll position and the row under the user's finger are kept, and accessibility focus does not move. `[I]`
- **AC5.10.5** *Given* a change to Stale and back to Live, *then* each is announced once. `[I]`
- **AC5.10.6** *Given* a pull request touching `android/`, *then* the Android workflow runs the UI tests and a failure blocks the merge. `[E]`
- Dependencies: Task US5.3 (the state model the tests drive), Task US5.7 (the CI workflow).

## Priority summary (MoSCoW)

| Priority | Stories |
|---|---|
| Must Have | US1.1, US1.2, US1.3, US1.4, US2.1, US2.2, US3.1, US3.2, US3.3, US3.4, US4.1, US5.1, US5.2, US5.3, US5.5, US5.6, US5.7, US5.8, US5.9, US5.10 |
| Should Have | US3.5, US3.6, US3.7, US5.4 |
| Could Have | US2.3, US3.8, US4.2 |
| Won't Have (this release) | Tickets and ads, map, widgets, live tracking (0.7), smart alerts (0.8), Delay Repay (0.9), Home/Away commute (0.6), a "tomorrow" divider before the cutover |

Priorities order delivery; nothing is cut for time (D18). Delivery Planning sequences the work with them.

## Size summary

27 stories (17 Stories, 10 Tasks). The medium plan (15 to 18) is exceeded because the developer review found five drafted stories hiding two or more jobs each, and one missing Task (US5.3). The gate revision split the large server Task (US5.2 into US5.2 and US5.8) and the shared fixture out of the web fixes (US5.9), and the gate revision added the UI test Task (US5.10). The human accepted the count. Sizes are pessimistic (D22). The developer review's rough total (22 to 28 developer days for Must Have alone) predates this revision (US5.8, US5.9, US5.10 and pessimistic sizes) and is out of date; Delivery Planning recomputes it.

## Jira tracking

Epics, Stories and Tasks are created in Jira project `SCRUM` with Fix Version `0.5 — Stations & boards`, parent = the matching epic, and Task blocks Story links as listed. Created on 2026-12-13 (all 32 issues carry the Fix Version: 5 Epics, 17 Stories, 10 Tasks).

| Story | Jira key | Type | Epic key |
|---|---|---|---|
| Epic 1 Board-first Station page | SCRUM-5 | Epic | — |
| Epic 2 Live board freshness & disruption | SCRUM-6 | Epic | — |
| Epic 3 Board modes, filters & row depth | SCRUM-7 | Epic | — |
| Epic 4 Nearby walk-up polish | SCRUM-8 | Epic | — |
| Epic 5 Release 0.5 enablers (server, web, catalogue, UI tests, instrumentation) | SCRUM-9 | Epic | — |
| US1.1 | SCRUM-10 | Story | SCRUM-5 |
| US1.2 | SCRUM-11 | Story | SCRUM-5 |
| US1.3 | SCRUM-12 | Story | SCRUM-5 |
| US1.4 | SCRUM-13 | Story | SCRUM-5 |
| US2.1 | SCRUM-14 | Story | SCRUM-6 |
| US2.2 | SCRUM-15 | Story | SCRUM-6 |
| US2.3 | SCRUM-16 | Story | SCRUM-6 |
| US3.1 | SCRUM-17 | Story | SCRUM-7 |
| US3.2 | SCRUM-18 | Story | SCRUM-7 |
| US3.3 | SCRUM-19 | Story | SCRUM-7 |
| US3.4 | SCRUM-20 | Story | SCRUM-7 |
| US3.5 | SCRUM-21 | Story | SCRUM-7 |
| US3.6 | SCRUM-22 | Story | SCRUM-7 |
| US3.7 | SCRUM-23 | Story | SCRUM-7 |
| US3.8 | SCRUM-24 | Story | SCRUM-7 |
| US4.1 | SCRUM-25 | Story | SCRUM-8 |
| US4.2 | SCRUM-26 | Story | SCRUM-8 |
| US5.1 | SCRUM-27 | Task | SCRUM-9 |
| US5.2 | SCRUM-28 | Task | SCRUM-9 |
| US5.3 | SCRUM-29 | Task | SCRUM-9 |
| US5.4 | SCRUM-30 | Task | SCRUM-9 |
| US5.5 | SCRUM-31 | Task | SCRUM-9 |
| US5.6 | SCRUM-32 | Task | SCRUM-9 |
| US5.7 | SCRUM-33 | Task | SCRUM-9 |
| US5.8 | SCRUM-34 | Task | SCRUM-9 |
| US5.9 | SCRUM-35 | Task | SCRUM-9 |
| US5.10 | SCRUM-36 | Task | SCRUM-9 |

"Blocks" links (Task blocks Story or Task), 32 in total. From the first push: SCRUM-27 blocks SCRUM-11 (and, added at revision 3, SCRUM-28); SCRUM-28 blocks SCRUM-17, 18, 19, 20, 22; SCRUM-29 blocks SCRUM-11, 13, 15, 17, 18, 20, 26; SCRUM-32 blocks SCRUM-15. Added at the gate revision: SCRUM-35 (shared fixture) blocks SCRUM-28, 29, 30, 34, 11, 17, 18, 20; SCRUM-28 blocks SCRUM-34 and SCRUM-26; SCRUM-34 blocks SCRUM-17, 19, 22, 26; SCRUM-33 blocks SCRUM-31 and SCRUM-36; SCRUM-29 blocks SCRUM-36.

## Carried to later stages

1. The post-release service-day spike (D19): which run dates the loaded timetable holds against the cutover, and the clock-back repeated hour. It can change AC3.4.6, AC3.4.7 and D4.
2. Room destructive migration: any stations schema change wipes local data. Recorded for design and delivery planning.
3. Layout, TalkBack semantics merge and scroll position are now covered by US5.10. Still residual: `BuildConfig.DEBUG` wiring, Room migration and SQL ordering, named in the ACs that have them.
4. The first-run `tsc --noEmit` error count (AC5.7.1) is unknown; the task is time-boxed.
5. D21 conflicts with approved text in four places: the team practice "Android unit tests only", NFR6 (unit tests), NFR1 ("the only on-device check") and the requirements out-of-scope line naming "instrumented or Compose UI tests" (requirements.md line 188). Those approved artifacts are not edited here. Design chooses the UI test runner (JVM or emulator) and records the amendments then; if the runner is an emulator, NFR1 changes as well.
6. Room: `AppDatabase` (version 3) uses `fallbackToDestructiveMigration(dropAllTables = true)`, so a version bump without a migration wipes the stations table, the departure cache and the journey log (item 2).

## Revision log

- Revision 1 (2026-12-12): first draft, mob contributions integrated, Decisions D1 to D13.
- Revision 2 (2026-12-13, after "Request Changes" at the gate): advisory review R-01 to R-18 addressed. Human rulings: paging key = effective time (D14), clock-change inexactness accepted (D15), peek is not polled, one request per closest-station change, FR4.3 unchanged (D16), shared fixture split out as US5.9, US5.2 split into US5.2 and US5.8. Lead rulings: R-01 (AC2.1.7 follows AC2.1.3), R-02 (one request per favourite, at most 5), R-05/R-06 (dependency lines match the Jira links), R-08 (D9 note), R-09 (AC1.1.8), R-10 (US5.5 resized to M, SQL residual), R-11 (saved copy rule), R-12 (line two content, midnight wrap), R-13 (fixture scope), R-14 (D17, AC3.1.8, AC3.7.6), R-15 (D18), R-17 (US3.2 persona, AC5.3.1), R-18 (AC1.4.8, carried list).
- Revision 3 (2026-12-13, after "Request Changes" at the gate): human rulings on the gate topics. Peek keeps its 3-row limit (D16). D9 accepts 3 rows for now. D18 reworded: priorities do not cut scope. US5.2 sized L. Cutover configurable with a post-release spike (D19). App first, web must not break, US5.4 is Should Have with AC5.4.3 (D20). UI tests added as US5.10 (D21). Sizes pessimistic (D22). Epic 5 renamed "Release 0.5 enablers". Story count 27 accepted.
