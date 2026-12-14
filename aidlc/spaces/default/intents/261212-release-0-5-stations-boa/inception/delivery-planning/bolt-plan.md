# Bolt Plan: Release 0.5 "Stations & boards"

The order in which Construction builds the nine Units, grouped into Bolts. A **Bolt** is one build pass over a piece of the work that ends in something that runs and passes its checks. In this plan every Bolt is exactly one Unit, one squash commit on `main` and one pull request. Inputs: `requirements.md`, `stories.md`, `mockups.md`, `components.md`, `unit-of-work.md`, `unit-of-work-dependency.md`, `unit-of-work-story-map.md`, `contract-summary.md`, and the team practices in `team.md` and `project.md`. Your answers are in `delivery-planning-questions.md`.

## Glossary

| Term | Meaning |
|---|---|
| Bolt | One build pass over one Unit (here), ending in code that runs and passes its checks: one squash commit, one pull request. Named `B1` to `B9` in build order. |
| Unit, `U1` to `U9` | A piece of the work that is designed, built and tested together (`unit-of-work.md`). |
| Confidence hypothesis | What shipping the Bolt will prove or disprove, written so it can be checked. |
| Verification command | One project check that is run at the end of every Unit to prove it works. It is proposed and approved separately (see "Construction entry"). |
| Pre-Construction pull request | The pull request that carries the Inception record and the documents before any Unit is built, so each Bolt's pull request holds only its own work. It is not a Bolt. |
| Sonar gate | The SonarQube analysis that runs when a pull request is opened (`.github/workflows/build.yml`). |

## The sequence

| Bolt | Unit | Size | Depends on | Stories (Jira) | Why here |
|---|---|---|---|---|---|
| B1 | U1 u1-foundations | L | none | US5.1 contract and fixture part (SCRUM-27), US5.5 (SCRUM-31), US5.7 (SCRUM-33), US5.9 (SCRUM-35) | Everything asserts the fixture and runs in the CI it creates |
| B2 | U2 u2-server-board | XL | B1 | US5.1 server part (SCRUM-27), US5.2 (SCRUM-28), US5.8 (SCRUM-34); server parts of US1.2 (SCRUM-11), US3.1 (SCRUM-17), US3.4 (SCRUM-20), US3.8 (SCRUM-24) | Largest and riskiest: the contract and the data fixes land first |
| B3 | U3 u3-web-board | M | B1 | US5.4 (SCRUM-30); web part of US1.2 (SCRUM-11) | Keeps the web screen working next to the server change it depends on |
| B4 | U4 u4-android-board-foundation | L | B1 | US5.3 (SCRUM-29), US5.6 (SCRUM-32); domain parts of US1.2, US1.4 (SCRUM-13), US3.1, US3.4 | Foundation for every Android Unit |
| B5 | U5 u5-board-first-page | XL | B4 | US1.1 (SCRUM-10), US1.2 (SCRUM-11), US1.3 (SCRUM-12), US1.4 (SCRUM-13) | First visible board on the phone; creates the files B6 to B7 and B9 extend |
| B6 | U6 u6-freshness-disruption | M | B5 | US2.1 (SCRUM-14), US2.2 (SCRUM-15), US2.3 (SCRUM-16), AC1.3.6 of US1.3 | Freshness and the saved copy; takes the NFR1 timing record |
| B7 | U7 u7-modes-filters-depth | XL | B6 | US3.1 to US3.8 (SCRUM-17 to SCRUM-24) | The largest epic: modes, filters, paging, pins |
| B8 | U9 u9-board-ui-tests | L | B1, B7 | US5.10 (SCRUM-36) | Pulled ahead of Nearby so the Robolectric unknown is settled early and B9 is tested on it |
| B9 | U8 u8-nearby | M | B7 | US4.1 (SCRUM-25), US4.2 (SCRUM-26) | Smallest and best understood epic; goes last |

Every Bolt traces to its Unit and every Unit to its stories, so all 27 stories are covered.

## The first demo

The classic scope leaves the walking-skeleton ceremony off, so no Bolt carries a separate skeleton checkpoint. The first time the whole stack connects is **B5**: a Station page on the phone showing a service-day board from the real server contract. It is named here only so you know when to expect the first end-to-end look; its checkpoint is the ordinary Unit checkpoint.

## Bolt details

Each Bolt has the shared Definition of Done below plus the Unit-specific evidence in its entry.

### Shared Definition of Done

