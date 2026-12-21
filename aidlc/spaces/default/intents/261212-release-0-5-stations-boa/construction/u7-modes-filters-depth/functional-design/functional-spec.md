# Functional specification: U7 `u7-modes-filters-depth` (Release 0.5 "Stations & boards")

The Station board gains Departures and Arrivals, the filter chips, Show more depth, the Earlier strip, pins, expanded calling points and the calling hint. This Unit fills U5's paging and pins slots and adds `BoardPagePlanner`. `frontend-components.md` holds the screen pieces. This file is the source of truth for workflows and screen states. Seams C7, C10 and the favourites half of C11 are extended here. Wire contracts C1 to C4 stay in [KDD-008](../../../../../../../../docs/kdd/008-board-contract.md). U5's first page and U6's freshness, cache and chip stay as landed (`unit-of-work.md`, `requirements.md`, `components.md`, `contract-summary.md`). Integration points: `construction/u5-board-first-page/functional-design/functional-spec.md` (C7 slots, `CallingPointsLoaded`) and `construction/u6-freshness-disruption/functional-design/functional-spec.md` (default-view cache write, keep-across-refresh).

Stories this Unit answers for (`unit-of-work-story-map.md`, `stories.md`): US3.1 (SCRUM-17), US3.2 (SCRUM-18), US3.3 (SCRUM-19), US3.4 (SCRUM-20), US3.5 (SCRUM-21), US3.6 (SCRUM-22), US3.7 (SCRUM-23) and US3.8 (SCRUM-24). "You're here" stays with U8. Compose UI tests stay with U9.

## Glossary

| Term | Meaning |
|---|---|
| Page count `k` | How many upcoming pages of 10 the current view has asked for. Open starts at `k = 1`. |
| Strip page count `s` | How many 60-minute Earlier pages are open. Collapsed is `s = 0`. |
| Default view | Departures, filter `All`, the upcoming window, at any Show more depth (ADR-007, C12). |
| Upcoming window | `after` is now at minute resolution, `limit` is `10 * k` (ADR-019). |
| Filter window | The same upcoming window, plus `toCrs` for `Calling at…`, or a fan-out for `Toward ★`. |
| Next 60 min window | `after` now, `before` now plus 61 minutes so now+60 stays in (C1 `before` is exclusive), no `limit`. The cutover caps the end. |
| Strip window | `after` now minus `60 * s` minutes, clamped to the service-day start, `before` now. |
| Fan-out | One `/board` request per favourite, each with that favourite as `toCrs` (D6, FR5.3). |
| Merged answer | The union of fan-out answers, de-duplicated by row key, in effective-time order (AC3.6.3). |
| Ceiling cut | `ceilingCut` true, or `appliedLimit` below the requested limit. Show more hides and the board says it is showing the first rows (ADR-019). |
| Calling at pick | A Station chosen in the picker and stored in `pending_calling_at_crs` (C11). |
| Visit | One board session from open until leave, or until Track train returns (D17, ADR-009). |

## Components touched

| Component (`components.md`) | Change | What it holds |
|---|---|---|
| `BoardPagePlanner` (new, `:domain`) | pure | Windows, limits, Show more, strip pages, fan-out, merge, request cap |
| `BoardSession` (changed, `:domain`) | add events, effects and state | Fill paging and pins slots; never rename U5 or U6 members (C7) |
| `StationBoardViewModel` (changed, `:app`) | planner, favourites, calling points | Execute each `LoadBoard`; feed results back as events |
| `StationBoardScreen` (changed, `:app`) | draw mode, chips, strip, expand | ModeSwitch, ChipRow, EarlierStrip, expanded rows |
| `BoardDesignSystem` (changed, `:app`) | new composables | Mode switch, chip row, Earlier strip, pin star |
| `FavouritesStore` (changed, `:app`) | ordered key | Newest pin first; old accessors stay alphabetical (C11, ADR-010) |
| `AppNavigation` (changed, `:app`) | picker route | `pending_calling_at_crs`; Track train sets `board_reset_on_return` |
| `SearchFeature` (changed, `:app`) | result contract | Board picker returns a CRS; Search elsewhere is unchanged (AC3.3.4) |
| `BoardProjector`, `ServiceDayClock`, `BoardRepository` | unchanged | U4 projection, clock and `/service` fetch stay as landed |
| `BoardCache` | unchanged | U7 writes the same default view at any Show more depth |

