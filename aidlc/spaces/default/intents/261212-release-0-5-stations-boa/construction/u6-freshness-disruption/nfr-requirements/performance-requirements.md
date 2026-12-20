# Performance requirements: U6 `u6-freshness-disruption`

Scope: saved-copy first paint, the 1-second warm tap median, the 15-second poll, freshness age, last-good-board reliability, and clock re-projection. Functional order is in `../functional-design/functional-spec.md` and `../functional-design/frontend-components.md`. Timeouts and the saved-copy schema come from `contract-summary.md` (C6, C12). Targets come from `requirements.md` (NFR1, NFR3, NFR9). The stack is the existing Android app in `technology-stack.md`. U5 already records `tap_to_first_board`; this Unit takes the one-off NFR1 record after a saved copy can paint.

## Basis

| Fact | Value | Source |
|---|---|---|
| Warm median | 1 s or less from tap to first board when warm | NFR1, AC2.2.7 |
| Record | At least 5 warm taps; cold numbers informational | NFR1 |
| Poll | 15 s give or take 3, foreground only | NFR1, FR3.1, AC2.1.1 |
| Stale threshold | Exactly 90 s is Live; 90 s and 1 ms is Stale | AC2.1.3 |
| Client timeouts | 15 s connect, 30 s read; no automatic retry | C6 |
| Cache bound | 10 most recently opened Stations | ADR-007, AC2.2.5 |
| Hidden stop | No repository calls after 120 s not visible | AC2.1.1 |

## Requirements

| ID | Requirement | Measure | How verified | Upstream |
|---|---|---|---|---|
| NFR1.1 | A warm open of a Station that already has a saved copy paints that copy before the live request completes. | `Board(Cached)` and one repository call, both before the fake repository finishes. With no copy the state is Loading. | View-model test with a suspending repository (AC2.2.2). | NFR1, NFR3 |
| NFR1.2 | The median time from tapping a Station to the first board on screen is 1 second or less when warm, taken from `BoardTiming` on the emulator default phone. | At least 5 warm taps; median ≤ 1000 ms. Cold numbers recorded with no pass line. Record includes AVD, API level and a Logcat excerpt. | One-off emulator record in the Unit test report (AC2.2.7). This is the only on-device check. | NFR1 |
| NFR1.3 | While the screen is started, a refresh starts about every 15 seconds, give or take 3. With the screen not visible for 120 seconds there are no repository calls. | Virtual time: poll interval in 12–18 s; after 120 s hidden, repository call count stays put. | View-model test (AC2.1.1). | NFR1 |
| NFR1.4 | A refresh already in flight starts no second request. A failed tick marks Stale and the next tick retries. The tick never waits on a timetable load cycle. | One in-flight load; failed tick → Stale; next due tick issues a new request. | Session and view-model tests (AC2.1.2). | NFR1, NFR3 |
| NFR1.5 | Returning to the foreground after more than 15 seconds starts one refresh at once. Manual refresh starts exactly one refresh and restarts the timer. | One `LoadBoard` on each of those events. | View-model tests (AC2.1.7). | NFR1 |
| NFR1.6 | Reading a valid saved copy and projecting it against the current clock stays cheap on the development machine. | Median read-plus-project of a synthetic default-view answer is under 50 ms over 30 runs. | Timed unit harness in Code Generation; recorded in the Unit test notes. | NFR1 |
| NFR1.7 | Location lookup, cache write and chip derivation never hold the first board paint. | First content appears from the copy or the live answer. Cache write and chip follow. | View-model test: delayed cache write still paints. | NFR1 |
| NFR3.1 | A failed refresh keeps the last good board and shows its age as Stale. The page is never blank because of a network or not-ready failure. | Rows stay; pill is Stale; age continues from the last receipt or `fetchedAt`. | Session tests (AC2.1.4, AC2.1.5, FR3.3, FR3.4). | NFR3 |
| NFR3.2 | A saved copy paints first on open, then the live board replaces it. A copy whose first live refresh fails stays on screen as Stale. | Cached then Live, or Cached then Stale with rows kept. | Session tests (AC2.2.2, AC2.1.4). | NFR3 |
| NFR3.3 | With the last good payload and no network, rows are projected again at least once a minute so a train whose time has passed leaves upcoming. | After 60 s of ticks with no new answer, a row whose effective time is before now is no longer upcoming. | Session test (AC2.1.9). | NFR3 |
| NFR3.4 | A corrupt, truncated, old-format or other-service-day copy is a miss and is deleted. The open still loads live. No crash. | Miss path; file gone; live `LoadBoard` issued. | Cache unit tests (AC2.2.3). | NFR3 |
| NFR9.1 | The freshness pill sits in the header row and does not wrap the subtitle off the first view. | Pill visible with the header; subtitle ellipsises. | Layout review with the NFR1 emulator note. Visible 3-to-6 row count is noted once with that record. | NFR9 |
| NFR10.1 | U6 keeps U5's default request: no window and no limit. Show more and a window are U7. | Poll and refresh send `BoardRequest(crs, Departures)` with no `after`, `before` or `limit`. | Request-builder tests. | NFR10 |

## Out of scope

- Server query budgets and NFR10 windowing: U2 and U7.
- Show more depth, strip pages and favourites fan-out: U7. U7 checks its request cap against this Unit's NFR1 record.
- Nearby "You're here": U8.
- Robolectric UI tests: U9.