- Every story the Unit carries has all its acceptance criteria met or marked not applicable, with the reason.
- The Unit's tests are green and, for TypeScript layers, the type-check passes. The existing tests still pass (the baseline taken before Code Generation).
- The intent's verification command passes at the Unit's checkpoint.
- The Unit's pull request lists the stories it touched, and its title carries their SCRUM keys. Each story's Jira issue is moved and commented (what was built, the Unit, the pull request).
- After the pull request is opened, the Sonar gate result is read. Findings are fixed in the same Bolt, or each one left open is recorded with a reason in the pull request. This is added from your answer to question 5.
- After the pull request is merged, the SonarQube analysis of the `main` branch is checked and its issues are assessed before the next Unit starts. Each issue is fixed, or recorded (in a Jira item or the next Unit's plan) with a reason it is left open. The next Unit does not start until this assessment is done. (Changed 2026-12-14 at the human's request.)

### B1: u1-foundations

- **Includes:** U1. Walking-skeleton marker: no.
- **Unit-specific done:** the fixture folder `apps/local-timetable/contract/board/` with its loader and minimum case set; the contract written as a KDD in `docs/kdd/`; `check:catalogue` passing; the web type-check script; the path-limited CI workflow running server, web, fixture and catalogue paths; the Android workflow also watching the fixture folder; secret scanning and dependency alerts turned on (pasted `gh` output).
- **Confidence hypothesis:** the one shared fixture can be asserted by the server, the web mapper and the Kotlin domain code, and CI runs all of it, so later Bolts can trust a green run.
- **Expected demo:** a pull request where CI runs the fixture loader tests, `check:catalogue` and the web type-check and goes green; the catalogue check fails when one list is edited alone.
- **Notes:** the `tsc --noEmit` first-run error count is unknown, so the type-check work is time-boxed (scoped by a `tsconfig` if noisy). Contract Design left the C4 field names for this Bolt.

### B2: u2-server-board

- **Includes:** U2. Walking-skeleton marker: no.
- **Unit-specific done:** `/board` in service-day mode and legacy mode as in contracts C1 and C2; `/service` as in C3; the CIF loader fix for the `0000` times (Rules A and B); the run-date storage on calling points and applied updates (Data rule 3); the known-station check and the 503 behaviour; the server row ceiling; all `server`-scope fixture cases pass.
- **Confidence hypothesis:** the server can answer a full service day in one pass, within the NFR1 and NFR10 budgets, while the web screen and the journey screens keep their answers.
- **Expected demo:** a `curl` of `/board` for a busy station (for example BHM) in both modes, showing public calls only, service-day order and the paging flags.
- **Notes:** Functional Design, NFR Requirements and NFR Design run for this Unit. Open here: the NFR10 cost budget, the `/pair` behaviour on a stop that is now a pass, the forecast check for next-date calls (N-05). The real-database check needs the raw `.mca` file (see the dependency map); fixtures cover the loader until then.

### B3: u3-web-board

- **Includes:** U3. Walking-skeleton marker: no.
- **Unit-specific done:** the web screen keeps a future cancelled row, hides a past one, sends no window or limit; every `web`-scope fixture case passes; `stopTime.ts` stays a byte copy of the server copy; the existing web tests and the type-check pass against the additive server answer.
- **Confidence hypothesis:** the existing web screen tells the same story as the phone against the new server answer, with no change to the screen itself.
- **Expected demo:** the web screen showing the same rows for one station as the `/board` golden response.
- **Notes:** Code Generation only (no design stages).

### B4: u4-android-board-foundation

- **Includes:** U4. Walking-skeleton marker: no.
- **Unit-specific done:** `ServiceDayClock`, `BoardProjector`, `BoardRepository`, `BoardTimingRecorder`, and the client's new `/board` parameters; the `android` and `explore` fixture cases pass in `:domain`; every time test also passes under another JVM default zone; `LegacyDepartureBoard` is pinned by a characterisation test and not changed.
- **Confidence hypothesis:** the London clock and the service-day order give the same answers on the phone as on the server for every shared case.
- **Expected demo:** `:domain` tests running the shared fixture and the timing log lines for a board load in a debug build.
- **Notes:** land the timing recorder first so later Bolts can call it. Functional Design runs for this Unit.

### B5: u5-board-first-page