U7 has no NFR stage. The up-to-10 requests per refresh are checked against U6's NFR1 timing record (`unit-of-work.md`).

## Assumptions settled here

These corners were silent or split across later documents. Each is a design rule, not a question (`corner-checklist.md`).

| Corner | Rule |
|---|---|
| Questions | Construction questions stay exceptional. The stories, ACs, ADR-019, C7 and C11 already settle the behaviour. |
| Mode switch fill | A C1 answer lists one mode, so a switch cannot re-project the other mode's trains. If this visit already holds a good answer for the new mode that fills the current page (`k` rows, or `hasMoreAfter` false), show it at once at the top and make no request (AC3.1.3, D8). Otherwise request one page for the new mode and show any rows already held meanwhile. |
| Mode memory | The session keeps the last good answer per mode for this visit. A poll still asks only the active mode. |
| Arrivals reset | Switching to Arrivals resets `Toward ★` or `Calling at…` to `All` and discards that choice. Switching back does not restore it (AC3.1.5). `All` and `Next 60 min` stay (D17). |
| Strip on mode switch | The strip collapses and `s` resets to 0 (AC3.1.8, D17). Strip state is not kept per mode. |
| Next 60 inclusive end | C1 `before` is exclusive. The planner sends `before` as now plus 61 minutes so a service at now+60 is in and now+61 is out (AC3.2.3). When that end is at or after the next cutover, `before` is the cutover. |
| Calling at this Station | The server already returns 400 for `toCrs` equal to `crs`. The picker refuses that pick before any request and leaves the previous filter (AC3.3.1). |
| Public calls only | `Calling at…` lists trains with a public call at the chosen Station after this one. A pass-through with no public call is not listed (FR2.5, AC3.3.2). |
| Show more ties | Stateless paging re-asks with a larger `limit`. The new answer is a superset, so a shared minute and a delayed train that crosses a page edge appear once (AC3.2.2, ADR-019). Cancelled upcoming rows count toward the 10 (FR2.6). |
| Collapsed strip count | `All` and `Calling at…` read `earlierCount` as "Earlier · N trains" (AC3.4.2). Under `Toward ★` the collapsed strip reads "Earlier" with no count until the strip opens and merged rows can be counted (ADR-019 amendment). |
| Empty strip hour | An empty hour still shows "Show earlier" while `hasMoreBefore` is true (AC3.4.4). At the cutover with no more rows, the control becomes "Start of today's timetable". |
| Strip pages | Page `s` covers `[now − 60s, now − 60(s−1))` on the effective key. Upcoming uses `after` now, so a row is never in both lists (AC3.4.3). One strip request asks for the whole open range, not one request per hour (ADR-019). |
| Toward ★ pin count | Exclude this Station, take the 5 most recent remaining pins. If more than 5 remain, the board says "Showing trains toward your 5 latest pins" (AC3.6.2). |
| Toward ★ failures | One failed favourite: merge the others, mark Stale, say "1 pinned station couldn't be checked" (or the count). All fail: treat as a failed refresh and keep the last good board (AC3.6.4). |
| Request cap | At most 5 favourite requests per window. With the strip open on `Toward ★` a refresh may send up to 10 (ADR-019 amendment to AC3.6.5). Each request carries at most one favourite (AC3.5.3). |
| Cache write | U7 writes the successful live default-view answer at any Show more depth. Arrivals, `Next 60 min`, `Toward ★`, `Calling at…` and every strip answer are never written (C12, ADR-007). |
| Expand identity | Expand uses `serviceGuid` and the row's `runDate`. A cancelled row has no identity: no chevron, no expand, Track train disabled (AC3.7.3). |
| Return from Track train | Sets `board_reset_on_return`. The next enter is a new visit: Departures, `All`, strip collapsed, no row expanded (AC3.7.6, D17). The picker never sets that flag (C11). |
| Calling hint | U4 already copies at most 3 `nextCalls` CRS codes. U7 formats "via A, B" with catalogue names, or the CRS when the name is missing. An empty hint is omitted. No `/service` fetch is made for the hint (AC3.8.1, FR2.8). Arrivals uses the same field, which C1 fills with stops already passed, or omits it (AC3.8.2). |
| Ceiling copy | When the ceiling cuts the window, Show more hides and the board says "Showing the first rows" (ADR-019). |
| Filter empty vs No more today | An active filter with no matching upcoming rows uses that filter's message. It never shows "No more today" (AC3.2.5). |
| Placeholders | A filter, Show more, strip open or mode request that needs the network shows placeholder rows, never an empty message (AC3.2.4). |
| Leave the Station | Filter, Calling at, depth, strip and expansions reset on leave. Mode is not kept across an app restart (AC3.1.4, AC3.2.1, AC3.3.3). |
| Pins stay on device | Favourites are never uploaded. A board request never carries more than one `toCrs` (FR5.2, AC3.5.3). |
| Old favourites | Until the first toggle writes the ordered key, the old set is read once in alphabetical order. A new pin is the most recent. No second store (AC3.5.2, C11). |
| Clock-change days | D15 inexactness stays. The planner uses `ServiceDayClock` wall-clock minutes. The shared fixture already records the expected values (AC3.4.8). |
| Disruption chip | Still reads upcoming rows of the active mode only, never the Earlier strip (U6, ADR-011). |
| Saved copy on open | Open still paints the saved copy first. That copy is a default-view Departures answer. The live request then uses the planner's first page (`k = 1`). |

