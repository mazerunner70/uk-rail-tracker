**Collaborator:** aidlc-quality-agent

## Contribution

Scope of this review: testability of the draft acceptance criteria (ACs) under the team practice (Android unit tests only, tests tied to ACs, no manual device checklist, one emulator timing record), edge-case gaps, and requirement-to-story coverage.

### 0. Verdict in five lines

1. About 60% of the ACs can be written as a pass/fail test as they stand. Most of the rest need a sharper definition (a boundary, a tie-break, a precedence rule), not a different level.
2. Seven ACs cannot be verified under the practice as written: AC1.1.4, AC1.1.5, AC1.3.1, AC1.1.2, AC2.2.4, AC5.3.3 and AC5.4.4. Section 3 says what to do with each.
3. Three ACs conflict with other text: AC3.4.2 against AC3.4.4, AC3.1.1 against paging (AC3.2.2/AC3.2.3), and AC3.4.4's "most recently pinned" against a `FavouritesStore` that is a `Set`.
4. Every FR and NFR appears in some story's `Requirements:` line. NFR4, NFR5, NFR10 and parts of FR2.7a, FR2.10 and NFR6 are named but have no AC that tests them (section 6).
5. The ACs are plain statements. `team.md` (Testing Posture) and `phases/inception.md` (User Stories) both say Inception stories use Given/When/Then. Rewrite them (section 1).

### 1. Format and test-level tagging (applies to every story)

**Proposal F1 (format).** Rewrite each AC as one Given/When/Then line, or a short table where one rule has several cases. Example for AC2.1.3:
> **AC2.1.3** *Given* a board painted from the board cache and no live refresh completed, *when* the first live refresh fails, *then* the freshness state is `Stale` (not `Cached`) and the cached rows stay on screen. `[U]`

**Proposal F2 (level tag).** Add one tag at the end of every AC so Delivery Planning and Code Generation see which test proves it.

| Tag | Level | Where it runs |
|---|---|---|
| `[U]` | Android JVM unit test: projector, ViewModel reducer, mappers, phrase builder, cache class, `MockWebServer` client test, fake clock, fake repository, fake `FavouritesStore` | `:domain:test`, `:app:testDebugUnitTest` |
| `[C]` | Server contract test: HTTP response checked against the written contract, using small synthetic `.mca` fixtures | `node:test` via `tsx` |
| `[W]` | Web `node:test` with happy-dom | `fe/test` |
| `[F]` | Shared fixture: one JSON case file asserted by each implementation that claims the case | server, web, `:domain` |
| `[R]` | The one-off emulator record (NFR1; the row count is noted with it) | emulator, recorded once |
| `[E]` | Repository, CI or GitHub-setting evidence (script exit code, file exists, `gh api` output pasted into the test report) | CI or one-off |
| `[N]` | Not verifiable under the practice. Move it to a design constraint, or give it a unit-testable proxy | none |

Put the tag in `traceability.json` as `acId -> level`. Then NFR6 ("every changed Android behaviour has a test tied to its AC") can be audited mechanically: any Android AC tagged `[U]` must name a test in the Code Generation plan.

**Proposal F3 (fixed test conventions, stated once in the story file).**
- All time tests use an injected `Clock` and a fixed `ZoneId` of `Europe/London`. A test must also pass with the JVM default zone set to something else (for example `Pacific/Auckland`), which proves "London time" is explicit.
- Time comparisons are at whole-minute resolution, because board times are `HHMM`. "Now" is truncated to the minute before comparing (see AC3.1.4a).
- Ages and "Ns ago" use an injected monotonic source plus a stored wall-clock write time for cached boards (see AC2.1.10).

### 2. Cross-cutting findings

**X1. Paging versus "mode switch needs no request" (design hole, affects US3.1, US3.2, US3.3).**
- AC3.1.1 says switching Departures/Arrivals re-projects the same payload with no new request.
- AC3.2.2 and AC3.2.3 page by row limit and time window on the server. The server does not know the mode, and the two modes order by different times (departure versus arrival) and drop different rows (strict modes).
- A first page of 10 rows ordered by one time key will not contain "the next 10 upcoming arrivals". The same applies to the 10 in `Calling at…`, and to the "last 60 minutes" in the strip.
- Fix (wording). Reword AC3.1.1 to "Switching mode re-projects the loaded payload. If the loaded payload does not already hold a full page (10) of upcoming rows for the new mode, the board issues a page request, and shows the rows already available while it loads."
- The contract must also say which time key the window and limit use (`AC5.1.3a`).
- Test: a fixture station with a mix of start-here, end-here and through calls, with 12 upcoming in each mode; assert 10 rows in each mode after at most one extra request.

**X2. Edge cases whose answer the draft leaves open.**
- Delay arithmetic across midnight (23:58 booked, 00:03 expected is +5, not −1435).
- Strict-mode data rule (which fields decide "departs from" and "arrives at").
- Row-key and tie-break rule for identity-less cancelled rows.
- A cached board from a previous service day.
- First-load failure with no cache.
- Behaviour when the mode changes while `Toward ★` or `Calling at…` is active.
- Daylight-saving days.
- Cutover as the upper clip of `Next 60 min` at 03:30.

They are listed as extra ACs below. Each is a one-line decision plus a test.

**X3. The shared fixture and CI path filters can silently miss each other.**
- The existing Android workflow is filtered to `apps/local-timetable/android/**`.
- The new server/web workflow is filtered to server and web paths.
- A change to the shared fixture, the contract file or the shared 503-reason list runs neither side's partner suite.
- Extra AC5.4.6 (below) puts the shared-fixture directory in both path filters.

**X4. "Known unit-testability limits" the stories should state once.** Under "no Robolectric, no instrumented tests, no Compose tests":
- Room migrations cannot be run (AC2.2.4).
- Navigation graph wiring, TalkBack semantics merge (AC1.3.1), layout (two lines, 3 to 6 rows, `maxLines`), scroll position and `BuildConfig.DEBUG` wiring cannot be tested.
- Write these ACs against a pure state model (UI state, row model, sections list, nav-event) and name the residual wiring risk in the AC. Do not claim a test where none is possible.

