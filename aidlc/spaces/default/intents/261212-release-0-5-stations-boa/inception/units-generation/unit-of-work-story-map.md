# Story Map: Release 0.5 "Stations & boards"

Which Unit builds which story. Inputs: `stories.md` (27 stories), `requirements.md`, `components.md` (the Story Realisation table), `mockups.md` and `interaction-spec.md`, and the Unit definitions in `unit-of-work.md`.

## Glossary

| Term | Meaning |
|---|---|
| Story row | One story, keyed `USx.y`. It names every Unit that builds part of it. Every Unit named traces all of that story's acceptance criteria in its Functional Design; a criterion the Unit does not build is marked not applicable there with the reason. |
| Reached through | How a user or developer gets to the work when no named Unit is a screen, command or endpoint. `existing: <place>` or `interface`. |
| Epic Unit | A Unit that delivers the stories of one epic on the Android app (U5 to U8). |

## Story to Unit

An epic story names its epic Unit. Where an enabler Unit builds part of the story's criteria, it is named too. The enablers for most epic stories are the Epic 5 Tasks (US5.2, US5.3, US5.8, US5.9), which are their own rows.

| Story | Unit ID | Directory | Reached through |
|---|---|---|---|
| US1.1 | U5 | u5-board-first-page | n/a |
| US1.2 | U5; U4; U2; U3 | u5-board-first-page; u4-android-board-foundation; u2-server-board; u3-web-board | n/a |
| US1.3 | U5; U6 | u5-board-first-page; u6-freshness-disruption | n/a |
| US1.4 | U5; U4 | u5-board-first-page; u4-android-board-foundation | n/a |
| US2.1 | U6 | u6-freshness-disruption | n/a |
| US2.2 | U6 | u6-freshness-disruption | n/a |
| US2.3 | U6 | u6-freshness-disruption | n/a |
| US3.1 | U7; U4; U2 | u7-modes-filters-depth; u4-android-board-foundation; u2-server-board | n/a |
| US3.2 | U7 | u7-modes-filters-depth | n/a |
| US3.3 | U7 | u7-modes-filters-depth | n/a |
| US3.4 | U7; U4; U2 | u7-modes-filters-depth; u4-android-board-foundation; u2-server-board | n/a |
| US3.5 | U7 | u7-modes-filters-depth | n/a |
| US3.6 | U7 | u7-modes-filters-depth | n/a |
| US3.7 | U7 | u7-modes-filters-depth | n/a |
| US3.8 | U7; U2 | u7-modes-filters-depth; u2-server-board | n/a |
| US4.1 | U8 | u8-nearby | n/a |
| US4.2 | U8 | u8-nearby | n/a |
| US5.1 | U2; U1 | u2-server-board; u1-foundations | n/a |
| US5.2 | U2 | u2-server-board | n/a |
| US5.8 | U2 | u2-server-board | n/a |
| US5.3 | U4 | u4-android-board-foundation | interface |
| US5.4 | U3 | u3-web-board | n/a |
| US5.9 | U1 | u1-foundations | interface |
| US5.5 | U1 | u1-foundations | existing: the Search and Nearby station lists (the trimmed names); interface (the `check:catalogue` script) |
| US5.6 | U4 | u4-android-board-foundation | interface |
| US5.7 | U1 | u1-foundations | interface |
| US5.10 | U9 | u9-board-ui-tests | interface |

The answer "interface" in the last column applies to every Task row above that names only a foundation Unit: a developer or another system calls it, or it is a build or test step.

### Notes on rows that name more than one Unit

- **US1.3** names U6 as well as U5: AC1.3.6 (a change to Stale or back to Live is announced once) needs the freshness state, which exists only after U6. Every other criterion is U5's.
- **US1.2** names U4, U2 and U3 as well as U5: the row model, delay arithmetic across midnight, order and keys (AC1.2.1 to AC1.2.4, AC1.2.9) are in `BoardProjector` (U4); AC1.2.7 also needs the server mapper (U2) and the web mapper (U3).
- **US1.4** names U4: the empty-state classifier (AC1.4.5) is in `BoardProjector` (U4).
- **US3.1** names U4 and U2: strict modes and upcoming on the effective time (AC3.1.1, AC3.1.6) are in `BoardProjector` (U4) and the server mode filter (U2).
- **US3.4** names U4 and U2: the service-day key and strip boundary (AC3.4.5 to AC3.4.8) are in `ServiceDayClock` (U4); `earlierCount` (AC3.4.2) is built by `BoardQueryService` (U2).
- **US3.8** names U2: `nextCalls` is built by `BoardQueryService` (U2).
- **US5.1** names U1 as well as U2: the written contract KDD and the golden JSON response of AC5.1.2 live in U1's fixture folder; the public-call filter, the shared reason list use and the GET-only checks are U2's.

### Stories whose criteria rest on Epic 5 Units