## Completed seam sketches

### C7. `BoardSession` additions

U5 and U6 members stay. U7 adds the members below. Time arrives on the event. The reducer stays pure. `CallingPointsLoaded` and `LoadCallingPoints` already exist; U7 fills them.

```kotlin
enum class BoardFilter { All, Next60, TowardStar, CallingAt }

data class ExpandState(
    val guid: String,
    val runDate: String,
    val status: ExpandStatus,          // Loading, Loaded, Failed
    val stops: List<CallingPointStop>,
)

// Added state fields (earlier fields unchanged):
// filterKind: BoardFilter            // All on open
// callingAtCrs: String?
// pageCount: Int                     // k, 1 on open
// stripPageCount: Int                // s, 0 on open
// stripExpanded: Boolean
// lastGoodByMode: Map<BoardMode, BoardAnswer>
// inFlightIds: Set<Int>
// planPurpose: PlanPurpose           // Upcoming, Strip, Both
// expansions: Map<String, ExpandState>  // key is guid|runDate
// favouriteNote: String?
// ceilingNote: String?
// pinned: Boolean
// orderedFavourites: List<String>

sealed interface BoardEvent {
    // existing U5 and U6 events unchanged
    data class FilterChanged(val filter: BoardFilter, val now: ZonedDateTime) : BoardEvent
    data class CallingAtPicked(val crs: String, val now: ZonedDateTime) : BoardEvent
    data object CallingAtCleared : BoardEvent
    data class ShowMore(val now: ZonedDateTime) : BoardEvent
    data class StripToggled(val now: ZonedDateTime) : BoardEvent
    data class ShowEarlier(val now: ZonedDateTime) : BoardEvent
    data class PinToggled(val now: ZonedDateTime) : BoardEvent
    data class FavouritesChanged(val ordered: List<String>) : BoardEvent
    data class RowToggled(val guid: String, val runDate: String) : BoardEvent
    data class CallingPointsRetry(val guid: String, val runDate: String) : BoardEvent
}

sealed interface BoardEffect {
    // existing effects unchanged; LoadBoard now carries a planned BoardRequest
    data class WriteFavourites(val crs: String, val pin: Boolean) : BoardEffect
    data class NavigateExplore(val serviceGuid: String) : BoardEffect
}
```

`Opened` still emits `ReadCache` first. After a hit or miss the live load is a planner plan, not the U5 default request. `ModeChanged` stays the U5 event; U7 fills the D8 rule.

The session asks `BoardPagePlanner.plan(...)` for the request list and `BoardPagePlanner.merge(...)` when every in-flight id of that plan has returned or some have failed.

### C10. Screen state additions