- **Includes:** U5. Walking-skeleton marker: first demo (see above).
- **Unit-specific done:** `station/{crs}` opens the new board from Nearby, Search and Home; the header, dense rows, loading and message panes, the Station info sheet; `BoardSession` and `StationBoardViewModel` first versions with the extension slots for freshness, disruption, paging, cache, pins and You're here; `StationDetailViewModel` and its tests replaced; one merged accessibility phrase per row.
- **Confidence hypothesis:** the reducer sketch with extension slots is enough that B6, B7 and B9 add behaviour without rewriting earlier code.
- **Expected demo:** open a station on a device or emulator and see the board with real server rows; manual check recorded because instrumented tests stay off.
- **Notes:** Functional Design includes the full reducer sketch (events, state, effects). The old Station Detail tests are replaced here, so the Bolt carries the regression-risk of Android code that has little test cover today.

### B6: u6-freshness-disruption

- **Includes:** U6. Walking-skeleton marker: no.
- **Unit-specific done:** 15-second foreground refresh and the 120-second stop; the freshness pill and its announcements; the saved copy (`BoardCache`, ten stations); the dismissible disruption chip on upcoming rows; refresh keeps the rows being touched.
- **Confidence hypothesis:** the board paints from the saved copy first and replaces it with live rows, and the first-paint median stays within NFR1.
- **Expected demo:** open a station with the network off (saved copy and the Cached pill), then on (Live).
- **Notes:** NFR Requirements and NFR Design run here. The NFR1 timing evidence is taken here and recorded once; B7 checks its up-to-10 requests against it.

### B7: u7-modes-filters-depth

- **Includes:** U7. Walking-skeleton marker: no.
- **Unit-specific done:** the mode switch and the chip row; `BoardPagePlanner` (windows, Show more, the Earlier strip, the favourites fan-out, at most 5 requests per window and 10 per refresh); the Calling at picker; ordered favourites with migration; expanded rows with calling points; Track train.
- **Confidence hypothesis:** the stateless paging with a growing limit works on real data for the six busiest stations, with the request count inside the NFR1 timing record from B6.
- **Expected demo:** switch Departures and Arrivals at a busy station, page earlier and later, filter with Toward and Calling at.
- **Notes:** the largest Android Unit and the second extender of the shared files. Functional Design runs; no NFR stage of its own.

### B8: u9-board-ui-tests

- **Includes:** U9. Walking-skeleton marker: no.
- **Unit-specific done:** `BoardUiTestHarness` on JVM Robolectric with the Compose test rule; row, font-scale, 48 dp target, merged-element, scroll and announcement checks; the Android workflow runs them and a failure blocks the merge; the practices amendment for Robolectric (D21) recorded at the start of this Bolt.
- **Confidence hypothesis:** Compose UI tests run on the JVM in CI with no device, so UI regressions in B9 and later work are caught before merge.
- **Expected demo:** the CI run on the pull request showing the UI test results, and a deliberately broken row failing it.
- **Notes:** AC5.10.3 to AC5.10.5 are vague about what the harness can assert; the Code Generation plan states what it can prove. Real font rendering and a real TalkBack run stay a stated residual.

### B9: u8-nearby

- **Includes:** U8. Walking-skeleton marker: no.
- **Unit-specific done:** `YouAreHereRule` (closest station within 200 m, accuracy 100 m or better, fix not older than 2 minutes); the Nearby closest card and the one-line peek (one Departures request, three rows, not polled, cancelled on leave); the header subtitle `CRS · distance · You're here`. Location stays on the device.
- **Confidence hypothesis:** Nearby can say you are at a station and show the next train without slowing the list.
- **Expected demo:** Nearby with a mocked location at a station showing the card and the peek.
- **Notes:** Code Generation only. The last Bolt; Build and Test then runs once across all nine Units.

## Construction entry

Settings to apply when Construction starts (the person confirms them at that point):

- Walk order: unit-major, serial, checkpoints on, as already recorded.
- Continue automatically through each Unit's ordinary completion approvals; Plan Approval before code and any failure still stop for you.
- Cap reviews at advisory; a review of U2, U5 or U7 can be asked for on request.
- The practices amendment for Robolectric (D21) is recorded at the start of B8.

## Order check against the dependency graph

The sequence B1, B2, B3, B4, B5, B6, B7, B8, B9 is a valid topological order of `unit-of-work-dependency.md`: U2, U3 and U4 follow U1; U5 to U7 follow U4 in a chain; U9 follows U1 and U7; U8 follows U7. There is no deviation from the dependency order. The one deviation from the team's layer order is that U9 (a test Unit) is built before U8 (a feature Unit); the reason is in `risk-and-sequencing-rationale.md`.
