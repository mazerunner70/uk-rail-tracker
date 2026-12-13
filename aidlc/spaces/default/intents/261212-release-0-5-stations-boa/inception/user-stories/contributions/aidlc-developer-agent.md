**Collaborator:** aidlc-developer-agent

## Contribution

Scope: implementability and sizing. Sizes use the brief's scale (XS under 0.5d, S 0.5 to 1d, M 1 to 2d, L 3 to 5d, XL over a week) for one developer, test-after, and include the tests the Testing Posture demands. Code checks were done against `trainViews.ts`, `sqliteSchema.ts`, `cif.ts`, `StationVBoard.kt` (`:domain`), `StationDetailViewModel`, `McaBoardMappers`, `DepartureRepositoryImpl`, `FavouritesStore`, `NearbyViewModel` and `FusedLocationProvider`.

### 1. Size per story (as drafted, and after my proposed splits)

| Story | As drafted | Why | Proposed |
|---|---|---|---|
| US1.1 Board-first layout | M | A screen shell, but AC1.1.2 lists controls that other stories deliver (mode control US3.1, chips US3.2, freshness US2.1, disruption chip US2.3, pin star US3.4). It cannot be "done" until those exist. | M. Make AC1.1.2 a layout contract: US1.1 delivers header, overflow bottom sheet and the row list slot; each control is added by its own story into its reserved slot. |
| US1.2 Dense rows | L | The AC list hides the whole Android board rewrite (new row model with separate scheduled/expected, strict modes, service-day sort, cancelled retained). See gap G1. | M once the enabling Task (new US5.5) exists. L if it stays inside US1.2. |
| US1.3 TalkBack phrase | S | Pure phrase builder plus `semantics` merge. Five unit cases. | S (XS for the builder, the rest is wiring). |
| US1.4 Empty states | S | Three-way classifier in the projector. | S, but see dependency fix D3. |
| US2.1 Auto-refresh and freshness | M | Foreground-only loop (lifecycle STARTED), 15s plus/minus 3s jitter, no overlapping requests, state machine, keep UI state across refresh. Needs an injectable clock and scheduler. | M |
| US2.2 Instant open from saved copy | M, can slip to L | New board cache store, repository reshaped to return the raw board (G1), cache versioning, bounded eviction, destructive-migration test, timing sign-off. | M after US5.5. Treat as L if the repository change is hidden here. |
| US2.3 Disruption chip | S | I did not find the "existing disruption derivation" on the files I read; confirm where it lives. | XS if it exists, S if it must be re-derived per station. |
| US3.1 Departures/Arrivals | S | Strict-mode filter is a compare of `originCrs`/`destCrs` with the board CRS. Risk is the server window (see R2). | S |
| US3.2 Filter chips and row depth | L, hides 3 pieces | Chips and All/Next 60 min/Show more paging; `Calling at…` (search-as-picker returning a result: search is a five-flow picker, so it needs a result contract); empty-state wiring. | Split: US3.2a chips All and Next 60 min plus Show more (M); US3.2b `Calling at…` (S to M). |
| US3.3 Earlier today strip | L | Back-paging by 60 min, cutover stop, service-day clock logic on both sides, dimmed rows, hidden under Next 60 min. Most cost is server (R1). | M for the client, assuming US5.1b. The story as a whole is L. |
| US3.4 Pin star and Toward ★ | L, hides 2 stories | Pin star is XS-S. `Toward ★` is up to 5 requests merged each 15s refresh, with per-favourite paging, partial failure and an ordering problem in the store (R5). | Split: US3.4a pin star (XS to S, Should); US3.4b `Toward ★` (M, Should). |
| US3.5 Expand row | M | `/service` and `ServiceDetailProjector` already exist, so it is wiring plus per-row state and an inline error. | S to M |
| US3.6 Calling hint | S | Open design point; likely omitted (`BoardTrainRow` carries `reachedCrs`/`nextCrs`, not a stop list). | XS if omitted by data, S if "via last stop before destination" from existing fields. Spike first. |
| US4.1 You're here | S | `Station.kt` already carries `accuracyMetres`, but `FusedLocationProvider` accepts a last-known fix up to 2,000 m accuracy and the use case does not expose accuracy. Plumbing plus age check. | S |
| US4.2 Peek | S | One extra board request. See D5 on "in parallel". | S |
| US5.1 Server clean and windowed board | XL-risk, drafted as one Task | Three different jobs: (a) public-calls filter and contract (small), (b) window/limit/mode/paging flags, (c) service-day ordering (hard, R1). | Split: US5.1a clean calls plus field/contract tests (S); US5.1b window, limit, mode, `hasMore` flags, service-day key (L, XL if the service-day spike goes badly). |
| US5.2 Web and catalogue in step | L | Four separate jobs: web FR7.1 fixes, shared board fixture (three implementations, two languages), Android name trim plus asset version bump, catalogue agreement test. | Split: US5.2a web fixes plus shared board fixture (M); US5.2b catalogue trim plus agreement check (S). |
| US5.3 Timing logs | S | Helper (`TimingSink`, no-op in release) is XS; the hook points are in screens/ViewModels that other stories own. | S |
| US5.4 Guardrails | M, spread-risk | `.editorconfig`, secret scanning, dependency alerts are XS and not code (GitHub settings; no AC can prove them in the repo). The CI workflow is S. The unknown is the web type-check: the web app has never been type-checked (`dom.ts` 1.8k lines), so first-run error count is unknown. | M to L. Time-box and, if needed, fix only errors or use a scoped `tsconfig`; state it. |
| New US5.5 Android board domain and repository (see G1) | n/a | n/a | M to L (about 3d) |