Existing U5 and U6 fields stay. `Content` gains the mode, chips, strip, pin, expansions and notes.

```kotlin
data class Content(
    // U5 and U6 fields unchanged
    val mode: BoardMode,
    val chips: List<ChipState>,
    val strip: StripState?,
    val pin: PinState,
    val showMore: Boolean,
    val expansions: Map<String, ExpandState>,
    val favouriteNote: String?,
    val ceilingNote: String?,
)
```

`Message` gains the three filter-empty kinds. NoData still hides mode, chips and freshness (AC1.4.4). NoMoreToday keeps the strip slot so U7 can fill it when earlier rows exist (U5 R-06).

### C11. Ordered favourites and picker

| Item | Rule |
|---|---|
| `orderedFavouritesFlow` / `getOrderedFavourites()` | Newest pin first. |
| `favouritesFlow` / `getFavourites()` | Unchanged, alphabetical. |
| Ordered key | Written on the first toggle. Until then the old set is read once, alphabetically. |
| `pending_calling_at_crs` | Picker writes the chosen CRS. The Station screen applies it and clears it. |
| `board_reset_on_return` | Set before Track train. The next Station enter resets the session. |

## Workflow W1: open a Station

1. Catalogue lookup, CRS normalisation, saved-copy read and Cached paint stay as U6 W1.
2. The live request is the planner's first upcoming page: `BoardRequest(crs, Departures, after=now, limit=10)` (ADR-019). `k = 1`, filter `All`, strip collapsed, no expansion (AC3.1.4, AC3.4.2).
3. A successful live answer replaces the copy's rows. Depth stays `k = 1` unless the user has already asked for more.
4. Record `tap_to_first_board` as U5. U7 does not take a new NFR1 record.

## Workflow W2: switch Departures and Arrivals

1. `ModeChanged` to the other mode. Scroll to the top (AC3.1.3).
2. If the new mode is Arrivals, reset `Toward ★` or `Calling at…` to `All` and discard that choice (AC3.1.5). Dim those two chips with "Departures only".
3. Keep `All` or `Next 60 min` when that chip was active (AC3.1.8). Collapse the strip and set `s = 0`.
4. If this visit already holds a good answer for the new mode that fills the current page, show it at once and make no request. Otherwise emit one page plan and show held rows meanwhile (AC3.1.3, D8).
5. Strict modes stay U4 / U2: Departures lists only departures, Arrivals only arrivals, including start-here, end-here, through, loop and cancelled cases (AC3.1.1, FR2.1a).
6. An Arrivals row shows arrival time, expected time with delay, "from …" origin and platform. Upcoming uses the effective arrival time. Order uses the scheduled arrival time (AC3.1.2).
7. Upcoming still uses the effective time of the active mode (AC3.1.6). A Station that only starts services shows "No more arrivals today" (AC3.1.7).
8. The mode survives a refresh and is not kept across an app restart (AC3.1.4).

## Workflow W3: filter chips and Show more

1. Chips are `All`, `Toward ★`, `Next 60 min` and `Calling at…`. One is active. `All` is the default. Tapping the active chip is a no-op. The filter survives refresh and resets on leave (AC3.2.1).
2. `All` shows the first `10 * k` upcoming rows. With 6 upcoming it shows 6 and no Show more. Show more raises `k` by 1 and re-asks. Cancelled upcoming rows count. Ties and a delayed train that crosses a page edge appear once (AC3.2.2).
3. `Next 60 min` keeps services from now through now+60 inclusive, in service-day order, ends at the cutover when before it, and has no row cap and no Show more (AC3.2.3). A Station with 25 trains in that window shows 25.
4. A chip or Show more that needs a new request shows placeholder rows while loading (AC3.2.4).
5. Filter-empty messages (AC3.2.5):
   - `Next 60 min`: "No trains in the next 60 minutes." Action: Show all.
   - `Toward ★`: "No trains toward your pinned stations." Action: Show all.
   - `Calling at…`: "No trains from here stop at \<X\>. Only trains that stop there are shown." Action: Clear filter.
6. Show more and the strip also work while `Toward ★` or `Calling at…` is active, on the filtered list (AC3.2.6, FR2.7a).
7. When the ceiling cuts a window, hide Show more and show "Showing the first rows".

