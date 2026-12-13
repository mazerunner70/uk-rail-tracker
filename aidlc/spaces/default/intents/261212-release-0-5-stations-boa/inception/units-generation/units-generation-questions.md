# Units Generation: Questions

Release 0.5 "Stations & boards". This stage cuts the 34 approved components and the 27 stories into Units of Work: the pieces you build and approve one at a time in Construction. A Unit is a set of components that is built, tested and approved together. Inputs: `components.md` and `decisions.md` (Domain Design), `requirements.md`, `stories.md`, the mockups and `team-practices.md`. Answer by writing a letter after `[Answer]:`. Recommended options are marked.

## Already settled, so not asked again

- Construction is serial, one Unit at a time, from this one session (Way of Working). The classic scope leaves the skeleton ceremony off, so the first Unit is not forced to be a running slice.
- Work merges to `main` by pull request, squash-merged. Each Bolt (Delivery Planning decides the grouping) becomes one commit.
- Nothing new is deployed. Server Units live in the existing server container, web Units in the existing screen container, Android Units in the one app. No new environment (Forbidden rule, release 0.5).
- A component belongs to exactly one Unit. The 34 components are in `components.md`; the new work is 18 components, with 9 changed and 7 unchanged but depended on.
- The Domain Design catalogue is acyclic and tests-only edges to the shared fixture are not runtime calls. The Unit graph must stay acyclic too.
- The stories' Jira "blocks" links order the work. They are not all build dependencies: a Unit depends on another only when its code or its tests need that Unit's code. Delivery Planning, not this stage, chooses the order of independent Units.

## The decomposition I would propose (for reading Q1 to Q5)

Superseded in chat: the person chose a nine-Unit layout that follows the epics (see the answers to Q1 and Q2 and the plan approval at the end). The table below is the first proposal, kept for the record.

Eleven Units, split by codebase and layer, in the layer order the team practice already uses (catalogue and server first, then web, then Android `:domain`, then Android `:app`).

| Unit | Kind | Size | Components it owns | Stories | Depends on |
|---|---|---|---|---|---|
| u1-board-contract | spec | S | BoardContractFixture, the written contract (a KDD), the shared 503 reason list, the Android copy step | US5.9 | none |
| u2-delivery-guardrails | packaging | M | DeliveryGuardrails (type-check, path-limited CI, `.editorconfig`, repository settings) | US5.7 | none |
| u3-station-catalogue | library | M | StationCatalogue (name trimming), CatalogueAgreementCheck | US5.5 | u2 |
| u4-server-board | service | XL | ServiceDayModule, BoardQueryService, TimetableHttpApi; ServiceDetailQuery and TimetableReader stay as they are | US5.1, US5.2, US5.8 | u1 |
| u5-web-board | ui | M | WebBoardProjection (WebScreen stays as it is) | US5.4 | u1 |
| u6-android-board-projection | library | L | ServiceDayClock, BoardProjector, BoardPagePlanner | US5.3 (domain half), US3.1, US3.4, US3.6 (planning) | u1 |
| u7-android-board-session | library | L | BoardSession, BoardFreshnessPolicy, BoardDisruptionRule, RowPhraseBuilder, YouAreHereRule, BoardTimingRecorder | US5.6, US2.3, US1.3, US1.4, US3.2 | u6 |
| u8-android-board-data | library | L | LocalTimetableApiClient, BoardRepository, BoardCache, FavouritesStore; LegacyDepartureBoard gets a characterisation test | US5.3 (repository half), US2.2, US3.5, US3.7 | u1, u6 |
| u9-android-board-screen | ui | XL | BoardDesignSystem, StationBoardViewModel, StationBoardScreen, AppNavigation | US1.1, US1.2, US2.1, US3.3 | u6, u7, u8 |
| u10-android-nearby | ui | M | NearbyFeature | US4.1, US4.2 | u6, u7, u8, u9 |
| u11-android-board-ui-tests | ui | L | BoardUiTestHarness | US5.10 | u2, u9 |

The story column is a first read, not the story map. The map comes after your answers, and it names a Unit on a story only when that Unit builds part of it. SearchFeature, ExploreBoard, GetNearbyStations, LegacyDepartureBoard, WebScreen, ServiceDetailQuery and TimetableReader are existing code that no Unit changes; they are named in the Unit that depends on them.

## Q1. [Architect] How the work is cut into Units

Your practice builds one layer at a time and writes that layer's tests before the next layer starts. The components are also owned by one layer each (server, web, Android `:domain`, Android `:app`).

