# Functional specification: U6 `u6-freshness-disruption` (Release 0.5 "Stations & boards")

The Station board keeps itself up to date, says how fresh it is, paints a saved copy first, and shows a dismissible disruption chip. This Unit fills U5's freshness, cache and disruption slots. `frontend-components.md` holds the pill and the chip. This file is the source of truth for workflows and screen states. Seams C7, C10 and C12 are extended here. Wire contracts C1 to C4 stay in [KDD-008](../../../../../../../../docs/kdd/008-board-contract.md). U5's first-page board stays as landed (`unit-of-work.md`, `components.md`, `contract-summary.md`). Integration points in U5: `construction/u5-board-first-page/functional-design/functional-spec.md` (C7 events, `freshnessSlot`, `disruptionSlot`) and `construction/u5-board-first-page/functional-design/frontend-components.md` (header freshness slot, disruption slot).

Stories this Unit answers for (`unit-of-work-story-map.md`, `stories.md`): US2.1 (SCRUM-14), US2.2 (SCRUM-15), US2.3 (SCRUM-16), and AC1.3.6 of US1.3 (SCRUM-12). US1.3's other criteria stay with U5. Modes, Show more, the Earlier strip, pins, calling points and "You're here" stay with U7 and U8.

## Glossary

| Term | Meaning |
|---|---|
| Saved copy | One on-device JSON file per Station holding the last good default-view answer (C12, ADR-007). Also called the board cache. |
| Default view | Departures, filter `All`, no window, no second Station. U5's default request. U7 later adds Show more depth on this same view. |
| Live / Cached / Stale | The three freshness states (AC2.1.3). Cached lasts until the first live refresh of this visit completes, success or failure. |
| Age | Whole seconds from live receipt on the device, or from the saved copy's `fetchedAt`. Clamped to 0 if the clock moved back (AC2.1.8). |
| Good board | A successful projection already on screen for this Station visit, live or from the saved copy. |
| Poll | The 15-second automatic refresh (FR3.1). |
| Chip | The one-line disruption banner "Disruption affecting \<station\>" (AC2.3.1). |
| Dismissal set | In-memory set of Station codes whose chip was closed. Lives for the app process (AC2.3.2). |

## Components touched

| Component (`components.md`) | Change | What it holds |
|---|---|---|
| `BoardFreshnessPolicy` (new, `:domain`) | pure | Cached / Stale / Live and the 90 s threshold |
| `BoardDisruptionRule` (new, `:domain`) | pure | Same thresholds as `DeriveBoardDisruption`, over upcoming `BoardRowModel` rows |
| `BoardSession` (changed, `:domain`) | add events, effects and state | Fill U5 slots; never rename U5 members (C7) |
| `BoardCache` (new, `:app`) | files | C12 read, write, miss-delete, 10-station LRU |
| `StationBoardViewModel` (changed, `:app`) | timer, cache, dismissal set | Execute effects; feed results back as events |
| `StationBoardScreen` (changed, `:app`) | draw pill and chip | FreshnessPill, DisruptionChip |
| `BoardDesignSystem` (changed, `:app`) | two composables | Pill and chip |
| `DeriveBoardDisruption` (unchanged, `:app`) | characterisation first | Home and journey options keep this rule (ADR-011) |
| `ServiceDayClock` (U4) | unchanged | Current `serviceDate` for cache validity |

## Assumptions settled here

These corners were silent or split across later documents. Each is a design rule, not a question (`corner-checklist.md`).