### 3. AC-by-AC testability review and replacements

Verdicts: **OK** testable as written; **Tighten** testable once the wording is sharpened; **Re-level** needs a proxy or a different level; **Drop/Move** not verifiable, so move it to a constraint.

#### US1.1 Board-first layout

| AC | Level | Verdict | Replacement or note |
|---|---|---|---|
| AC1.1.1 | `[U]` | Tighten | *Given* entry events from Nearby, Search and Home station tap for `BHM`, *when* each is handled, *then* each emits the same navigation request `station/BHM` from one route builder, and the route table has exactly one board destination. Residual: nav-graph wiring is not covered. |
| AC1.1.2 | `[U]` on the UI state | Re-level | Test an ordered `sections` list on the screen state: `[Header, ModeControl, Chips, Freshness, DisruptionChip?, Rows]`. Do not claim a pixel-order test. Header fields (name, CRS, distance, pin, overflow, refresh) are the header model's fields. |
| AC1.1.3 | `[U]` | Tighten | *Given* a fresh board state, *then* `stationInfoSheetVisible = false` and the first-view model has no address, accessibility or map-link field. *When* overflow "Station info" is chosen, *then* the sheet model holds those three fields. |
| AC1.1.4 | `[U]` or `[E]` | Re-level | "No ticket, fee, advert or railcard element" cannot be tested as a negative on layout. Proxy: a JVM test scans the app's `strings.xml` and the board and Nearby UI models for `ticket|fare|advert|railcard|upgrade` and finds none. Mark the rest as a design constraint. |
| AC1.1.5 | none | **Drop/Move** | "Neon theme kept", "LED-style rows, not cards" is subjective. Move it to a constraint line. The testable core is the status colour tokens, which AC1.2.4 covers. |
| AC1.1.6 | `[R]` | Tighten | State the pass line, the device and the record. *Given* the emulator's default phone (record AVD name, API level, font scale 1.0, display size default) and a station with at least 3 services, *then* the first view shows 3 to 6 rows without scrolling. This is a recorded observation with a pass line. A miss is logged as a defect and is not a unit-test failure. Stations with fewer than 3 services are exempt (Q5.2). Note it uses the same one-off session as AC2.2.6, so no second device check is added. |

Extra criteria:
- **AC1.1.7** Refresh control. *Given* the header refresh control, *when* tapped, *then* exactly one refresh starts at once, the 15 s timer restarts, and a tap while a refresh is in flight starts no second request. `[U]`
- **AC1.1.8** Unknown station. *Given* a deep link or navigation to `station/ZZZ` (CRS not in the catalogue, or lower-case `bhm`), *then* the lower-case code is normalised to `BHM`, and an unknown code shows a "Station not found" state with no crash and no request. `[U]`
- **AC1.1.9** Pin star state. *Given* a station already in the favourites store, *then* the header shows the star filled, and toggling updates the store once. `[U]`

#### US1.2 Dense rows

| AC | Level | Verdict | Replacement or note |
|---|---|---|---|
| AC1.2.1 | `[U]` | Tighten | Split. (a) The row model exposes exactly two text lines: `line1` and `line2`. A test asserts the field set and the three `line1` parts. (b) "3 px" is density-dependent. Ask whether it means 3 dp. Constants in the row style are asserted as `STATUS_STRIP_DP = 3`. (c) "At most two lines" at large font scales is layout and is `[N]`. |
| AC1.2.2 | `[U]` | OK | Add: for every fixture row, `row.scheduled` and `row.expected` are separate non-empty values, and a row with scheduled equal to expected still carries both. |
| AC1.2.3 | `[U]` | Tighten | Platform is unknown when it is null, empty or only whitespace. All three show "—". Known platform strings (`4`, `1A`, `10B`) pass through unchanged. |
| AC1.2.4 | `[U]` | Tighten | The draft does not define "delayed". Define it: *delayed* means expected is at least 1 minute later than scheduled, computed across midnight (see AC1.2.7). Table-driven test: status to token (`OnTime -> cyan`, `Delayed -> amber`, `Cancelled -> magenta`), with `amber != magenta`. Words test: each status has a non-empty text label. |
| AC1.2.5 | `[U]` | Tighten | Define "deactivated" (use the existing field, name it). Test that a cancelled or deactivated row model has `isCancelled = true`, strip token magenta, `destinationStrikethrough = true`. The rendering of the strike is `[N]`. |
| AC1.2.6 | `[U]` | Tighten | *Given* a cancelled service whose time is before now in each of Departures, Arrivals and `Next 60 min`, *when* the projector runs, *then* it is not dropped: it is in the earlier-strip partition and never in the upcoming partition (matches AC3.3.4). Also run the server mapper, the Android mapper and the web mapper over the same cancelled fixture `[F]`. |

Extra criteria:
- **AC1.2.7** Delay arithmetic. *Given* scheduled 23:58 and expected 00:03, *then* the delay is +5. *Given* scheduled 00:02 and expected 23:59 (running early across midnight), *then* the delay is not +1437 and the row is not delayed. *Given* expected equal to scheduled, *then* `On time`. Decide and test early running: default proposal, a negative delay is shown as `On time` (cyan). *Given* no expected time and not cancelled, *then* the row shows the scheduled time only with a neutral status word (for example "Scheduled") in cyan, and the phrase says "scheduled". `[U]` `[F]`
- **AC1.2.8** Name resolution. *Given* a destination or origin CRS, *then* the row shows the catalogue name with whitespace trimmed (FR9.1). *When* the CRS is absent from the catalogue, *then* the row shows the CRS code. The row never shows a blank. `[U]`
- **AC1.2.9** Stable order and keys. *Given* two rows with equal time for the active mode, *then* order is deterministic: by scheduled time, then destination name, then platform. Each row has a key that is unique inside the board and stable across refreshes: the service identity when present, otherwise `scheduledTime|destinationCrs|originCrs|n` where `n` is the position among identity-less rows with the same prefix. Two refreshes of the same payload give identical keys and order. `[U]`

#### US1.3 TalkBack phrase