A. By codebase and layer, as in the table above. Each Unit owns whole components, and most stories cross two to four Units (for example a row's look is in the design system Unit and the row model is in the projection Unit). The story map names each Unit that builds part of a story (Recommended)
B. By story group, one Unit per epic from end to end (board-first page, freshness, modes and filters, Nearby, enablers). Each Unit changes the server, the domain, the data and the screen together. The same components (the projector, the session reducer, the view model) are then changed by several Units in turn, which breaks "one owner per component" and means reopening finished Units
C. A mix: layered Units for the shared core (contract, server, projection, session, data) and one vertical Unit per epic for the screens
X. Other (please specify)

[Answer]: C, as agreed in chat. The person asked for Units that follow the epics. Epic 5 enabler work stays layered (foundations, server, web, Android board foundation, UI tests). Epics 1 to 4 are one Unit each on top of the Android board foundation. The owner of a shared component (`BoardSession`, `StationBoardViewModel`, `StationBoardScreen`, `AppNavigation`) is the Unit that first creates it; later epic Units extend it. **Mode:** chat

## Q2. [Architect] How many Units

More Units means more approvals, because each Unit has its own functional design, NFR design and code stage. Fewer Units means bigger reviews. Your stories are sized pessimistically, so the server and screen Units are already XL.

A. About 11 Units, as in the table above (Recommended)
B. Fewer, larger Units, about 6: one "foundations" Unit (contract, guardrails, catalogue), the server, the web, Android domain and data together, the screen and Nearby together, and the UI tests with the screen. Each Unit is XL
C. Smaller Units, about 14: also split the server into the public-calls Unit (US5.1) and the window, paging and mode Unit (US5.2, US5.8); split the session Unit into the reducer and the six small rules; and give the design system its own Unit
X. Other (please specify)

[Answer]: X. Other: nine Units. The first five Epic 5 Units become four: contract, guardrails and catalogue merge into one `u1-foundations` Unit (the person asked "can they be a single unit?"; server and web stay separate because the server is XL and web lands last, D20). The layout is: u1 foundations, u2 server board, u3 web board, u4 Android board foundation, u5 board-first page (Epic 1), u6 freshness and disruption (Epic 2), u7 modes, filters and row depth (Epic 3), u8 Nearby (Epic 4), u9 UI tests. **Mode:** chat

## Q3. [Delivery] What the Android screen work groups together

The screen Unit holds the design system, the view model, the screen and the navigation (US1.1 to US1.2, US2.1, US3.3). Two pieces of Android UI work could sit inside it or stand alone. They are in the table as their own Units.

A. Nearby (`NearbyFeature`, US4.1 and US4.2) and the UI tests (`BoardUiTestHarness`, US5.10) each get their own Unit, so Nearby can slip without holding the board back and the UI tests are written against a finished screen (Recommended)
B. Nearby is inside the screen Unit, and the UI tests stay their own Unit
C. Both are inside the screen Unit, so it covers every Android screen change
X. Other (please specify)

[Answer]: A. Nearby and the UI tests are each their own Unit (u8 and u9). **Mode:** chat

## Q4. [Delivery] What counts as a dependency between Units

The Unit graph is what Delivery Planning sequences. Two ways to draw it:

A. Draw only real dependencies: a Unit depends on another when its code or its tests need that Unit. So the server, the web, the Android projection and the Android data Units only depend on the shared contract Unit (and the projection Unit for the Android ones). Several Units then have no edge between them, and Delivery Planning applies your layer order (catalogue and server, then web, then Android) as its choice of sequence (Recommended)
B. Also draw the layer order as edges (server before web before Android `:domain` before `:app`), so the graph is one straight chain and nothing is independent
X. Other (please specify)

[Answer]: A. Only real dependencies. The Android epic Units are in one chain (u4, u5, u6, u7, u8) because they edit the same view model, screen and reducer files, so each builds on the last. **Mode:** chat

## Q5. [Architect] How the Units meet

The server, the web and the Android app never import each other's code. They meet through the HTTP answer of `/board` and the shared fixture folder (`apps/local-timetable/contract/board/`, ADR-013). One Unit (`u1`) owns the fixture and the written contract, and every other Unit asserts it.

A. The shared fixture and the written contract are the only coupling. Each Unit builds and passes its tests with only its own code, the Units it depends on, and the fixture. A check against the real running server stays a Build and Test activity after Construction (Recommended)
B. Also add an explicit end-to-end Unit that starts the real server and checks one Android request and one web request against it, so a mismatch is found inside Construction
X. Other (please specify)

[Answer]: A. The shared fixture and the written contract are the only coupling. **Mode:** chat

## Overhead reductions the person asked for (chat)

The person was concerned about the approval overhead of 11 Units and asked for these, which I recorded here and carry into the Unit plan:

- Skip `infrastructure-design` for every Unit (nothing new is deployed).
- Run `nfr-requirements` and `nfr-design` only for u2 (server board) and u6 (freshness, cache and disruption); skip them for the other Units.
- Run `functional-design` for u2, u4, u5, u6 and u7; skip it for u1, u3, u8 and u9.
- At Construction entry choose "Continue automatically" (completion approvals waived; plan approval before code and failures still stop for the person).
- Cap reviews at advisory for Construction. A review of u2 or u5 and u7 can still be asked for on request.

## Plan approval

Nine Units following the epics: u1 foundations (packaging), u2 server board (service), u3 web board (ui), u4 Android board foundation (library), u5 board-first page (ui), u6 freshness and disruption (ui), u7 modes, filters and row depth (ui), u8 Nearby (ui), u9 UI tests (library).

A. Approve Plan
B. Revise Plan
X. Other (please specify)

[Answer]: A. Approve Plan

**Mode:** chat
