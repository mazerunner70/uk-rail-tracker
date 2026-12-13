# Units of Work: Release 0.5 "Stations & boards"

Nine Units that follow the five epics. The Epic 5 enablers (contract, guardrails, catalogue, server, web, the Android board foundation, the UI tests) are cut by codebase and layer. Epics 1 to 4 are one Unit each on top of the Android board foundation. Inputs: the component catalogue in `components.md` (34 components) and the 20 decisions in `decisions.md`, `requirements.md` (FR1 to FR10, NFR1 to NFR10), `stories.md` (27 stories, decisions D1 to D22), `mockups.md` and `interaction-spec.md`. The decomposition answers are in `units-generation-questions.md`.

## Glossary

| Term | Meaning |
|---|---|
| Unit | A set of whole components that is designed, built, tested and approved together. IDs are `U1` to `U9`; each Unit's directory is its name, `u{n}-{description}`. |
| Foundation Unit | A Unit of Epic 5 whose output other Units build on (u1, u4). |
| Epic Unit | A Unit that delivers the stories of one epic on the Android app (u5 to u8). |
| Extends | An epic Unit changes a component that an earlier Unit created. The creating Unit owns the component; the later Unit adds behaviour to it. |
| Bolt | A Construction planning iteration over one or more Units. Delivery Planning chooses the grouping; this document only gives it the Units and their order constraints. |
| `:domain`, `:app` | The two Android Gradle modules. `:app` depends on `:domain`, never the reverse. |
| Component, entity | As in `components.md`: a logical building block, and the data shape one component owns. |

## Unit table

| Unit ID | Directory | Kind | Size | Epic | Deployment model | Depends on |
|---|---|---|---|---|---|---|
| U1 | u1-foundations | packaging | L | 5 | Shared: repository tooling and one new shared folder; nothing is deployed | none |
| U2 | u2-server-board | service | XL | 5 | Embedded in the existing server container | U1 |
| U3 | u3-web-board | ui | M | 5 | Embedded in the existing screen container | U1 |
| U4 | u4-android-board-foundation | library | L | 5 | Embedded in the Android app (`:domain` and `:app`) | U1 |
| U5 | u5-board-first-page | ui | XL | 1 | Embedded in the Android app (`:app`, with new `:domain` rules) | U4 |
| U6 | u6-freshness-disruption | ui | M | 2 | Embedded in the Android app | U5 |
| U7 | u7-modes-filters-depth | ui | XL | 3 | Embedded in the Android app | U6 |
| U8 | u8-nearby | ui | M | 4 | Embedded in the Android app | U7 |
| U9 | u9-board-ui-tests | library | L | 5 | Test-only, never shipped | U1, U7 |

Nothing new is deployed (Forbidden rule for release 0.5): the server Units go into the existing server container, the web Unit into the existing screen container, and the Android Units into the one app. Sizes are pessimistic (D22). The rule: start from the upper size of the stories a Unit carries, then add one step where the Unit also builds shared pieces other stories rely on (U1, U2, U8) and two steps for U5 and U7, which create or extend the largest shared files (the reducer, the view model, the screen and the design system). U3, U4, U6 and U9 keep the upper story size.

## Stories delivered by Unit

The stories a Unit must deliver to count as finished. Each story's Jira key is in `stories.md`. A Unit is done when every story listed against it has all its criteria met or marked not applicable. The full mapping, with the shared stories and the way each is reached, is in `unit-of-work-story-map.md`.