| AC | Level | Verdict | Replacement or note |
|---|---|---|---|
| AC1.3.1 | none | Re-level | "One focus stop" is a Compose semantics-merge behaviour and has no JVM test. Proxy: the row model exposes exactly one `spokenPhrase` string and no per-element content descriptions. State the residual wiring risk. |
| AC1.3.2 to AC1.3.5 | `[U]` | Tighten | Give the exact templates and test as a table (below). The draft shows one example only. |
| AC1.3.6 | `[U]` | Tighten | "All five cases" is not listed. Enumerate. For "never colour alone", the testable statement is: every status value maps to a non-empty phrase fragment. |

Phrase table (exact strings, one test row each):

| Case | Phrase |
|---|---|
| Dep, on time | `18:42 to Birmingham New Street, platform 4, on time` |
| Dep, +1 | `18:42 to Birmingham New Street, platform 4, one minute late` |
| Dep, +2 | `…, platform 4, two minutes late` |
| Dep, +65 | `…, one hour five minutes late` (decide: or "65 minutes late"; pick one) |
| Dep, no platform | `…, platform not known, …` |
| Dep, cancelled | `18:42 to Birmingham New Street, cancelled` (platform omitted, or "platform not known"; pick one) |
| Arr, on time | `18:42 from Wolverhampton, platform 2, on time` |
| Arr, cancelled | `18:42 from Wolverhampton, cancelled` |
| No expected time | `18:42 to …, platform 4, scheduled` |

Extra criterion:
- **AC1.3.7** The phrase never contains "—" or the strings `null` or `NaN`, and uses singular "minute" for exactly one. `[U]`

#### US1.4 Empty states

| AC | Level | Verdict | Note |
|---|---|---|---|
| AC1.4.1 | `[U]` | Tighten | "No services in the loaded timetable" must mean a successful 200 with zero rows for the station, not a failure and not "timetable not ready". The message text names West Midlands Trains. |
| AC1.4.2 | `[U]` | Tighten | At 03:30 "today" is the previous service day. Time boundary: a row at exactly now counts as upcoming, so no message. Cancelled upcoming rows count as rows, so a station whose only upcoming rows are cancelled shows the rows, not the message. |
| AC1.4.3 | `[U]` | OK | Include the `Next 60 min` case at a quiet station: filter active, no row, so `No match`, not `No more today`. |
| AC1.4.4 | `[U]` | OK | Model as one sealed state with a precedence table. See AC1.4.6. |
| AC1.4.5 | `[U]` | OK | Characterisation test on Nearby and Search for a station with no board data. |

Extra criteria:
- **AC1.4.6** Precedence table. State order: `Loading` (no board yet, request in flight) > `FirstLoadError` (no board, no cache, request failed) > `NotReady` (a not-ready reason with no good board) > rows > `NoData` > `NoMoreToday` > `NoMatch`. *Given* a first load failure with no cache, *then* the board shows an error with a Retry control. It does not show the "West Midlands Trains only" message, because that message is for a successful empty response only. `[U]`
- **AC1.4.7** Earlier strip with no upcoming rows. *Given* no upcoming rows but earlier rows exist, *then* "no more services today" shows and the "Earlier today" strip is still available. `[U]`
- **AC1.4.8** Mode-aware wording (suggestion). At a station that only starts services (origin), Arrivals mode shows "no more arrivals today", not a generic message. This avoids "no more services" while departures are listed. `[U]`

#### US2.1 Refresh and freshness

| AC | Level | Verdict | Replacement or note |
|---|---|---|---|
| AC2.1.1 | `[U]` | Tighten | "Give or take 3" is ambiguous: jitter, or tolerance? Decide: nominal `POLL_INTERVAL = 15 s`. Test with virtual time: refresh starts occur at 15 s ±3 s, and with `visible = false` for 120 s of virtual time the repository call count is 0. Foreground is a lifecycle flag on the ViewModel. Wiring to the real lifecycle is residual. |
| AC2.1.2 | `[U]` | Tighten | Table-driven over (source, firstLiveDone, lastRefreshFailed, ageMs): boundaries at 90 000 ms (exactly 90 s is `Live`, 90 001 ms is `Stale`). `Cached` wins over `Stale` by rule order, except AC2.1.3. State what the "age" starts from: time of receipt on the device for live boards, the stored write time for cached boards. |
| AC2.1.3 | `[U]` | OK | Keep. Also test the recovery: next success gives `Live`. |
| AC2.1.4 | `[U]` | Tighten | Add the no-cache case: a failed first load has no good board to keep, so AC1.4.6 applies (error with Retry), not a blank. |
| AC2.1.5 | `[U]` | Tighten | Say what freshness state these produce. Proposal: a not-ready response counts as a failed refresh, so `Stale`, with the "timetable not ready" notice and the good board kept. Test all four reasons. Say whether the poll continues (yes, at the same interval). |
| AC2.1.6 | `[U]` | Tighten | Pure-reducer test: given state with depth 20, expanded `{g1,g2}`, strip expanded with 3 pages back, active mode and filter, when `Refresh(newBoard)` is applied, then all are unchanged. Keep an expanded row whose key is still present, drop silently one that has gone. Scroll position is a UI-layer value: test only that row keys are stable (AC1.2.9). The refresh must request enough rows to cover the loaded depth (see AC2.1.8). |

Extra criteria:
- **AC2.1.7** Resume. *Given* the screen returns to the foreground after more than 15 s, *then* one refresh starts at once (not after a further 15 s), and none ran while in the background. `[U]`
- **AC2.1.8** Single flight and depth. A refresh does not start while one is in flight (a slow request over 15 s skips the next tick). A refresh with depth k asks for at least the loaded rows (the same window start, limit = rows currently loaded), so the tail of a "Show more" list is not left stale. `[U]`
- **AC2.1.9** Filter refresh. *Given* `Next 60 min`, `Calling at X` or `Toward ★` is active, *when* the poll fires, *then* the same filtered request(s) are re-issued (for `Toward ★`, one per favourite, at most five). `[U]`
- **AC2.1.10** Age hygiene. A negative age (device clock moved backward) is clamped to 0. Format: under 60 s shows "Ns ago"; at 60 s or more shows "N min ago"; for a cached board over 60 min shows "N h ago". `[U]`
- **AC2.1.11** Re-projection without a network. Rows are re-evaluated against the injected clock at least once a minute with the last good payload. A train whose time passes while the device is offline moves from upcoming to the strip, and the board does not keep showing it as upcoming. `[U]`
- **AC2.1.12** Previous service day. *Given* a cached board saved before the last cutover (previous service day), *then* it is not painted as today's board (it is treated as a miss and the load state shows), or it is painted with a "from yesterday" notice. Pick one in design. The test is the validity predicate `cache.serviceDay == currentServiceDay(now)`. `[U]`