## Workflow W4: Calling at

1. Tapping `Calling at…` opens the Station picker. Backing out leaves the previous filter (AC3.3.1).
2. A pick of this Station is refused. A pick of another Station sets the chip to "Calling at \<Station\>" with a close mark and requests that `toCrs`.
3. Trains that call at the chosen Station after this one, including trains that end there, are listed. Trains that called there earlier, or that pass with no public call, are not (AC3.3.2).
4. The choice survives refresh and clears on leave. The close mark and Clear filter both clear it (AC3.3.3).
5. The picker returns the chosen CRS through `pending_calling_at_crs`. Search, Nearby and the other Search entries keep today's behaviour (AC3.3.4, ADR-009).

## Workflow W5: Earlier strip

1. The strip is collapsed on open. Departures label "Earlier". Arrivals label "Earlier arrivals". Collapsed `All` or `Calling at…` reads "Earlier · N trains" from `earlierCount`. Collapsed `Toward ★` reads "Earlier" with no count (AC3.4.2, ADR-019).
2. Show opens `s = 1` and requests the strip window. Rows whose active-mode time is before now appear above a "Now" divider. Upcoming rows stay below (AC3.4.3).
3. "Show earlier" raises `s` by 1 and re-asks the wider strip window. Pages are `[now−60s, now−60(s−1))`, so a row appears once.
4. An empty hour with earlier services beyond it keeps "Show earlier". At the cutover with no more rows, "Start of today's timetable" replaces the control (AC3.4.4). The cutover may be 04:00 or another configured value (AC3.4.5).
5. A cancelled train due at 18:42, opened at 18:50, is listed as Cancelled in the strip only, in both modes (AC3.4.1).
6. Service-day order: at 23:50, `Next 60 min` includes 00:10 and 00:50, excludes 00:51 and 23:45, and 00:10 sorts after 23:55. A string sort is never used (AC3.4.6). At 00:20 the strip lists 23:xx of the same service day. At 03:30, 03:40 and 03:55 are upcoming, 23:10 and 01:00 are in the strip, and the strip starts at the previous 04:00. At 04:00:00 the new service day starts (AC3.4.7).
7. Clock-change days follow the shared fixture, including the D15 divergence (AC3.4.8).
8. A refresh re-asks the strip with the same `s`. A failed refresh keeps the loaded strip rows (AC3.4.9).

## Workflow W6: pin a Station

1. If this Station is in the store, the header star is filled; otherwise an outline. A tap toggles at once and updates the store once (AC3.5.1).
2. A short message says "Pinned \<station\>" or "Removed \<station\> from pins".
3. Accessible name: "Pin \<station\>" or "Unpin \<station\>" with its state.
4. An old unordered set loads with no loss, alphabetically. A new pin is the most recent (AC3.5.2).
5. Nothing about favourites is uploaded. No request carries more than one favourite (AC3.5.3, FR5.2).

## Workflow W7: Toward ★

1. With no favourite other than this Station, the chip is dimmed. A tap says "Pin a station with the star to use this". Accessible name: "Toward favourites, unavailable: pin a station first" (AC3.6.1).
2. With 6 favourites, use the 5 most recent after excluding this Station. Unpinning one brings the sixth in at the next refresh. If more than 5 remain, say "Showing trains toward your 5 latest pins" (AC3.6.2).
3. One request per chosen favourite, same window and limit, merged in effective-time order and de-duplicated by row key. A train that calls at two favourites appears once. The first 10 of the merge equal the first 10 of the union (AC3.6.3).
4. One failed favourite: show the others, note "1 pinned station couldn't be checked", mark Stale. All fail: failed refresh, last good board stays (AC3.6.4).
5. A poll re-issues the same favourite requests: one per favourite, at most 5 per window, each limited by the window and limit. With the strip open the same rule applies to the strip window, so a refresh may send up to 10 requests (AC3.6.5 as amended by ADR-019).

## Workflow W8: expand a row