| Corner | Rule |
|---|---|
| Pill wording | Visible text follows `interaction-spec.md` and ADR-015: `Live · 12 s`, `Cached · 2 h`, `Stale · 3 min`. The accessible name keeps "ago": "Live, updated 12 seconds ago". FR3.2's "Updated Ns ago" is the older line this pill replaces. |
| Saved-copy write | AC2.2.1 names "first page of 10 rows". ADR-007 and C12, later approved, save the latest default-view answer at any Show more depth so a refresh that asks for the loaded rows (AC2.1.6) still updates the copy. U6 has no Show more. U5's default request is uncapped, so U6 writes that successful default Departures / `All` answer, including an empty success. U7 keeps the same default-view write at any Show more depth. Filtered, Arrivals, strip and Nearby peek answers are never written. |
| Chip dismissal | FR3.5 says "session". AC2.3.2 and the interaction spec say the app process. The process is the rule: a new process shows the chip again. |
| Disruption input | The chip reads upcoming rows of the active mode only, never the Earlier strip (ADR-011). Green means no chip. Amber or red means the chip. |
| Deactivated rows | `BoardRowModel.status` Deactivated counts as a cancellation for the board rule, matching U5's cancelled display. |
| Half delayed | "At least half delayed" is `delayedCount * 2 >= upcomingCount`, the same test `DeriveBoardDisruption` uses. |
| Background stop | Polling runs while the screen is started. Hiding the screen stops the 15-second timer at once (FR3.1, no background poll). After 120 seconds not visible, a test sees no repository calls (AC2.1.1). A return after more than 15 seconds starts one refresh at once (AC2.1.7). |
| Load gate | A failed tick marks Stale and the next tick retries. The reducer never waits on a timetable load cycle (AC2.1.2). |
| U6 refresh keep | A new board keeps the rows, the pill, the chip and its dismissed state. A row whose key is gone is dropped silently. Depth 20, expanded rows, strip pages, mode and filter belong to U7; U6 designs the keep-across-refresh mechanics those later cases reuse (AC2.1.6). |
| Cache directory | `board-cache` under the app's private files folder, not the Room database folder (AC2.2.6, NFR5). CRS is the file stem, upper case. |
| Disk full | An atomic write that cannot finish leaves the previous file. The visit continues on the live or last good board. |
| Current service day at open | Until an answer arrives, `serviceDate` uses the default cutover `0400` from `ServiceDayClock`. A copy whose `serviceDate` differs is a miss and is deleted (D7, AC2.2.3). |
| Empty success | An empty successful default-view response overwrites the saved copy (AC2.2.1). A later open of that Station can paint NoData or NoMoreToday from the copy, then the live request follows. |
| N = 10 | The cache keeps 10 most recently opened Stations (AC2.2.5, ADR-007). |

## Completed seam sketches

### C7. `BoardSession` additions

U5 members stay. U6 adds the members below. Time arrives on the event. The reducer stays pure.

```kotlin
enum class Freshness { Live, Cached, Stale }

data class FreshnessView(
    val state: Freshness,
    val shortAge: String,          // "12 s" / "3 min" / "2 h"
    val spokenAge: String,         // "12 seconds ago"
    val announce: Freshness?,      // Stale or Live, once per change
)

data class BoardDisruption(
    val crs: String,
    val severity: DisruptionSeverity,  // Green, Amber, Red
    val cancelledCount: Int,
    val delayedCount: Int,
    val maxDelayMinutes: Int,
)

// Added state fields (U5 fields unchanged):
// lastGoodAnswer: BoardAnswer?
// receivedAt: ZonedDateTime?          // live receipt, or copy fetchedAt
// fromCache: Boolean
// lastRefreshFailed: Boolean
// freshness: FreshnessView?
// disruption: BoardDisruption?
// chipVisible: Boolean
// screenStarted: Boolean
// lastPollAt: ZonedDateTime?

sealed interface BoardEvent {
    // existing U5 events unchanged
    data class CacheHit(val entry: BoardCacheEntry, val now: ZonedDateTime) : BoardEvent
    data class CacheMiss(val now: ZonedDateTime) : BoardEvent
    data class ScreenStarted(val now: ZonedDateTime) : BoardEvent
    data class ScreenStopped(val now: ZonedDateTime) : BoardEvent
    data object ChipDismissed : BoardEvent
}

sealed interface BoardEffect {
    // existing U5 effects unchanged
    data class ReadCache(val crs: String, val serviceDate: String) : BoardEffect
    data class WriteCache(val crs: String, val serviceDate: String, val answer: BoardAnswer, val fetchedAt: ZonedDateTime) : BoardEffect
    data class TouchCache(val crs: String, val openedAt: ZonedDateTime) : BoardEffect
}
```