Total for a first estimate (Must plus Should, with splits): roughly 30 to 38 developer days. Must Have alone is roughly 22 to 28 days. The release is not a one-week slice; Delivery Planning should know this.

### 2. Hidden work and missing stories (gaps)

**G1. The Android board rewrite has no home (new Task US5.5, blocks US1.2, US1.4, US3.1, US3.2a, US3.3, US4.2).** Today `DepartureRepositoryImpl.getBoard` returns an already-projected `DepartureBoard` (10 rows, departures only, `fromCache = false`) built by `StationBoardProjector`. The new screen needs the raw `BoardAnswer`, so that mode switching (AC3.1.1), the cache (AC2.2.1), the earlier strip and `Next 60 min` can re-project against the clock. Required, in `:domain` (not `:app`, per the Code Style note on two `StationVBoard.kt` files and KDD-002):
- A board model with scheduled and expected times separate, strict modes, service-day sort key, upcoming test, cancelled retained, empty-state classifier, row stable key.
- `DepartureRepository` gains a raw-board call; `HomeViewModel` and `HomeRefreshWorker` keep working on the old call (AC: Home behaviour unchanged, characterisation test).
- Retire the silent drops in `toVBoardRow` (`placeCrs` blank, `sortHhmm` null return null). AC1.2.6 cannot hold otherwise.
- Replace `isUpcomingHhmm`'s plus/minus 12 hour wrap with the service-day key.
AC for the Task: the shared fixture passes; no UI change.

**G2. The load gate sits in front of every board call.** `TimetableLoadGate.ensureReady()` can poll up to 60 times at 1 s before a board request. That conflicts with "never blank" (NFR3), with AC2.2.2 (live request starts at once) and with the 15 s refresh. Add an AC to US2.1/US2.2: the cached board paints before the gate runs, and a refresh tick never waits on a full gate cycle (a failed tick reports Stale and retries on the next tick).

**G3. Android time base.** `StationDetailViewModel` formats with `ZoneId.systemDefault()`. Service-day logic must use Europe/London through an injected clock (AC2.1.2, AC3.3.5). Add an AC to US3.3/US5.5: all "now" use a London clock; device zone is irrelevant. Add a design note that the cutover arithmetic works on HHMM labels (`(minutes - cutover) mod 1440`), so clock-change nights (23 or 25 hour days) are a known, accepted inexactness for `Next 60 min`.

**G4. Cache entry safety.** Add ACs to US2.2: a cache entry from a previous calendar date is discarded; an entry that fails to parse or has an older schema version is dropped, not crashed on; entries are keyed by CRS only and hold the raw board, not the projection. See R3 for the store choice.

**G5. Given/When/Then.** `inception.md` ("User Stories") and `team.md` both say acceptance criteria are Given/When/Then. The draft uses flat statements. Either record an explicit team decision that the AC1.x style is accepted, or convert (mechanical, but it changes every AC and must be done before IDs are cited in Jira).

**G6. Server mode parameter and paging flags (see R2).** Without them the "switch mode without a new request" AC does not work with a windowed payload.