#### US2.2 Board cache and instant open

| AC | Level | Verdict | Replacement or note |
|---|---|---|---|
| AC2.2.1 | `[U]` | Tighten | "Recently opened" is undefined. Define: a board is written on every successful live response to a default-page request for that station. |
| AC2.2.2 | `[U]` | Tighten | *Given* a cache hit and a repository that suspends, *then* the state emits `Board(source=Cache, state=Cached)` and the repository was called once, both before the repository completes. A miss emits `Loading`. |
| AC2.2.3 | `[U]` | Tighten | "Limit set in design" makes this unmeasurable. Require design to record `N` (a constant), then test with N+1 distinct stations (the least recently used is evicted and the rest are intact), re-opening an old station refreshes its recency, and re-writing the same station never grows the count. State whether "oldest" is least recently written or least recently opened (propose: least recently used). |
| AC2.2.4 | none | **Re-level** | A Room destructive migration cannot be run in a JVM unit test without Robolectric or an instrumented test, and both are out of scope. Replace with two checks that can run: (a) `[U]` the cache class takes a storage directory and has no Room dependency (assert the constructor signature and that a test using a temp directory does not touch any Room class); (b) `[U]` a wiring constant test asserts the cache directory is not inside the Room database directory. Name the residual risk. |
| AC2.2.5 | `[U]` | Tighten | Test: the stored bytes of a written entry, parsed, have only the allow-listed keys (the server payload fields). No latitude, longitude or distance is in the stored entry (distance belongs to the header, not the cache). |
| AC2.2.6 | `[R]` | Tighten | State the procedure and pass line: at least 5 warm taps, the median (third value of five, middle of an odd count) at or below 1000 ms is a pass, from the `BoardTiming` lines. Cold numbers are information only. A unit test covers the timing helper's warm/cold classification and median (US5.3). |

Extra criteria:
- **AC2.2.7** Bad entry. A corrupt, truncated or old-format cache entry is a miss, not a crash, and is deleted. A cache-format version constant exists. `[U]`
- **AC2.2.8** What is cached. Only the default page (`All`, no window, no second station) for a station is cached. A `Next 60 min`, `Calling at` or `Toward ★` response and an earlier-strip page are never written. The Nearby peek (AC4.2) does not write unless it is the full default page. `[U]`
- **AC2.2.9** Write rule. Only a successful live response is written. A failure, a not-ready response or a stale re-projection never overwrites a good entry. An empty successful response does overwrite (it is current truth). `[U]`

#### US2.3 Disruption chip

| AC | Level | Verdict | Replacement or note |
|---|---|---|---|
| AC2.3.1 | `[U]` | Tighten | "Existing disruption derivation" needs a named function. Add a characterisation test of that derivation first (the practice says untested old behaviour is pinned before change). |
| AC2.3.2 and AC2.3.3 | `[U]` | Tighten | "Session" = the app process, not the ViewModel (the ViewModel is cleared when the user leaves the screen). Test: two ViewModel instances share a process-scoped dismissal holder; a new holder instance (process restart) shows the chip again. Design question: if a different disruption appears at a dismissed station, does the chip return? The draft says no. State it explicitly. |
| AC2.3.4 | `[U]` | Tighten | Test on the sections list: no `DisruptionChip` section when null. Layout space is `[N]`. |

#### US3.1 Modes

| AC | Level | Verdict | Replacement or note |
|---|---|---|---|
| AC3.1.1 | `[U]` | Conflict (X1) | Reword as in X1. Keep the zero-request test for the case where the loaded payload already covers the mode's page. |
| AC3.1.2, AC3.1.3 | `[U]` `[F]` | Tighten | Give the data rule. Proposal: a call is a departure iff it has a scheduled or expected departure time; an arrival iff it has a scheduled or expected arrival time. Fixture: start-here call (departure only), end-here (arrival only), through (both), loop service that calls here twice (two rows), cancelled start-here and cancelled end-here. Expected output per mode. |
| AC3.1.4 | `[U]` `[F]` | Tighten | Add the minute-resolution rule (AC3.1.4a). |
| AC3.1.5 | `[U]` | OK | Origin name via AC1.2.8. |
| AC3.1.6 | `[U]` | Tighten | Test the chip enabled flags on the chip model. |

Extra criteria:
- **AC3.1.4a** Boundary. Upcoming means active-mode time (expected, else scheduled) at or after now, compared in whole minutes with now truncated to the minute. At 18:42:30, a train at 18:42 is upcoming; at 18:43:00 it is not. A train with scheduled 18:30 and expected 18:50 at 18:45 is upcoming. `[U]` `[F]`
- **AC3.1.7** Default and persistence. A new board opens in Departures with `All`. The mode survives a refresh (AC2.1.6). It is not persisted across app restarts (state it). `[U]`
- **AC3.1.8** Mode change with an active mode-limited filter. *Given* `Toward ★` or `Calling at X` is active, *when* the mode becomes Arrivals, *then* the filter resets to `All`, the chips are disabled, and the `Calling at X` selection is discarded. Switching back to Departures does not restore it. (Alternative: keep the filter but not apply it. Pick one. Resetting is simpler to test.) `[U]`

#### US3.2 Filters and depth