U5 `Tick` still owns "Still loading…" on a first load with no copy. U6 also uses `Tick` to update age, choose freshness, and re-project the last good answer at least once a minute (AC2.1.9). The view model owns the 15-second timer and emits `RefreshRequested` on each due poll.

`Opened` no longer starts the live load as its only effect. It emits `ReadCache` first. `CacheHit` paints, then emits `LoadBoard`. `CacheMiss` emits `LoadBoard` and shows Loading, as U5 did.

### C10. Screen state additions

Existing U5 fields stay. `Content` gains freshness and the chip. `freshnessSlot` remains for the loading copy when there is no pill yet.

```kotlin
data class Content(
    // U5 fields unchanged
    val freshness: FreshnessView?,     // null while loading copy or when the pill is hidden
    val chip: DisruptionChipState?,    // null when absent or dismissed
)

data class DisruptionChipState(
    val text: String,                  // "Disruption affecting Birmingham New Street"
    val closeName: String,             // "Dismiss disruption"
)
```

`Message` NoData still hides freshness (AC1.4.4). FirstLoadError and NotReady with no good board show no pill (`interaction-spec.md`).

### C12. Saved copy

The shared schema in `contract-summary.md` is the file format. U6 completes the read and write rules in W6.

| Field | Rule |
|---|---|
| `formatVersion` | Constant `1`. Another value is a miss and is deleted. |
| `crs` | Upper-case Station code. Must match the file stem. |
| `serviceDate` | `YYMMDD`. Used only when it equals the current service day. |
| `cutover` | From the saved answer. |
| `fetchedAt` | ISO-8601, Europe/London. Age for a Cached board. |
| `lastOpenedAt` | ISO-8601, Europe/London. LRU key. A successful open updates it. |
| `answer` | Decoded `BoardAnswer` (C6), re-encoded. No location, favourites or personal data. |

## Workflow W1: open a Station

1. Catalogue lookup and CRS normalisation stay as U5 W1.
2. Reduce `Opened`. Emit `ReadCache` with the current `serviceDate` (default cutover until an answer exists).
3. Cache miss, corrupt, truncated, old format or other service day: treat as a miss, delete a bad file, emit `LoadBoard`, show Loading (AC2.2.2, AC2.2.3).
4. Cache hit: project the saved answer against the current clock so a train that has left is not upcoming (AC2.2.4). Show `Board(Cached)` before the live request completes (AC2.2.2). Emit `LoadBoard` at once. Emit `TouchCache` so recency updates (AC2.2.5).
5. Record `tap_to_first_board` when the first content or message appears, as U5. The NFR1 median is AC2.2.7, taken in U6 NFR work.

## Workflow W2: first live answer of a visit

1. Ignore a `requestId` that is not in flight (U5).
2. Success with a default-view answer: replace the projection, set `fromCache` false, set `receivedAt` to the event time, choose Live unless age already exceeds 90 s, write the saved copy (W6), derive the chip (W7).
3. Success that empties the board: keep U5 pane rules. Empty success still writes the copy (AC2.2.1).
4. Failure after a saved copy: keep the copy's rows, set Stale, keep age from `fetchedAt` (AC2.1.4). Next success gives Live.
5. Failure or not-ready with no good board: U5 FirstLoadError or NotReady. No pill (`interaction-spec.md`).
6. Not-ready or other failure with a good board: keep the board (FR3.3, FR3.4, AC2.1.5). Polling continues.

## Workflow W3: poll, manual refresh, keep state

1. While the screen is started, the view model starts a refresh about every 15 seconds, give or take 3 (AC2.1.1).
2. A refresh already in flight skips the next tick. No second request (AC2.1.2, U5 W3).
3. Manual refresh starts exactly one refresh and restarts the 15-second timer (AC2.1.7).
4. A new board keeps upcoming rows the user can still see, the pill, and the chip. A row key that disappeared is dropped silently (AC2.1.6). U6's request stays the default request and returns every upcoming row U5 already listed, so it already asks for at least the loaded rows.
5. Screen stopped: stop the timer. No poll while hidden. After 120 seconds not visible there are no repository calls (AC2.1.1).
6. Screen started again after more than 15 seconds: one refresh at once. Freshness follows AC2.1.3 (a gap of 90 seconds or less is still Live; over 90 seconds is Stale) (AC2.1.7).