1. A tap on a row with a service identity opens calling points: booked and expected times, this Station marked, passed stops dimmed, and the Calling at Station marked when that filter is active. A second tap collapses with no request. Several rows may be open (AC3.7.1).
2. While loading, the area shows "Loading stops…". On failure, including 404, "Couldn't load stops" with Try again. The board stays. A second tap while loading makes no second request (AC3.7.2).
3. A cancelled row has no chevron, does not expand, and Track train is disabled (AC3.7.3).
4. Track train opens the existing explore train route with the service identity and sets `board_reset_on_return`. Alert is disabled, labelled "Coming soon", and does nothing (AC3.7.4).
5. A refresh keeps expanded rows and does not re-fetch loaded calling points. If an expanded train becomes cancelled, that row collapses and shows Cancelled (AC3.7.5).
6. Return from Track train is a new visit (AC3.7.6).

## Workflow W9: calling hint

1. When `callingHint` is non-empty, line two shows "via A, B" with at most 3 stops. Truncation is the first 3 codes U4 already kept (AC3.8.1).
2. When the field is absent or empty, omit the hint. Do not fetch `/service` for it.
3. In Arrivals the hint shows the stops the train came through, or is omitted (AC3.8.2).

## Workflow W10: refresh keep, cache and poll

1. U6 poll, 15-second timer and in-flight skip stay. A refresh asks the planner for the current `k`, filter, mode and strip `s`, so at least the loaded rows come back (AC2.1.6, FR2.11).
2. Depth, expansions, strip pages, mode and filter survive a successful refresh. A row whose key is gone is dropped silently.
3. A successful live default-view answer writes the saved copy at the current Show more depth. Any other view leaves the copy unchanged.
4. A failed refresh keeps the last good upcoming rows and strip rows.

## Screen state machine

```mermaid
stateDiagram-v2
    [*] --> Lookup
    Lookup --> NotFound: catalogue miss
    Lookup --> CacheRead: Station found
    CacheRead --> CachedRows: valid saved copy
    CacheRead --> Loading: miss
    Loading --> Rows: live upcoming rows
    Loading --> NoData: both modes empty
    Loading --> NoMoreToday: data, no upcoming, All
    Loading --> FilterEmpty: filter, no match
    Loading --> FirstLoadError: failed, no copy
    Loading --> NotReady: 503, no copy
    CachedRows --> Rows: live success
    CachedRows --> StaleRows: live failure
    Rows --> Refreshing: poll or manual
    Rows --> ModeSwitch: Departures or Arrivals
    Rows --> FilterLoad: chip, Show more, strip
    ModeSwitch --> Rows: page filled or loaded
    FilterLoad --> Rows: matching rows
    FilterLoad --> FilterEmpty: no match
    Refreshing --> Rows: success
    Refreshing --> StaleRows: failure, last good stays
    StaleRows --> Rows: later success
    FilterEmpty --> Rows: Show all or Clear filter
    NoMoreToday --> ModeSwitch: other mode
    FirstLoadError --> Loading: Try again
    NotReady --> Loading: Try again
```

Text fallback: a found Station reads the saved copy, then loads the first upcoming page. Rows accept a mode switch, a chip, Show more or the strip. A filter with no match shows that filter's message. Refresh keeps depth, expansions and strip pages. A later failure keeps the last good board.

## Pane precedence

Exactly one pane shows (AC1.4.1), extended for filters:

| Order | Pane | When |
|---|---|---|
| 1 | Loading | First load running, no good board. Placeholders. |
| 2 | FirstLoadError | First load failed, no good board, not a 503 reason. |
| 3 | NotReady | 503 `missing`, `deleted`, `locked` or `older-schema`, no good board. |
| 4 | Rows | Upcoming rows present, including cancelled upcoming rows. |
| 5 | FilterEmpty | Active filter, successful answer, no matching upcoming rows. |
| 6 | NoData | Successful empty Station after the other-mode check. |
| 7 | NoMoreToday | Station has data, no upcoming rows, filter `All`. |

A request in flight for a chip, Show more, strip or mode shows placeholders in the body and does not jump to FilterEmpty or NoMoreToday (AC3.2.4).

## Request table