| Unit | Stories (Jira) | Shared with another Unit |
|---|---|---|
| U1 u1-foundations | US5.1 contract and fixture part (SCRUM-27), US5.5 catalogue trimming (SCRUM-31), US5.7 delivery guardrails (SCRUM-33), US5.9 shared fixture (SCRUM-35) | US5.1: the server part is U2's |
| U2 u2-server-board | US5.1 server part (SCRUM-27), US5.2 window, limit and order (SCRUM-28), US5.8 mode flag and calling-order filter (SCRUM-34); server part of US1.2 (AC1.2.7), US3.1, US3.4 and US3.8 | US5.1 with U1; the four epic stories with U4, U5 and U7 |
| U3 u3-web-board | US5.4 web board fixes (SCRUM-30); web part of US1.2 (AC1.2.7) | US1.2 with U2, U4 and U5 |
| U4 u4-android-board-foundation | US5.3 Android board domain and repository (SCRUM-29), US5.6 debug timing logs (SCRUM-32); the row model, strict modes, empty-state classifier and service-day key parts of US1.2, US1.4, US3.1 and US3.4 | the four epic stories with U5 or U7 (and U2 or U3) |
| U5 u5-board-first-page | US1.1 (SCRUM-10), US1.2 (SCRUM-11), US1.3 (SCRUM-12), US1.4 (SCRUM-13) | US1.3: AC1.3.6 is finished in U6; US1.2 and US1.4 with U4 (and U2, U3 for US1.2) |
| U6 u6-freshness-disruption | US2.1 (SCRUM-14), US2.2 (SCRUM-15), US2.3 (SCRUM-16), and AC1.3.6 of US1.3 | US1.3 with U5 |
| U7 u7-modes-filters-depth | US3.1 to US3.8 (SCRUM-17 to SCRUM-24) | US3.1 and US3.4 with U4 and U2; US3.8 with U2 |
| U8 u8-nearby | US4.1 (SCRUM-25), US4.2 (SCRUM-26) | none |
| U9 u9-board-ui-tests | US5.10 (SCRUM-36) | none |

All 27 stories are covered. US1.3 and US5.1 are split on purpose, and US1.2, US1.4, US3.1, US3.4 and US3.8 are shared with the foundation Units that build their server, web or domain parts. Each Unit traces the criteria of every story that names it, and marks the criteria it does not build as not applicable with the reason. A shared story's Jira issue moves when the last Unit that builds it finishes (the epic Unit, in every case but US5.1) and gets a comment at the end of each of the others.
## Components by Unit

Every component has one owner. 27 are owned by a Unit; 7 are existing code that no Unit changes and are listed in the Unit that depends on them.

| Unit | Owns (new unless marked) | Existing code it relies on |
|---|---|---|
| U1 | BoardContractFixture, DeliveryGuardrails, CatalogueAgreementCheck, StationCatalogue (changed) | SearchFeature and Nearby lists (they show the trimmed names) |
| U2 | ServiceDayModule, BoardQueryService (changed), TimetableHttpApi (changed) | ServiceDetailQuery, TimetableReader |
| U3 | WebBoardProjection (changed) | WebScreen |
| U4 | ServiceDayClock, BoardProjector, BoardRepository, BoardTimingRecorder, LocalTimetableApiClient (changed) | LegacyDepartureBoard (gets a characterisation test), StationCatalogue |
| U5 | BoardSession, BoardDesignSystem, StationBoardViewModel, RowPhraseBuilder, StationBoardScreen (changed), AppNavigation (changed) | SearchFeature, ExploreBoard |
| U6 | BoardFreshnessPolicy, BoardCache, BoardDisruptionRule | none new |
| U7 | BoardPagePlanner, FavouritesStore (changed) | SearchFeature (the Calling at picker), ExploreBoard (Track train) |
| U8 | YouAreHereRule, NearbyFeature (changed) | GetNearbyStations |
| U9 | BoardUiTestHarness | none new |

New 18, changed 9, unchanged 7: the same as the Domain Design count. The unchanged seven are ServiceDetailQuery, TimetableReader, WebScreen, GetNearbyStations, LegacyDepartureBoard, SearchFeature and ExploreBoard.

## U1 u1-foundations (packaging, L)

The repository plumbing every later Unit stands on: the shared fixture and the written contract, the type-check and CI, and the station catalogue work.