| AC | Level | Verdict | Replacement or note |
|---|---|---|---|
| AC3.2.1 | `[U]` | OK | Add: selecting the already-selected chip is a no-op; backing out of the station search for `Calling at…` leaves the previous filter active. |
| AC3.2.2 | `[U]` `[C]` | Tighten | Cases: 25 upcoming gives 10 rows; 6 upcoming gives 6 and no "Show more"; 10 upcoming gives 10 and "Show more" hidden once a page returns no extra row. Cancelled upcoming rows count. Add the page size for "Show more" (propose 10). |
| AC3.2.3 | `[U]` `[C]` | Tighten | Boundaries at now, now+59, now+60 and now+61 (propose: a window of `[now, now+60]` inclusive). The request is a windowed request with no `All`-page limit, so the result is not truncated at 10. A busy station of 25 trains in 60 min shows 25. State the server's safety cap, if any. Window end is clipped at the cutover (AC3.3.10). |
| AC3.2.4 | `[U]` `[C]` | Tighten | Fixture: train A calls at X after this station (listed), train B ends at X (listed), train C calls at X before this station (not listed), train D passes X without a call (not listed, see AC3.2.5). The chip shows the chosen station name and a clear control. |
| AC3.2.5 | `[C]` | OK | Server contract fixture with a pass-through location. |
| AC3.2.6 | `[U]` | Gap | FR2.7a says "Show more" **and the earlier strip** work under `Toward ★` and `Calling at…`. The AC names only "Show more". Add AC3.2.6a below. |

Extra criteria:
- **AC3.2.6a** *Given* `Toward ★` or `Calling at X` is active, *then* the "Earlier today" strip lists departed services from the filtered list only, and is hidden under `Next 60 min`. `[U]`
- **AC3.2.7** Page boundary. *Given* three services sharing the same time that straddle the 10-row boundary, *then* "Show more" returns the remaining services with no duplicate and no loss. The server contract states whether the window start is inclusive or exclusive and which tie-break applies. `[C]` `[U]`
- **AC3.2.8** `Calling at…` edge cases. Picking this station itself is refused; picking a station with no data gives `No match`; the selection persists across refreshes and is reset when the user leaves the screen. `[U]`

#### US3.3 Earlier strip and midnight

| AC | Level | Verdict | Replacement or note |
|---|---|---|---|
| AC3.3.1 | `[U]` | OK | Default state is a field. |
| AC3.3.2 | `[U]` `[C]` | Tighten | Define "departed": active-mode time before now (same rule as AC3.1.4a). Window pages are `[now−60k, now−60(k−1))`, exclusive at the upper bound so no service appears in two pages and none in the upcoming list too. In Arrivals mode the strip holds "arrived" services by arrival time. "How far back" is stored as the page count `k`, and re-computed against the new now after a refresh. |
| AC3.3.3 | `[U]` `[C]` | Tighten | Test with cutover 04:00 and with a non-default cutover (for example 03:00), since it is configurable. At the cutover the "Show earlier" control disappears. |
| AC3.3.4 | `[U]` | OK | Add the Arrivals case. |
| AC3.3.5 | `[U]` `[F]` | Tighten | Add the negative and boundary cases: at 23:50, 00:10 is in `Next 60 min`; 00:50 is in; 00:51 is out; 23:45 is out. A regression test that a string sort `"0010" < "2355"` is not used. |
| AC3.3.6 | `[U]` `[F]` | Tighten | The second half has no observable result. Rewrite: *Given* now = 03:30, *then* services at 03:40 and 03:55 are upcoming, services at 23:10 and 01:00 (same service day) are in the strip, and the strip's earliest bound is the previous 04:00. *Given* now = 04:00:00, *then* it belongs to the new service day and 03:55 is no longer listed. |