| View | Requests | `after` | `before` | `limit` | `toCrs` |
|---|---|---|---|---|---|
| All, page `k` | 1 | now | omitted | `10 * k` | omitted |
| Next 60 min | 1 | now | now+61, or cutover | omitted | omitted |
| Calling at X, page `k` | 1 | now | omitted | `10 * k` | X |
| Toward ★, page `k` | 1 per favourite, at most 5 | now | omitted | `10 * k` | that favourite |
| Strip, `s` pages, All or Calling at | 1 | now−60s, clamped to cutover | now | omitted | Calling at only |
| Strip, Toward ★ | 1 per favourite, at most 5 | same | now | omitted | that favourite |
| Refresh | same as the current view, plus strip if open | same | same | same | same |

`after` and `before` are `HHMM` from `ServiceDayClock`. The app always sends `mode`, so every U7 request is service-day mode.

## Failure table

| Failure | Board | Cache | Poll |
|---|---|---|---|
| First page fail, no copy | FirstLoadError or NotReady | unchanged | Try again |
| Refresh fail, good board | last good rows and strip stay | unchanged | next tick retries |
| One Toward ★ request fail | other favourites merge; Stale; note | unchanged | next tick retries |
| All Toward ★ requests fail | last good board | unchanged | next tick retries |
| Calling points fail or 404 | board unchanged; "Couldn't load stops" | unchanged | Try again on that row |
| Ceiling cut | rows shown; Show more hidden | default view still written | continues |
| Picker cancelled | previous filter stays | unchanged | unchanged |
| In-flight refresh | skip second plan | unchanged | next due tick after the plan |

## How later Units use this

| Slot | U7 fills | Later Unit |
|---|---|---|
| youAreHere | unchanged slot | U8 header subtitle |
| paging, pins | planner, chips, strip, star, expand, hint | U9 asserts names, 48 dp and focus |

## Derived views

### Screen structure

```mermaid
erDiagram
    STATION_BOARD_VIEW_MODEL ||--|| BOARD_SESSION : reduces
    STATION_BOARD_VIEW_MODEL ||--|| BOARD_PAGE_PLANNER : "plan and merge"
    STATION_BOARD_VIEW_MODEL ||--|| FAVOURITES_STORE : "ordered pins"
    STATION_BOARD_VIEW_MODEL ||--|| BOARD_REPOSITORY : "board and calling points"
    BOARD_SESSION ||--|| BOARD_PAGE_PLANNER : "windows"
    BOARD_SESSION ||--o{ BOARD_REQUEST : emits
    BOARD_PAGE_PLANNER ||--|| SERVICE_DAY_CLOCK : "HHMM bounds"
    STATION_BOARD_SCREEN ||--|| MODE_SWITCH : draws
    STATION_BOARD_SCREEN ||--|| CHIP_ROW : draws
    STATION_BOARD_SCREEN ||--o| EARLIER_STRIP : draws
```

Text fallback: the view model reads favourites, asks the planner, runs repository effects and reduces through BoardSession. The screen draws the mode switch, chips and, when present, the Earlier strip.

### Rules summary

UI Unit: rules live as numbered workflows and the assumption table in this file, and as component rules in `frontend-components.md`. There is no `rules.md`.

| Group | Where | Subject |
|---|---|---|
| Open and first page | W1 | AC3.1.4, AC3.4.2 |
| Mode switch | W2 | US3.1 |
| Chips and Show more | W3 | US3.2 |
| Calling at | W4 | US3.3 |
| Earlier strip | W5 | US3.4 |
| Pins | W6 | US3.5 |
| Toward ★ | W7 | US3.6 |
| Expand and Track train | W8 | US3.7 |
| Calling hint | W9 | US3.8 |
| Refresh, cache, poll | W10 | FR2.11, C12 |

## How the design is tested

Android verification is a unit test on the planner, the session, FavouritesStore and the view model (`stories.md` test conventions). Shared fixture cases cover AC3.1.1, AC3.1.6, AC3.2.3, AC3.4.5 to AC3.4.8. MockWebServer covers AC3.5.3. TalkBack names, 48 dp targets and scroll anchoring stay residual or U9. Test-after, Standard strategy, no line-coverage gate. Code Generation writes the tests after each layer. The Construction Verification Command stays the recorded server, web and Android unit command.