**Responsibilities**
- BoardContractFixture: the folder `apps/local-timetable/contract/board/` with its case format and loader (a loader rejects an unknown scope), the golden responses, the shared 503 reason list, and the minimum case set in `components.md`. The written contract as a KDD in `docs/kdd/` (glossary first). The Android build step that copies the folder in (AC5.9.2).
- DeliveryGuardrails: the web type-check script (time-boxed, scoped by a `tsconfig` if the first run is noisy), the path-limited GitHub Actions workflow for server, web, fixture and catalogue paths, the Android workflow also watching the fixture folder, an `.editorconfig`, secret scanning and dependency alerts (pasted `gh` output).
- CatalogueAgreementCheck: `check:catalogue` and its comparator tests; the BUU known issue and the `stations.xml` source and licence in a named file.
- StationCatalogue: the Android mapper trims the six names (no asset bump, no change to the journey log).

**Implementation notes.** Catalogue first, then the fixture, then guardrails: the CI workflow must exist before it can run `check:catalogue`. The fixture must carry the cases the server, web and Android Units assert, so its case list is the contract they build to. The Room schema is not changed.

**Likely folders.** `apps/local-timetable/contract/board/`, `docs/kdd/`, `.github/workflows/`, `apps/local-timetable/fe` (type-check), `apps/local-timetable/android/app` (mapper and Gradle copy), a script folder for `check:catalogue`.

## U2 u2-server-board (service, XL)

The server's `/board`: public calls only, the service day, mode, filter, window, limit and paging flags.

**Responsibilities**
- TimetableHttpApi: validate `crs`, `toCrs`, `mode`, `after`, `before` and `limit` before any database access; every invalid value is 400 `{error}`; the shared 503 `{reason}`; legacy mode versus service-day mode (ADR-018); no new non-GET route.
- BoardQueryService: public calls only (FR6.1), calls chosen by physical date and time (ADR-017), then strict mode, the calling-order filter, the window, the limit; one row per qualifying call with `callIndex`; the additive fields `serviceDate`, `cutover`, `nextCalls`, `hasMoreBefore`, `hasMoreAfter`, `earlierCount`, `appliedLimit`; the server row ceiling.
- ServiceDayModule: the cutover setting with its fallback, `serviceDate`, `physicalTime`, `serviceDayKey`, the effective time.

**Implementation notes.** This Unit changes no client. Existing fields keep today's names and meaning (AC5.1.3). Forecasts for a next-date call depend on the daily load resetting them; check this in Functional Design (N-05). The ceiling value is a Contract Design decision.

**Likely folders.** `apps/local-timetable/server/src/board/`, `server/src/trainViews.ts`, `server/test`.

## U3 u3-web-board (ui, M)

The web screen keeps working and tells the same story as the phone (D20; Should Have).

**Responsibilities**
- WebBoardProjection: keep a future cancelled row, hide a past cancelled one, send no window or limit, assert every shared case whose scope is `web`, keep `stopTime.ts` a byte copy of the server copy. The existing web tests and the type-check pass against the additive server answer (AC5.4.3).

**Implementation notes.** WebScreen is not changed. This Unit may land after the app.

**Likely folders.** `apps/local-timetable/fe/src`, `fe/test`.

## U4 u4-android-board-foundation (library, L)

The Android board built on the raw server answer, with the London clock and the service-day order.

**Responsibilities**
- ServiceDayClock: the injected London clock, `serviceDate`, `serviceDayKey`, upcoming and strip boundary on the effective time; the cutover from the board answer (04:00 for a saved copy or an old answer).
- BoardProjector: the board answer model and the board row model; scheduled and expected kept apart; strict modes; order by scheduled time, then destination, then platform; cancelled rows kept; stable row keys; the empty-state classifier; the calling hint.
- LocalTimetableApiClient: the optional `/board` parameters and the additive fields; the 503 reason list checked against the shared one.
- BoardRepository: the raw-board call and the calling-points call; the typed failures; no cache. LegacyDepartureBoard (Home and the worker) is pinned by a characterisation test and not changed (AC5.3.3).
- BoardTimingRecorder: the debug-only `BoardTiming` lines, the allow-list pattern, the median; the log sink interface in `:domain`.
- The fixture cases whose scope is `android` or `explore`: the domain tests assert them, including the `explore` cases against `StationVBoard`, with no change to the explore projector.