These epic stories are built in their epic Unit on top of code from a foundation Unit. The five stories above that name the foundation Unit on their own row (US1.2, US1.4, US3.1, US3.4, US3.8) have their foundation criteria traced there. The table explains where each foundation piece comes from:

| Epic story | Relies on | Foundation story (row above) |
|---|---|---|
| US1.2, US3.1, US3.4 | the row model, strict modes, the service-day key, upcoming on the effective time | US5.3 (U4), US5.2 and US5.8 (U2) |
| US2.2 | the raw board call, the timing recorder | US5.3 and US5.6 (U4) |
| US3.2, US3.3, US3.6 | the window, limit, mode and calling-order filter on the server | US5.2 and US5.8 (U2) |
| US4.2 | the limit and mode on the server, the raw board call | US5.2, US5.8 (U2), US5.3 (U4) |
| US1.2 to US3.4 | shared cases | US5.9 (U1) |

## Cross-cutting concerns

| Concern | Units | How it is split |
|---|---|---|
| The shared fixture | U1 owns it; U2, U3, U4, U7 assert it | Each Unit asserts the cases whose scope names it (AC5.9.3). |
| The 1-second warm-open evidence (NFR1) | U4 (timing recorder), U6 (saved copy, the median record) | The recorder first, the measurement after the saved copy exists. |
| Accessibility names and announcements | U5 (names), U6 (Stale and Live announcement), U7 (pin star, chips, strip names), U9 (the UI-test proof) | Each Unit builds its own names; U9 proves them. |
| Time rules (service day, effective time) | U2 (server copy), U3 (web), U4 (Android copy), U7 (the strip and windows) | One comparator, held by the fixture. |
| Privacy: no location or favourites uploaded | U7 (favourites), U8 (location) | Asserted by each Unit's MockWebServer test (AC3.5.3, AC4.1.5). |

## Screens, controls and commands from the mockups

Every screen, control and command in `mockups.md` and `interaction-spec.md` belongs to the Unit whose responsibilities in `unit-of-work.md` name it.

| Screen, control or command | Unit |
|---|---|
| Board header (back, name, subtitle, overflow, refresh), the route `station/{crs}`, loading placeholders, message panes, Station info sheet, "Station not found" | U5 |
| Dense board row, status colours, spoken phrase | U5 |
| Freshness pill (Live, Cached, Stale), the saved copy, the 15-second refresh | U6 |
| Disruption chip | U6 |
| Mode switch, chip row, Calling at chip and picker, Show more, no-match messages | U7 |
| Earlier strip and the Now divider | U7 |
| Pin star and its messages, the `Toward ★` unavailable state | U7 |
| Expanded row: calling points, Track train, disabled Alert, calling hint | U7 |
| "You're here" on the header and on Nearby, the Nearby closest card and its peek | U8 |
| UI-test proof of the rows, chips, strip and announcements | U9 |

## Implementation order within each Unit

The team practice builds one layer at a time and writes its tests before the next layer starts.

| Unit | Order |
|---|---|
| U1 | Catalogue mapper and `check:catalogue`; the fixture, loader and written contract; the type-check, CI workflow, `.editorconfig` and settings |
| U2 | `ServiceDayModule`; `BoardQueryService` (public calls, then mode and filter, then window and limit); `TimetableHttpApi` validation |
| U3 | `WebBoardProjection`; the shared cases; the type-check |
| U4 | `BoardTimingRecorder`; `ServiceDayClock`; `BoardProjector`; the client decoding; `BoardRepository`; the `LegacyDepartureBoard` characterisation test |
| U5 | The reducer sketch and first reducer; the design system tokens and `BoardRow`; `RowPhraseBuilder`; the view model; the screen and navigation |
| U6 | `BoardFreshnessPolicy`; `BoardDisruptionRule`; `BoardCache`; the view model timer; the pill and chip |
| U7 | `BoardPagePlanner`; `FavouritesStore`; the reducer's mode and filter rules; the view model; the chips, strip, calling points and picker route |
| U8 | `YouAreHereRule`; the `NearbyFeature` peek and card; the header subtitle |
| U9 | The Robolectric and Compose test setup; the fake UI state; the assertions; the workflow step |

## Coverage verification

- All 27 stories (`USx.y`) have a row above, and each row names at least one Unit.
- All 9 Units have rows: U1 (US5.1, US5.5, US5.7, US5.9), U2 (US5.1, US5.2, US5.8, and parts of US1.2, US3.1, US3.4, US3.8), U3 (US5.4, and a part of US1.2), U4 (US5.3, US5.6, and parts of US1.2, US1.4, US3.1, US3.4), U5 (US1.1 to US1.4), U6 (US1.3, US2.1 to US2.3), U7 (US3.1 to US3.8), U8 (US4.1, US4.2), U9 (US5.10).
- No story is left without a Unit, and none is deferred.
- A story whose row holds only library, spec or packaging Units has a `Reached through` answer.
- A finished Unit keeps its built work: no Unit is given a story or criterion that another Unit has already completed.