## Workflow W4: freshness policy

`BoardFreshnessPolicy.choose` applies the first rule that matches (AC2.1.3, FR3.2):

1. Cached: the board on screen came from the saved copy and no live refresh of this visit has completed.
2. Stale: the last live refresh failed, or age is over 90 seconds. Exactly 90 seconds is Live. 90 seconds and 1 ms is Stale.
3. Live: otherwise.

Age for a live board counts from receipt on the device. Age for a saved copy counts from `fetchedAt`. Negative age clamps to 0.

Short age and spoken age:

| Age | Short (pill) | Spoken |
|---|---|---|
| under 60 s | `N s` | `N seconds ago` |
| 60 s to 59 min | `N min` | `N minutes ago` |
| 60 min and over | `N h` | `N hours ago` |

One minute or one hour uses the same unit forms. The pill always shows the state word as well as the colour (`interaction-spec.md`).

Loading with no copy keeps U5's "Loading" then "Still loading…". First-load failure and NoData show no pill.

A `Tick` updates the age text. Crossing 90 seconds without a new success moves Live to Stale.

## Workflow W5: clock re-evaluation

Given the last good answer and no network, rows are projected again at least once a minute so a train whose time has passed leaves upcoming (AC2.1.9). The same re-projection runs when a saved copy is opened (AC2.2.4). If that leaves no upcoming rows, U5 pane rules apply.

## Workflow W6: saved copy store

1. Directory: app private files / `board-cache` / `<CRS>.json`. The cache takes that directory and has no Room type (AC2.2.6).
2. Write only a successful live default-view answer. Failure and not-ready never overwrite a good copy (AC2.2.1).
3. Write a temp file, then rename (C12). A half-written temp is never read as a copy.
4. Read: parse, check `formatVersion`, `crs` and `serviceDate`. Any failure is a miss; delete that file; no crash (AC2.2.3).
5. After a successful open or write, keep at most 10 Station files. Evict the least recently opened. Re-writing the same Station never grows the count (AC2.2.5).
6. Stored fields are the C12 payload only. No location (AC2.2.6, NFR7).

## Workflow W7: disruption chip

1. Pin `DeriveBoardDisruption` with a characterisation test before the board rule is written (AC2.3.1). Thresholds today: red for any cancellation, max delay ≥ 15 min, or at least half delayed; amber for any delay; green otherwise. Empty input is green.
2. `BoardDisruptionRule` applies those thresholds to upcoming rows of the active mode. It does not read Earlier rows.
3. Green: no chip section. Amber or red: chip "Disruption affecting \<station\>" using the catalogue name, else the CRS (AC2.3.1).
4. Close hides the chip for that Station until the process ends. Other Stations are unaffected. A later disruption at the same Station stays hidden. A new process shows it again (AC2.3.2).
5. A chip that appears during a visit does not move the first visible row (AC2.3.3).

A test checks `BoardDisruptionRule` and `DeriveBoardDisruption` agree on the same rows (ADR-011). Home keeps `DeriveBoardDisruption` unchanged.

## Workflow W8: announcements and focus

A 15-second refresh does not move TalkBack focus (AC1.3.6). When freshness becomes Stale, announce once. When it becomes Live again, announce once. Age text updates do not announce. Platform focus behaviour is a stated residual.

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
    Loading --> NoMoreToday: data, no upcoming
    Loading --> FirstLoadError: failed, no copy
    Loading --> NotReady: 503, no copy
    CachedRows --> Rows: live success
    CachedRows --> StaleRows: live failure
    Rows --> Refreshing: poll or manual
    Refreshing --> Rows: success, Live or Stale by age
    Refreshing --> StaleRows: failure, last good stays
    StaleRows --> Rows: later success
    StaleRows --> Refreshing: next poll
    NoMoreToday --> Loading: other mode or Try again
    FirstLoadError --> Loading: Try again
    NotReady --> Loading: Try again