**G7. A written board contract.** AC5.1.7 says "the written contract" but none exists. Add a deliverable: a short contract doc under `docs/kdd/` (glossary first) listing the `/board` fields, the new parameters and the 400/503 bodies, plus one golden JSON fixture used by the server, `fe` and the Kotlin DTO tests (see R6).

**G8. Station-data release note.** `stations.xml` provenance (Open Question 5) is not a story; add an XS to US5.2b: record the source and licence in the contract doc.

### 3. Acceptance criteria that are impossible or very costly against the real code

**R1. Service-day ordering (AC5.1.4, AC3.3.5, AC3.3.6) is the single costliest item.**
- `boardTimeSortKey` is minutes of day. `buildBoardAnswer` takes `clock.calendarYyymmdd()`, which is the London calendar date, and reads `service_day` for that date only. At 03:30 the server asks for today's calendar date, not the previous service day.
- Correct service-day membership is instant-based: a service belongs to the service day of (run date plus the day offset of its board stop, using the existing "time earlier than origin is next day" rule) minus the cutover. A train running on D+1 at 00:10 belongs to service day D; a D train with a stop at 02:00 on D+1 does too; a D train that originates at 02:00 belongs to D-1. The draft's "services after midnight sort after services before midnight" is only a sort rule and does not select the right rows.
- The requirements say the loaded timetable is a single day. If the loaded database holds only run date D (rows from D+1 are absent), a service that originates at 00:10 on D+1 is not on the board at 23:50 at all, and AC3.3.5 ("Next 60 min includes 00:10") holds only for cross-midnight tails of D services. At 03:30 the AC3.3.6 "previous service day" board needs D rows, which are gone if the 04:00 MCA load has already replaced them.
- Recommendation: (a) a one-day spike (S) to confirm which run dates `service_day` really holds and when the daily load runs relative to the cutover; (b) reword AC5.1.4/AC3.3.5/AC3.3.6 to "services present in the loaded timetable", with fixtures that include a cross-midnight tail and, if the data allows, D+1 pre-cutover rows; (c) add the key as a pure function (`serviceDayKey(boardTime, originTime, cutover)`) tested from the shared fixture. Size 2 to 3 days of the L for US5.1b.