**Implementation notes.** Land the timing recorder first so later Units can call it (US5.6). The explore projector (`StationVBoard`) and the Home and worker projector are not touched. Every time test also passes with another JVM default zone.

**Likely folders.** `android/domain/src`, `android/app/src/main/.../data`.

## U5 u5-board-first-page (ui, XL) , Epic 1

The Station page becomes a board.

**Responsibilities** (screens, controls and commands from `mockups.md` and `interaction-spec.md`)
- StationBoardScreen: the header (back, name, CRS, distance, pin star slot, overflow, refresh), the slots for the mode switch, chips, freshness pill and disruption chip, the dense rows, the loading placeholders, the message panes (first-load error, not ready, no data, no more today), the Station info bottom sheet with "Open station map", "Station not found". The route `station/{crs}` and its entry points from Nearby, Search and Home.
- BoardDesignSystem: the `NeonOutlineStrong` and `NeonRow` tokens, the board type styles, `BoardRow`, the message panes, the 4.5:1 contrast check, 48 dp targets.
- BoardSession: the first version of the reducer: loading, error, empty-state and rows states; the first load; manual refresh. It leaves slots for the freshness, disruption and paging rules that U6 and U7 fill.
- StationBoardViewModel: the first version: opens a station, asks the repository for the default request, exposes the state.
- RowPhraseBuilder: one spoken phrase per row; one merged element per row.
- AppNavigation: the `station/{crs}` route builder (one board destination).
- The old Station Detail view model (`StationDetailViewModel`) and its tests are replaced by StationBoardViewModel in this Unit (ADR-006); Home and the refresh worker are untouched.

**Implementation notes.** This Unit creates components that U6 to U8 extend. BoardDesignSystem is also extended later: U6 adds the freshness pill and the disruption chip, and U7 adds the mode switch, the chip row and the Earlier strip. Its Functional Design sketches the whole reducer (events, state, effects) so the later epics extend it and do not rewrite it. The first version asks for the default page without a planner; U7 introduces the planner.

**Likely folders.** `android/app/src/main/.../ui/station`, `.../ui/theme`, `.../ui/navigation`, `android/domain/src`.

## U6 u6-freshness-disruption (ui, M) , Epic 2

The board keeps itself up to date and says how fresh it is.

**Responsibilities**
- The 15-second refresh (give or take 3 s), foreground only, no second refresh while one is in flight, and the 120-second stop; the freshness pill (Live, Cached, Stale, with the short age and the spoken age) and its announcements (BoardFreshnessPolicy).
- BoardCache: one JSON file per station, 10 most recent, atomic write, versioned, a miss when corrupt, old or another service day; the saved copy painted first and the live board replacing it; the default view only is saved.
- BoardDisruptionRule and the dismissible disruption chip, reading upcoming rows only.
- A refresh keeps the rows the user is touching (scroll anchor, expanded rows, depth).

**Implementation notes.** Extends StationBoardViewModel, BoardSession, the screen and BoardDesignSystem (the freshness pill and the disruption chip composables) from U5. NFR1 timing evidence (the 1-second median) is taken here and recorded once. Pin the existing disruption derivation with a characterisation test first (AC2.3.1).

**Likely folders.** `android/app/src/main/.../data/cache`, `.../ui/station`, `android/domain/src`.

## U7 u7-modes-filters-depth (ui, XL) , Epic 3

Departures and Arrivals, the filters, row depth, the Earlier strip, pins and calling points.

