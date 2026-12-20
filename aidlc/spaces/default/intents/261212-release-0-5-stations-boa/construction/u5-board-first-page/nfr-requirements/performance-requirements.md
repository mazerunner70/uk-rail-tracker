# Performance requirements: U5 `u5-board-first-page`

Scope: the Station page's share of first paint, first-load feedback, manual refresh, projection cost, and density. The 1-second warm tap median (NFR1) is recorded once after U6 paints a saved copy; this Unit still records `tap_to_first_board` and keeps location and other-mode work off the first-rows path. Functional order is in `../functional-design/functional-spec.md` and `../functional-design/frontend-components.md`. Wire shape, timeouts and the 200-row ceiling come from `contract-summary.md` (C1, C6). Targets come from `requirements.md` (NFR1, NFR3, NFR9, NFR10). The stack is the existing Android app in `technology-stack.md`.

## Basis

| Fact | Value | Source |
|---|---|---|
| First request | Default `BoardRequest(crs, Departures)` with no window or limit | functional-spec.md, C1 |
| First-load feedback | Placeholders at once; "Still loading…" after 5 s | AC1.4.2 |
| Client timeouts | 15 s connect, 30 s read; no automatic retry | C6, Q6 A |
| Busy-station ceiling | Up to 200 rows in one service-day answer; Birmingham New Street can exceed 200 public calls in a day | C1, Data rule 4 |
| Density bar | 3 to 6 dense rows on the emulator default phone without scrolling | NFR9, AC1.1.5 |
| Warm median | 1 s or less from tap to first board when warm; recorded after U6 | NFR1, unit-of-work-story-map.md |

## Requirements

| ID | Requirement | Measure | How verified | Upstream |
|---|---|---|---|---|
| NFR1.1 | Opening a found Station shows placeholder rows and the usable header before the first board answer arrives. Location lookup never holds that paint. | Catalogue hit: Loading pane with placeholders; header back, overflow and refresh usable. Distance may fill later. | Unit tests of the open path and the Loading pane (AC1.4.1, AC1.4.2, AC1.1.2). | NFR1 |
| NFR1.2 | The first successful answer that has upcoming rows paints those rows without waiting for a distance fix or an other-mode ask. | Rows pane appears from the active-mode projection. Distance may still be absent. | Session and view-model tests: upcoming rows present, location fake delayed. | NFR1, NFR9 |
| NFR1.3 | When the first answer has no upcoming rows, the other-mode default request is the only extra board call on that open. The page stays on Loading until that ask finishes. | At most two board requests on first open. Loading placeholders remain until the other-mode result (or its failure) is applied. | Session tests of the empty-train path (AC1.4.4, AC1.4.5). | NFR1, NFR3 |
| NFR1.4 | After 5 seconds of first load with no good board, the freshness slot reads "Still loading…". | One Tick at or after 5 s changes the copy. Under 5 s it still reads "Loading". | Session test of `Tick` (AC1.4.2). | NFR1 |
| NFR1.5 | Mapping a projected board of up to 200 upcoming rows into `BoardRowUi` and spoken phrases stays cheap on the development machine. | Median map-plus-phrase of a synthetic 200-row list is under 50 ms over 30 runs. | Timed unit harness in Code Generation; recorded in the Unit test notes. | NFR1, NFR10 |
| NFR1.6 | Manual refresh issues one board request. A second refresh is ignored while that request is in flight. U5 starts no 15-second poll. | One in-flight LoadBoard from the refresh control; no repeating timer in this Unit. | Session tests (W3). The 15 s poll is U6. | NFR1 |
| NFR1.7 | In debug builds, `tap_to_first_board` is recorded when the first content or message pane appears. Release builds write no timing line. | One allow-listed recorder call on first paint; disabled recorder writes nothing. | App tests of the recorder flag (U4 sink). The 1 s warm median is U6's one-off emulator record (NFR1). | NFR1, NFR8 |
| NFR3.1 | A failed manual refresh with a good board keeps the last good rows. The page is never blank because of that failure. | Rows stay; load returns to Ready. | Session tests (FR3.3). Stale age is U6. | NFR3 |
| NFR3.2 | A first-load network, timeout, 500, decode, sign-in or 400 failure with no good board shows FirstLoadError, never NoData. A 503 reason shows NotReady. | Pane matches the failure table. | Session tests (AC1.4.3, AC1.4.4, AC1.4.6). | NFR3 |
| NFR9.1 | Every drawn row shows a platform or the "—" fallback. | Platform box is non-empty on 100% of rows in the row-mapping tests. | Unit tests (FR1.5, AC1.2.3). | NFR9 |
| NFR9.2 | The first view is header plus dense rows, with no ticket, fare, advert, railcard or upgrade chrome. | String and layout review; forbidden tokens absent. | Unit or characterisation of string resources (AC1.1.4, FR1.9). Visible 3-to-6 row count is noted with the later NFR1 emulator record. | NFR9 |
| NFR10.1 | U5 lists every upcoming row the projector returns from the default request and does not drop rows to hide a ceiling cut. Paging and a window are U7. | Default request sends no `after`, `before` or `limit`. `ceilingCut` is accepted. | Request-builder and session tests. | NFR10 |

## Out of scope

- The 1-second warm median pass line (NFR1): recorded once in U6 after the saved copy exists.
- Saved-copy first paint, 15-second poll, Live / Stale / Cached: U6.
- Window, Show more, Earlier strip: U7.
- Nearby "You're here" accuracy bar (FR4.2): U8.
- Server query budgets: U2.