**R2. Window plus limit plus mode (AC5.1.3, AC3.1.1, AC3.2.2).** A windowed payload limited to N rows by `boardTime` mixes departures and terminating arrivals. Then the strict Departures filter yields fewer than 10 rows, and Arrivals from the same payload is short or empty, so AC3.1.1 ("same payload, no new request") and AC3.2.2 ("next 10") cannot both hold.
- Recommendation: US5.1b adds an optional `mode=departures|arrivals` (default: today's behaviour), applied before the limit, and returns `hasMoreAfter` and `hasMoreBefore` (additive fields, so NFR4 holds) so the client knows whether to show "Show more" and whether the strip reaches the cutover (AC3.3.3). AC3.1.1 becomes "switching mode re-projects the cached full-day payload without a request when no window was used, otherwise makes one request for the other mode, never blank".
- Paging cursor: "after a given time" with a limit needs a tiebreak (many trains share a minute). Define the cursor as `(sortKey, serviceKey)` or "after inclusive, client de-duplicates by service key". Add an AC.

**R3. Board cache outside Room (AC2.2.1 to AC2.2.4).** Feasible, but not as DataStore Preferences. DataStore loads the whole file into memory and rewrites it per edit; a full-day board for a busy station (the `/board` payload carries calling points per service) times the bound (say 10 stations) would be slow and risks the 1 s warm target. Recommended: one small JSON file per CRS under `filesDir/board-cache/`, written atomically (temp then rename), with a LRU/oldest-first bound and a schema version in the file. Size S inside US2.2. AC2.2.4 is then trivially true (not in Room) and the test is "cache directory is independent of `AppDatabase`; Room wipe does not delete it".

**R4. `Calling at…` public-call matching (AC3.2.5, AC5.1.5).** `pairMatchesCallingPoints` is shared with the `/pair` route. Changing it to public-call-only changes the existing pair view. Add a parameter or a separate function and a test that `/pair` is unchanged. The schema already has `calling_points.activity` (`call`, `pass`, `origin`, `destination`), set to `pass` when both public times are null (`cif.ts`), so AC5.1.1 is a one-clause SQL change plus a fixture. A cancelled service already goes through the same pair check in the code (it loads calling points for cancelled rows); AC5.1.5's "otherwise left out" is the current behaviour, so it only needs a test.

**R5. `Toward ★` "most recently pinned" (AC3.4.4) is impossible with the existing `FavouritesStore`.** It is a `stringSetPreferencesKey`, returned sorted alphabetically. There is no pin order. Options: (a) change the store value to an ordered JSON list with a one-time migration of the old set (legacy entries get alphabetical order, new pins append); still "the existing store, no second store" (S, belongs to US3.4a); (b) rewrite the AC to "at most 5 favourites, alphabetical". I recommend (a).
- Cost note: 5 requests each 15 s, each doing the `loadEventTagsByGuid` scan of `applied_updates` plus per-service `loadCallingPoints`. Acceptable on local Docker, but flag as a risk. A cheaper design is `toCrs` accepting a comma list (OR) in US5.1b, giving one request, one merge point and consistent paging. That would change FR5.3 and AC3.4.4, so I raise it as an option, not a demand. If kept, add: per-favourite requests use the same window and limit; the merged page is the top N of the union (correct, since each favourite's top N contains its share); the merged list de-duplicates by service key; partial failure keeps good results (AC3.4.5) and the freshness state is `Stale` when any request fails, with an AC.

**R6. Contract tests (AC5.1.7) and shared fixtures (AC5.2.2).** Cheap if designed as one golden JSON file (real server output over synthetic fixtures, checked in) asserted by: server (output equals golden), `fe` (type guard/parse), Kotlin (`LocalTimetableApiClientTest` already uses MockWebServer). The shared service-day fixture is a JSON file read by node:test and JUnit. Gotchas: the Android workflow only triggers on `apps/local-timetable/android/**`, so add the fixture path to its filter; and put the fixture where Gradle tests can read it as a test resource (copy task) rather than by a relative path. Size S to M. Avoid a JSON-Schema library; a hand-written shape check is enough.

**R7. Catalogue agreement test with "small synthetic fixtures" (AC5.2.4) does not test drift.** A synthetic fixture only tests the comparator. Real drift is between the three real files (2,612 stations; the 54.7 MB JSON parses in about a second in Node, so it is feasible). Recommendation: unit-test the comparator with synthetic fixtures (keeps team.md compliant), and add a `check:catalogue` script that runs the comparator on the three real files, run by the new CI workflow when any of the three paths change (path-limited, so it does not slow the default `pnpm test`). Say so in the AC.

**R8. Android catalogue trim (AC5.2.3).** A trim alone does not reach existing installs. `STATIONS_ASSET_VERSION` must be bumped to 3 to re-import (the 54.7 MB first-run path). `replaceAll` is deleteAll/insertAll on `stations` only, so the journey log is safe. Add the bump and a parser test with a trailing-space name to the AC.

**R9. Pure UI AC1.1.6 (3 to 6 rows).** An upper bound of 6 is unnatural: showing 8 is better. Reword to "at least 3 rows visible (count recorded)". The 3 to 6 range matches NFR9 as written, so if NFR9 stays, say that it is a measured note rather than a pass/fail upper limit.

**R10. Nearby peek (AC4.2.2).** The closest station is known only after location and catalogue produce the list, so "made in parallel with the list" is not literally possible. Reword to "starts as soon as the closest station is known and never blocks painting the list". Do not use the 15 s refresh for the peek.

### 4. Dependencies and Task-blocks-Story links

- **D1.** Keep: US5.1 blocks US1.2, US3.2, US3.3. After the split: US5.1a blocks US1.2; US5.1b blocks US3.1 (mode), US3.2a, US3.2b, US3.3, US3.4b, US4.2 (soft, needs clean calls). Add: US5.5 blocks US1.2, US1.4, US3.1, US3.2a, US3.3, US4.2.
- **D2.** US5.3 "blocks US2.2 sign-off": acceptable, but make it a precursor not a successor. Land the timing helper first (XS), and let US2.1/US2.2 call it; otherwise US5.3 needs the screen and the cache that US2.2 needs it to measure. AC5.3.1 "poll to refreshed screen" also needs US2.1. Record one measurement pass (AC2.2.6 and AC5.3.5 are the same action; keep it in one place).
- **D3.** US1.4 depends on US3.2 (AC1.4.3 "no match" with a filter). That breaks "independently testable". Move AC1.4.3 into US3.2a and let US1.4 cover only no-data and no-more-today.
- **D4.** US2.1 depends on US2.2 only for the `Cached` label. Make US2.1 own the state machine (input flag `fromCache`), so US2.1 can ship first and US2.2 flips the flag. Then there is no story-to-story order requirement.
- **D5.** US3.4b depends on US3.4a (pin) and US3.2a (chip row). US3.6 and US3.5 depend on US1.2 only.
- **D6.** US4.1's header subtitle depends on US1.1's header. Split verification: the Nearby card AC stands alone; the header AC (`CRS · distance · You're here`) is verified after US1.1.
- **D7.** Suggested construction order given test-after and the layer order in `team.md` (catalogue and server, then web, then Android `:domain`, then `:app`): US5.2b, US5.1a, US5.1b, US5.2a, US5.5, US5.3, then Android stories: US1.2, US1.1, US1.3, US1.4, US2.2, US2.1, US3.1, US3.2a/b, US3.3, US4.1, then Should/Could.

### 5. Other small edits

- AC1.2.1 mentions the calling hint "when US3.6 ships": fine, but US3.6 is Could and US1.2 should not carry a conditional.
- AC3.1.3/US3.1: a service whose origin and destination equal this station (a loop) shows one board time only; record as a known limit.
- AC2.1.5: "existing handling" is currently `AskResult.Kind.TrainFailure` with a reason string; add an AC that the four reasons map to the "timetable not ready" message and never clear a good board (US2.1 has this, but the Kotlin client's `FAILURE_REASONS` and the new gate behaviour in G2 must be in the test).
- AC2.1.6 requires a stable row key. Cancelled rows have no `serviceGuid`; use `trainUid` plus scheduled time. Add to US5.5.
- US5.1 INVEST says "testable with small synthetic fixtures": the three existing synthetic `.mca` fixtures in `server/test` are the right base; add one with an `OP` (operational) stop and a pass-through stop.
- Add the Jira-side check that Epic 5 exists in Jira before the epic-page match is claimed (the stories file says it is not on the Confluence page).

## Positions

- AGREE: Three personas and a Dev-persona Epic 5 for backend and invisible work, because the Jira ways of working make those Tasks.
- AGREE: Medium granularity with MoSCoW A, since splitting the L stories gives about 25 backlog items and each remains testable.
- AGREE: The five edge-case rulings (Stale after failed first refresh, strict modes Android only, strip hidden under Next 60 min, chips disabled in Arrivals, cap of 5 favourites), with the store caveat in R5.
- AGREE: Task US5.1 blocking US1.2, US3.2 and US3.3, provided it is split into US5.1a and US5.1b as in D1.
- AGREE: Board cache outside Room; the destructive migration and the journey log argument holds, provided the store is file-based (R3).
- OBJECT: US5.1 as one Task. It hides the service-day ordering (R1) and the window/mode/paging work (R2); size L to XL as drafted.
- OBJECT: US3.2 and US3.4 as single stories. Each hides at least two stories (see the size table) and would run 3 to 5 days.
- OBJECT: US5.2 as one Task. Four jobs, two languages; split into US5.2a and US5.2b.
- OBJECT: No story or Task owns the Android board domain and repository rewrite. Add US5.5 (G1); otherwise US1.2, US2.2 and US3.x are all under-sized.
- OBJECT: AC3.4.4 "5 most recently pinned" cannot be met by the current `FavouritesStore` (an unordered string set). Change the store value to an ordered list or relax the AC (R5).
- OBJECT: AC5.2.4 "using small synthetic fixtures" cannot detect drift among the three real lists. Add a real-file check script run by CI (R7).
- OBJECT: AC3.1.1 "switch mode without a new request" is inconsistent with AC5.1.3 and AC3.2.2 (windowed, limited payload) unless the server accepts a mode parameter (R2).
- OBJECT: AC1.4.3 sits in US1.4 but needs US3.2; move it to US3.2a so US1.4 stays independent (D3).
- OBJECT: AC5.1.4, AC3.3.5, AC3.3.6 read as a sort rule; they need a defined service-day key and a data check on what the loaded database holds at 23:50 and 03:30 (R1).
- OBJECT: US1.1 AC1.1.2 lists controls delivered by five other stories; recast as a layout contract (size table).
- OBJECT: AC4.2.2 "in parallel with the list" is not possible, since the closest station comes from the list (R10).
- OBJECT: Acceptance criteria are not in Given/When/Then, which `inception.md` and `team.md` require (G5); either convert them or record the exception.