**Responsibilities**
- The mode switch and chip row (`All`, `Toward ★`, `Next 60 min`, `Calling at…`), the dimmed and unavailable states, one active at a time, kept through refresh.
- BoardPagePlanner: the request windows and limits for every view, Show more (10 rows at a time), the Earlier strip pages (60 minutes at a time, the strip ends at the cutover with "Start of today's timetable"), the favourites fan-out and merge, the cap on requests per refresh.
- The Calling at picker route (a pick returns through the previous back stack entry), the chip with its close mark, and the per-filter empty messages.
- FavouritesStore: the ordered favourites, the old set migrated, and the header pin star with its messages.
- Expanded rows with calling points, Track train (opens the existing explore route and sets the reset flag), the disabled Alert stub, and the calling hint on line two.

**Implementation notes.** Extends BoardSession, StationBoardViewModel, StationBoardScreen, AppNavigation and BoardDesignSystem (the mode switch, chip row and Earlier strip composables). The up-to-10 requests per refresh (ADR-019) is checked against the NFR1 timing record that U6 takes; U7 has no NFR stage of its own. The ordered favourites key leaves the old accessors alphabetical.

**Likely folders.** `android/domain/src`, `android/app/src/main/.../ui/station`, `.../data/favourites`, `.../ui/navigation`.

## U8 u8-nearby (ui, M) , Epic 4

Nearby tells you when you are at a station and shows the next train.