```

Text fallback: a found Station reads the saved copy first. A hit paints Cached rows, then the live request runs. A miss loads as U5. A live success replaces the copy's rows. A later failure keeps the last good board and marks Stale. Polling continues while the screen is started.

## Freshness and pane table

| Situation | Pane | Pill |
|---|---|---|
| No copy, first load | Loading | Loading / Still loading… |
| Copy hit, live in flight | Rows or empty pane from the copy | Cached · age |
| Live success, age ≤ 90 s | U5 pane from the live projection | Live · age |
| Live success, age > 90 s | same | Stale · age |
| Copy, first live fail | copy rows stay | Stale · age from `fetchedAt` |
| Refresh fail, good board | last good board | Stale · age |
| Not-ready, good board | last good board | Stale |
| First load fail, no copy | FirstLoadError or NotReady | none |
| NoData | NoData | none |
| Chip green or dismissed | unchanged | unchanged |

## Failure table

| Failure | Board | Cache | Poll |
|---|---|---|---|
| Corrupt or other-day file | treat as miss | delete that file | live load still runs |
| Disk full on write | live board stays | previous file kept | continues |
| Network / timeout / 500 | last good board | unchanged | next tick retries |
| 503 not-ready, good board | last good board, Stale | unchanged | continues |
| 503 not-ready, no board | NotReady | unchanged | Try again |
| In-flight poll | skip second request | unchanged | next due tick after the in-flight load |

## How later Units use this

| Slot | U6 fills | Later Unit |
|---|---|---|
| paging | default request, all upcoming rows | U7 Show more depth, strip, filters; keep-across-refresh cases in US3.1, US3.4, US3.7 |
| cache write at depth | default-view answer | U7 writes the same default view at any Show more depth (ADR-007) |
| pins, youAreHere | unchanged slots | U7, U8 |

## Derived views

### Screen structure

```mermaid
erDiagram
    STATION_BOARD_VIEW_MODEL ||--|| BOARD_SESSION : reduces
    STATION_BOARD_VIEW_MODEL ||--|| BOARD_CACHE : "read write"
    STATION_BOARD_VIEW_MODEL ||--|| BOARD_REPOSITORY : "live request"
    BOARD_SESSION ||--|| BOARD_FRESHNESS_POLICY : chooses
    BOARD_SESSION ||--|| BOARD_DISRUPTION_RULE : "upcoming rows"
    BOARD_SESSION ||--o| BOARD_ANSWER : "last good"
    BOARD_CACHE ||--o{ BOARD_CACHE_ENTRY : stores
    STATION_BOARD_SCREEN ||--|| FRESHNESS_PILL : draws
    STATION_BOARD_SCREEN ||--o| DISRUPTION_CHIP : draws
```

Text fallback: the view model reads and writes the cache, asks the repository, and reduces through BoardSession. The session asks the freshness policy and the disruption rule. The screen draws the pill and, when present, the chip.

### Rules summary

UI Unit: rules live as numbered workflows and the assumption table in this file, and as component rules in `frontend-components.md`. There is no `rules.md`.

| Group | Where | Subject |
|---|---|---|
| Open and saved copy | W1, W6 | US2.2 |
| Live replace and failure | W2 | US2.1, US2.2 |
| Poll, keep state | W3 | US2.1 |
| Pill and age | W4 | US2.1 |
| Clock re-evaluation | W5 | AC2.1.9, AC2.2.4 |
| Chip | W7 | US2.3 |
| Announcements | W8 | AC1.3.6 |

## How the design is tested

Android verification is a unit test on the freshness policy, the session, the cache, the disruption rule and the view model timer (`stories.md` test conventions). Characterise `DeriveBoardDisruption` first. TalkBack focus, chip layout and scroll anchoring stay residual or U9. AC2.2.7 is the one-off emulator timing record in U6 NFR work. Test-after, Standard strategy, no line-coverage gate. Code Generation writes the tests after each layer. The Construction Verification Command stays the recorded server, web and Android unit command.