Extra criteria:
- **AC3.3.7** An empty hour does not end paging. *Given* no services in the last 60 minutes but earlier ones exist, *then* the control stays and the next press loads the next 60 minutes. Only the cutover ends it. At the cutover with no rows, the strip says "No earlier services today". `[U]`
- **AC3.3.8** Time zone and DST. All service-day and window arithmetic uses `Europe/London`. Run the same cases with the JVM zone set to `Pacific/Auckland` and with `now` on the last Sunday of March (clock goes 01:00 to 02:00) and the last Sunday of October (01:00 to 02:00 occurs twice). Decide one rule: "60 minutes" is elapsed minutes (propose) and "service day" is cutover to cutover. `[U]` `[F]`
- **AC3.3.9** `Next 60 min` near the cutover. *Given* now = 03:30, *then* `Next 60 min` ends at the cutover (04:00), not 04:30, because the loaded timetable is one service day. (If instead the next day's rows are loaded, say so.) `[U]` `[F]`
- **AC3.3.10** The earlier strip re-requests on refresh with the same page count; a refresh that fails keeps the loaded strip rows. `[U]`

#### US3.4 Favourites and `Toward ★`

| AC | Level | Verdict | Replacement or note |
|---|---|---|---|
| AC3.4.1 | `[U]` | OK | Fake store; toggle twice returns to start. |
| AC3.4.2 | `[U]` | **Conflict** | "Favourites ... are never sent to the server" contradicts AC3.4.4, which sends each favourite CRS as the second-station parameter. Reword: "The favourites list is never uploaded as a set, stored, or sent in a body. A board request names at most one favourite CRS as the second-station parameter." Test with `MockWebServer`: each request has one `to`-style parameter, no request body, and no request carries two favourites. |
| AC3.4.3 | `[U]` | OK | Add: the only favourite is this station (see AC3.4.7), so the chip is disabled. |
| AC3.4.4 | `[U]` | **Feasibility** | "The 5 most recently pinned" needs order. `FavouritesStore` is a DataStore string set, so it has no recency. Either store an ordered list (a storage format change, compatible with the existing set), or define the cap as 5 in a deterministic order (alphabetical, which is not "most recently pinned"). See AC3.4.6. |
| AC3.4.5 | `[U]` | Tighten | Add: partial failure shows the other favourites' results and the freshness state `Stale`; all five failing is a failed refresh (last good board kept, AC2.1.4). |

Extra criteria:
- **AC3.4.6** Legacy and ordering. *Given* a persisted set of favourites written by the old store (no recency data), *then* all are loaded with no loss and given a deterministic order (alphabetical by CRS). Pinning a new station adds it as most recent. *Given* 6 favourites, exactly the 5 most recent are requested; unpinning one brings the 6th in on the next refresh. `[U]`
- **AC3.4.7** Self. A favourite that equals the board's own station is excluded from the request set (no request with the second station equal to this station). If no favourite remains, the chip is disabled with the hint. `[U]`
- **AC3.4.8** Merge. A train that calls at two favourites is returned by two requests and shown once (de-duplicated by identity; identity-less cancelled rows by the AC1.2.9 composite key). The merged order is service-day order. For paging, the first 10 of the merge equals the first 10 of the union of all requests' full lists (fixture with five favourites and overlapping trains). `[U]`

#### US3.5 Expand row

| AC | Level | Verdict | Replacement or note |
|---|---|---|---|
| AC3.5.1 | `[U]` | Tighten | Fake service-detail source. Booked and expected times per calling point; test cases: expected missing, a calling point with a cancelled flag, calling points past the board's station only (state which part of the route is shown). |
| AC3.5.2 | `[U]` | Tighten | Test the route builder: `Track train` produces the existing explore route with the named arguments. |
| AC3.5.3 | `[U]` | OK | State: enabled flag false, label "Coming soon". |
| AC3.5.4 | `[U]` | Tighten | The rule is "no service identity", not "cancelled". Test both: identity absent gives no expand and `Track train` disabled; a cancelled row that has an identity (if the server ever supplies one) is a design decision (FR2.9 says cancelled cannot expand). Pick one. |
| AC3.5.5 | `[U]` | OK | Include a 404 (service gone) as well as a network error. |

Extra criterion:
- **AC3.5.6** Multiple rows may be expanded. Tapping an expanded row collapses it (no request). A second tap while the detail is loading starts no second request. A refresh keeps expanded rows (AC2.1.6) without re-fetching loaded calling points. `[U]`

#### US3.6 Calling hint

AC3.6.1 and AC3.6.2 are conditional ("when the board data supports it"). Rewrite as a function test once design names the field: `callingHint(row) -> "via A, B" | null`, with a fixture where the field is present and one where it is absent (zero service-detail requests, `[U]`). AC3.6.3 ("never pushes the row beyond two lines") is layout and is `[N]`. Replace with: the hint shows at most 3 stops and is truncated deterministically; the two-line limit is held by `maxLines = 2` in the row style. It is a Could Have, so leave these three ACs conditional on the design answer.

#### US4.1 "You're here" and Nearby

| AC | Level | Verdict | Replacement or note |
|---|---|---|---|
| AC4.1.1 | `[U]` | Tighten | Test the use case with a fake DAO, a fake location and a client that throws on any call: the list still comes out. |
| AC4.1.2 | `[U]` | Tighten | Characterisation test of the current permission-denied state. Add the other states: permission granted but location services off, and approximate-only permission (accuracy far over 100 m, so no "You're here"). |
| AC4.1.3 | `[U]` | Tighten | Define the distance format (for example metres under 1 km, one decimal in km above). Pure function test with known coordinates. Tie rule when two stations are equally close. |
| AC4.1.4 | `[U]` | Tighten | Boundaries: distance 200.0 m shows, 200.1 m does not; accuracy 100.0 m shows, 100.1 m does not; a fix with no accuracy value is not good. Two stations inside 200 m: only the closest. |
| AC4.1.5 | `[U]` | OK | Folded into AC4.1.4. |
| AC4.1.6 | `[U]` | Tighten | `MockWebServer` check: no request has a latitude, longitude, accuracy or distance key. Pair with AC2.2.5 for the cache. |

Extra criteria:
- **AC4.1.7** Fix age. A fix older than a stated limit (propose 2 minutes) is not a good fix. A last-known location from hours ago must not show "You're here". `[U]`
- **AC4.1.8** Header. The board header shows "You're here" only when its station is the single closest station under the AC4.1.4 rule. Opening the second-closest station from Search shows distance and no "You're here". With no fix or no permission, the header shows `CRS` only. `[U]`
- **AC4.1.9** Trace: add NFR3 to US4.1's `Requirements:` line (it carries "Nearby works without a network"). 

#### US4.2 Peek

- **AC4.2.1** Define "next departure": the first upcoming Departures-mode row that is not cancelled. If every upcoming row is cancelled or none exist, omit the peek. (Alternative: show cancelled. Pick one. Alex wants the next train that runs.) `[U]`
- **AC4.2.2** Test with virtual time: the list emits while the peek request is suspended; both are launched without one waiting for the other. `[U]`
- **AC4.2.3** Cancellation: scope cancelled, the fake repository records cancellation. `[U]`
- **AC4.2.4** OK. Distinguish "station has no data" from a failure; both omit.
- **AC4.2.5** (extra) One request per closest station. Location updates that keep the same closest station do not re-request. A change of closest station cancels the old request and starts one new request. The peek is not polled. `[U]`
- **AC4.2.6** (extra) The peek response never goes into the board cache unless it is a full default page (AC2.2.8). `[U]`

#### US5.1 Server `/board`

| AC | Level | Verdict | Replacement or note |
|---|---|---|---|
| AC5.1.1 | `[C]` | Tighten | "Public call" needs a rule the fixture can exercise: one synthetic `.mca` with an operational location, a pass-through location, a stop with a public time, a stop with activities but no public time, and an origin and a terminus. State the rule (public arrival/departure time present, and the activity set) in the AC. |
| AC5.1.2 | `[C]` | Tighten | Define the contract file (a path) and the identity as an absent key for cancelled services. "Existing fields unchanged" is a golden-file test: the pre-change response for a fixed fixture is recorded and asserted unchanged for old fields (AC5.1.16). |
| AC5.1.3 | `[C]` | Tighten | Needs the parameter table before it can be a test: names, time format, inclusive or exclusive bounds, which time key orders and limits (X1), maximum and zero limit, combination of both bounds. |
| AC5.1.4 | `[C]` `[F]` | Tighten | Add cutover validation (AC5.1.10) and the shared-fixture agreement with Android. |
| AC5.1.5 | `[C]` | OK | Both branches (calling points exist, they do not). Note the risk: a cancelled service is silently absent from `Calling at…`. Say so in the story. |
| AC5.1.6 | `[C]` | Tighten | See AC5.1.13, AC5.1.14, AC5.1.15. |
| AC5.1.7 | `[C]` | Tighten | The "written contract" must exist before the test. Name the file in design, and have the test validate every case (data, empty, each 503 reason, 400) against it, with additional properties allowed (backward compatibility). |

Extra criteria:
- **AC5.1.8** Parameter table (one row per case, `[C]`): valid `after`; valid `before`; both; `after > before`; time `2460`, `24:00`, `abc`, empty; `limit=0`, `-1`, `1.5`, `abc`, over the cap (clamp or 400, decide); unknown CRS; lower-case CRS (characterise the current behaviour). Every invalid case returns 400 with `{error: string}`.
- **AC5.1.9** `limit` applies after the second-station filter and after the window, so a filtered page is full when more matches exist. `[C]`
- **AC5.1.10** Cutover setting. Unset gives 04:00. A valid value (for example `03:00`) is used. An invalid value (`25:00`, `abc`, empty) is refused at start-up (or falls back with a logged warning; decide). A shared case file runs with two cutovers. `[C]` `[F]`
- **AC5.1.11** Calling order. Second-station matching is by sequence, not by clock time: a train 23:50 here, 00:20 at X is matched; the same train with X before here is not; a loop that calls here twice with X between is matched once per qualifying call. `[C]`
- **AC5.1.12** Payload bound (NFR10). *Given* a fixture of 300 calls, *then* `limit=10` returns 10 rows and a body at most a stated fraction of the unbounded body; a request with no parameters equals today's. `[C]`
- **AC5.1.13** Read-only (NFR5). The fixture file's SHA-256 before and after a set of requests (including every error path) is identical, the reader opens it read-only, and a missing file is not created. `[C]`
- **AC5.1.14** 503 reasons. One test per reason: `missing` (file absent), `deleted`, `locked` (another connection holds a lock), `older-schema` (a fixture with the old schema). Body is `{reason}`. `[C]`
- **AC5.1.15** Precedence between 400 and 503. State it (propose: parameter validation first). `[C]`
- **AC5.1.16** Backward compatibility (NFR4). A golden JSON of the old response shape is asserted by the server (as producer), by the web parser `[W]`, and by the Android DTO decode through `MockWebServer` `[U]`. New fields are additive only. `[C]` `[W]` `[U]`
- **AC5.1.17** (NFR5) A test (or a CI grep) asserts no source file under the server and web imports `schedule_poc`. `[E]`

#### US5.2 Web, catalogue, drift

| AC | Level | Verdict | Replacement or note |
|---|---|---|---|
| AC5.2.1 | `[W]` | Tighten | Resolve a contradiction: "keeps cancelled rows" and "shows only upcoming by default". A past cancelled row: shown or hidden? Proposal: a future cancelled row is shown; a past cancelled row follows the upcoming-only default and is hidden. Test both. Add: the web request URLs carry no window or limit parameter. |
| AC5.2.2 | `[F]` | Tighten | Name the fixture file and format (cases with `now`, `cutover`, `mode`, input rows, expected output, and a `scope` list of `server|android|web`). Each implementation asserts the cases whose `scope` names it. A case an implementation skips must say why. Minimum case set: midnight order, past cancelled, equal-time tie-break, no platform, strict modes, `Next 60 min` at 23:50, 03:30 service day, DST days. The Android build must be able to read the file from a path outside `android/` (a system property or a Gradle copy task). |
| AC5.2.3 | `[U]` | Tighten | Trim in the mapper layer (domain mapping from the entity), not only at asset load. A Room row loaded before the change still has the trailing space, and the destructive-migration hazard is that bumping the asset version to refresh rows would also wipe the journey log. A mapper-level trim fixes stale rows without a bump and is testable in a unit test. Tests: all six names; internal spacing kept; sort order after trimming; search for "Motherwell" matches. |
| AC5.2.4 | `[S]` | Tighten | A synthetic fixture tests the comparison logic only, not the real data. Keep the synthetic test with negative cases: missing code, name mismatch after trimming, coordinate difference 0.0100 passes and 0.0101 fails. Also add a separate `check:catalogue` script (not part of `pnpm test`) that runs the same comparison on the real three files once, with `BUU` as the single allow-listed exception. Record its result. Say whether the Android `stations.json` asset (derived from `stations.xml`) is compared too. |
| AC5.2.5 | `[E]` | Tighten | Name where the issue is recorded (file path). The check is that the entry exists and that the allow-list contains only `BUU`. |

Extra criterion:
- **AC5.2.6** Failure contract (the team's own flagged gap). One shared list of 503 reasons (`missing`, `deleted`, `locked`, `older-schema`) as a fixture, asserted by the server tests, the web client tests and the Android client tests, so the three hand-mirrored copies cannot drift. `[F]`

#### US5.3 Timing logs

| AC | Level | Verdict | Replacement or note |
|---|---|---|---|
| AC5.3.1 | `[U]` | Tighten | Define the log line (for example `BoardTiming: tap_to_first_board ms=420 kind=warm crs=BHM`) and test it with a fake logger and fake clock. Warm means a cache hit at tap time. "First board" means the first emission with rows or an empty state. The start timestamp is taken in the tap handler. |
| AC5.3.2 | `[U]` | OK | Enabled only. |
| AC5.3.3 | `[U]` | Re-level | A JVM unit test cannot run a release build. Test the recorder with `enabled = false`: zero log calls, no refresh-line text. The `enabled = BuildConfig.DEBUG` wiring is residual. Optionally compile `testReleaseUnitTest` once in CI. |
| AC5.3.4 | `[U]` | OK | Assert the log line matches an allow-list regex (no lat/lon). |
| AC5.3.5 | `[R]` | Tighten | The recorded evidence: AVD, API level, taps count, the median, and the Logcat excerpt. Pass line is in AC2.2.6. |

Extra criterion:
- **AC5.3.6** Median helper. A pure function `median(values)` is tested for odd count, even count (propose the lower middle, or the mean; decide) and a single value. `[U]`

#### US5.4 Guardrails

| AC | Level | Verdict | Replacement or note |
|---|---|---|---|
| AC5.4.1 | `[E]` | Tighten | Name the script (`pnpm --filter fe typecheck`, `tsc --noEmit`) and whether test files are included in the check (the server's `tsc` covers `src` only). Verify once that a deliberate type error fails the script. |
| AC5.4.2 | `[E]` | Tighten | Evidence is the workflow run on the PR that adds it, plus a check that the `paths` filter lists the server, web and shared-fixture directories (AC5.4.6). |
| AC5.4.3 | `[E]` | OK | File exists. |
| AC5.4.4 | `[E]` | Re-level | A GitHub setting is not in the repository. Evidence: pasted `gh api repos/<owner>/<repo>` output showing `security_and_analysis` for secret scanning, and the dependency-alert state. Record it in the test report. |
| AC5.4.5 | `[U]` `[C]` | Tighten | Test: a route inventory (method and path) of the server is compared with a recorded baseline. A new route must be `GET`. The existing `POST /load` stays in the baseline. Secrets: the secret scanner is the check. |

Extra criterion:
- **AC5.4.6** Path filters. The server/web workflow `paths` include the shared-fixture directory, the contract file and the workflow file. The Android workflow `paths` include the shared-fixture directory, so a fixture change runs both suites. `[E]`

### 4. FR and NFR coverage check

Every FR and NFR is named in some story's `Requirements:` line. Coverage is real (an AC that tests it) for most. The gaps:

| Requirement | Gap | Fix |
|---|---|---|
| FR1.2 | The header's "distance or You're here" is only in AC4.1.4. | AC4.1.8. |
| FR1.10 | AC1.1.5 is not testable. | Move to a constraint. |
| FR2.7a | The earlier strip under filters has no AC. | AC3.2.6a. |
| FR2.10 | The 03:30 case has no expected result; DST not mentioned. | AC3.3.6, AC3.3.8, AC3.3.9. |
| FR2.11 | Reducer test only; scroll position untestable. | AC2.1.6 reword, AC1.2.9. |
| FR3.3, FR3.4 | First-load failure and the freshness state for not-ready are open. | AC1.4.6, AC2.1.4, AC2.1.5. |
| FR3.6 | Eviction, recency, bad entry, what is cached, previous service day. | AC2.2.3, AC2.2.7 to AC2.2.9, AC2.1.12. |
| FR5.3 | Merge, de-dup, cap, order. | AC3.4.6 to AC3.4.8. |
| FR6.3 | Parameter semantics undefined. | AC5.1.8, AC5.1.9. |
| NFR3 | Not traced in US4.1. | AC4.1.9. |
| NFR4 | Named on US5.1, no AC. | AC5.1.16. |
| NFR5 | Named, no check of read-only or of the `schedule_poc` rule. | AC5.1.13, AC5.1.17. |
| NFR6 | No AC says Android ACs have tests. | Level tags (F2) and the `traceability.json` mapping. |
| NFR9 | Platform on 100% of rows is AC1.2.3; the row count is `[R]`. | OK once AC1.1.6 states the pass line. |
| NFR10 | Named, no AC bounds the payload. | AC5.1.12. |
| FR1.3 (Arrivals line one) | Only AC3.1.5 and in a different story. | Add a cross-reference in US1.2. |

### 5. Level summary after the changes

| Level | Roughly which ACs |
|---|---|
| `[U]` | Most of Epics 1 to 4, US5.3 helper tests |
| `[C]` | US5.1 (all), US3.2 and US3.3 server halves |
| `[W]` | AC5.2.1, AC5.1.16 web half |
| `[F]` | AC5.2.2, AC5.2.6, plus the shared midnight, strict-mode and DST cases |
| `[R]` | AC1.1.6, AC2.2.6, AC5.3.5 (one emulator session) |
| `[E]` | AC5.4.x, AC5.2.5, AC5.1.17 |
| `[N]` (moved to constraints) | AC1.1.5, AC1.2.1(c), AC1.3.1 wiring, layout parts of AC2.3.4, AC3.6.3 |

## Positions

- AGREE: Three personas, breakdown by epic, medium story size and the MoSCoW split (Q1 to Q4). The testable surface is spread sensibly and Dev's Tasks block the Stories they enable.
- AGREE: Q5 ruling 1 (`Stale`, not `Cached`, when a cached board's first refresh fails). It is a crisp, table-testable rule; add the recovery case.
- AGREE: Q5 ruling 2 (3 to 6 rows, exempt below 3 services), provided AC1.1.6 states the pass line and the record is the same single emulator session as AC2.2.6.
- AGREE: Q5 ruling 3 and 4 (strict modes Android only, past cancelled rows in the strip only, strip hidden under `Next 60 min`). They are testable as stated.
- AGREE: Q5 ruling 5 on disabling `Toward ★` and `Calling at…` in Arrivals mode, but OBJECT to leaving open what happens to an already-active filter when the mode changes (AC3.1.8).
- OBJECT: ACs are plain statements; `team.md` Testing Posture and `phases/inception.md` require Given/When/Then, and no test level is named. Adopt proposals F1 and F2.
- OBJECT: AC2.2.4 cannot be run as written (no Robolectric, no instrumented tests, and a Room migration needs a device or Robolectric). Replace with the two checkable proxies and name the residual risk.
- OBJECT: AC3.4.2 contradicts AC3.4.4 (each favourite CRS is sent to the server as a parameter). Reword to "never uploaded as a set".
- OBJECT: AC3.4.4's "5 most recently pinned" cannot be met by a `Set`-backed `FavouritesStore` without a storage format change or an order rule (AC3.4.6).
- OBJECT: AC3.1.1 ("no new request on mode switch") cannot hold together with server-side limit and window paging, because the server does not know the mode (X1).
- OBJECT: AC1.1.5 (neon theme, LED-style) and AC1.1.4 as a layout negative are not verifiable; move them to constraints, keeping the status-colour and resource-scan proxies.
- OBJECT: US2.2 and US3.3 leave "limit set in design", "give or take 3" and "the 60 minutes boundary" undefined. Each needs one decision recorded in the story so a test can be written.
- OBJECT: AC5.2.4 as drafted proves only the comparison logic on synthetic data. Add the one-off real-file check script, with `BUU` as the allow-listed exception, so real drift is caught.
- OBJECT: CI path filters do not include the shared fixture, so a fixture change would not run both suites (AC5.4.6).