**Responsibilities**
- YouAreHereRule: shown only for the single closest station at 200 m or less with a fix of 100 m accuracy or better and not older than 2 minutes.
- NearbyFeature: the closest card with distance and "You're here"; one Departures request (3 rows, upcoming only) for the one-line peek, not polled and cancelled on leave; the list never waits for it.
- The board header subtitle `CRS · distance · You're here` for the closest station (the header is U5's; this Unit fills it).

**Implementation notes.** Location stays on the device and is never sent. Extends the view model and screen header from U5. GetNearbyStations is existing code.

**Likely folders.** `android/app/src/main/.../ui/nearby`, `.../ui/station`, `android/domain/src`.

## U9 u9-board-ui-tests (library, L)

Compose UI tests that run on the JVM with Robolectric, in CI, with no device.

**Responsibilities**
- BoardUiTestHarness: the test rule and a fake UI state; both lines of a row visible at default and at 1.5 times font scale; 48 dp targets; one merged element per row; names and states of the pin star, chips and strip; scroll position and focus kept on refresh; one announcement per Stale or Live change; the Android workflow runs them and a failure blocks the merge.

**Implementation notes.** Amends the practice "no Robolectric or instrumented tests" (D21, ADR-008); record that amendment in the practices file when Construction starts. The tests run on the JVM, so NFR1's "the only on-device check" stays true. Real font rendering and a real TalkBack run stay a stated residual.

**Likely folders.** `android/app/src/test`, `.github/workflows`.

## Construction stage plan

The Units go through the per-unit stages below. A stage marked skip is reported as skipped with its reason; you can overrule any of them.

| Unit | functional-design | nfr-requirements | nfr-design | infrastructure-design | code-generation |
|---|---|---|---|---|---|
| U1 | skip: tooling, a mapper trim and a CI file; no new business rules | skip | skip | skip | run |
| U2 | run | run: NFR1, NFR4, NFR10 (the row ceiling, the cost of reading two dates) | run | skip | run |
| U3 | skip: two behaviour fixes with stated cases | skip | skip | skip | run |
| U4 | run | skip | skip | skip | run |
| U5 | run (includes the full reducer sketch) | skip | skip | skip | run |
| U6 | run | run: NFR1, NFR3, NFR5, NFR7 (the saved copy and timing) | run | skip | run |
| U7 | run | skip | skip | skip | run |
| U8 | skip: the rule and the peek are fully specified in US4.1 and US4.2 | skip | skip | skip | run |
| U9 | skip: a test harness | skip | skip | skip | run |

`infrastructure-design` is skipped for every Unit because nothing new is deployed. That is 18 per-Unit stages (5 functional-design, 2 nfr-requirements, 2 nfr-design and 9 code-generation) plus one build-and-test run at the end, 19 in all. U1 skips Functional Design, but its fixture cases carry the expected outputs that U2, U4 and U7 build to, so Contract Design reviews those outputs. At Construction entry the plan is to choose "Continue automatically" (plan approval before code and failures still stop) and to cap reviews at advisory; a review of U2, U5 or U7 can be asked for on request.

## Delivery rhythm

One pull request before Construction starts (the Inception record and the documents, so each Unit's pull request is clean), then one pull request at the end of each Unit. Delivery Planning should treat each Unit as one Bolt, so each Bolt is one squash commit and one pull request.

Jira follows the work story by story. As Construction executes each story, its Jira issue (the SCRUM key listed against `USx.y` in `stories.md`) is moved to the matching status and given a comment saying what was built, the Unit and the pull request. A story that several Units build (US1.3 and US5.1) is moved when its last Unit finishes and gets a comment at the end of each Unit. Code Generation plans for every Unit include this Jira update step, and the Unit's pull request lists the stories it touched. Each pull request title carries the Jira keys of those stories, so the GitHub for Jira app links the pull request to them.

## Catalogue edges that run against Unit edges

Because an epic Unit extends components that the Epic 1 Unit creates, some `components.md` edges point from an earlier Unit's component to a later Unit's component. They are satisfied by an extension slot, not by a build dependency, so the Unit graph stays acyclic.

| Catalogue edge | Why it runs against the Unit order | How it is satisfied |
|---|---|---|
| BoardSession (U5) uses BoardFreshnessPolicy and BoardDisruptionRule (U6) | U5 creates the reducer first | U5 leaves slots; U6 adds the two rules and wires them |
| BoardSession and StationBoardViewModel (U5) use BoardPagePlanner (U7) | U5 asks for the default page directly | U7 adds the planner and routes requests through it |
| StationBoardViewModel (U5) uses BoardCache (U6), FavouritesStore (U7), GetNearbyStations and YouAreHereRule (U8) | The first view model has no cache, pins or location | Each later Unit adds the dependency when it adds the behaviour |
| AppNavigation (U5) hosts NearbyFeature (U8) and the Calling at picker (U7) | The route table is created first | Nearby is hosted today and unchanged in shape; U7 adds the picker route |

U5's Functional Design names these slots. A reviewer may question the inversion; the alternative (putting the freshness, disruption, planner and You're here rules into the foundation Unit) would break the "follow the epics" cut.

## Upstream amendments carried forward

These came from Domain Design and were approved there. Each is a constraint on the Unit that owns it.

| Amendment | Owning Unit |
|---|---|
| The cutover is set only on the server and returned in each board answer (ADR-003) | U2 (answer), U4 (client) |
| A request without the new parameters returns today's answer, except non-public stops are dropped (FR6.1, ADR-018) | U2 |
| The service identity of a cancelled service stays a present key with a null value | U2 |
| At most 5 requests per board window; up to 10 per refresh while the strip is open on `Toward ★` (ADR-019) | U7 |
| The pill sits in the header row (ADR-015) | U5 (slot), U6 (pill) |
| Room is version 2 and is not changed (ADR-014) | U1 (mapper), all Units |
| "Earlier · N trains" takes N from `earlierCount` (ADR-019) | U2, U7 |
| Under `Toward ★` the collapsed strip reads "Earlier" with no count (ADR-019) | U7 |

## Open points carried to later stages

- Contract Design sets the server row ceiling (maximum and default `limit`) and the names of the additive fields.
- The post-release service-day spike (D19) is not part of this plan.
- The forecast-per-service check for next-date calls (N-05) is in U2's Functional Design.
- The practices amendment for Robolectric (D21) is recorded at the start of Construction, in U9.
- The `tsc --noEmit` first-run error count is unknown; U1's type-check work is time-boxed.
- AC5.10.3 to AC5.10.5 are vague on what the harness can assert; U9's code plan states what it can prove.
