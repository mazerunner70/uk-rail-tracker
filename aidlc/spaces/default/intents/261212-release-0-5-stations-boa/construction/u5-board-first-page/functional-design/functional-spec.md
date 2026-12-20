# Functional specification: U5 `u5-board-first-page` (Release 0.5 "Stations & boards")

The Station page becomes a board. This Unit reshapes `station/{crs}` in place, draws dense rows from the U4 foundation, and owns the first loading, error and empty panes. `frontend-components.md` holds the screen pieces. This file is the source of truth for workflows and screen states. Seams C7, C10 and the navigation half of C11 are completed here. Wire contracts C1 to C4 stay in [KDD-008](../../../../../../../../docs/kdd/008-board-contract.md). The U4 projector, clock and repository stay as landed (`unit-of-work.md`, `components.md`, `contract-summary.md`).

Stories this Unit answers for (`unit-of-work-story-map.md`, `stories.md`): US1.1 (SCRUM-10), US1.2 (SCRUM-11), US1.3 (SCRUM-12) and US1.4 (SCRUM-13). Freshness, the 15-second poll, the saved copy, modes, chips, the Earlier strip, pins, calling points and "You're here" belong to U6, U7 and U8 (`unit-of-work.md`, `mockups.md`, `interaction-spec.md`).

## Glossary

| Term | Meaning |
|---|---|
| Board | The list of services at one Station (`stories.md`; KDD-002 Station / CRS). |
| Slot | A named place in U5's state, screen or reducer that a later Unit fills. A slot is filled, not redesigned (C7, C10). |
| Default request | `BoardRequest(crs, Departures)` with no `toCrs`, `after`, `before` or `limit`. U5 has no planner; U7 adds one. |
| Upcoming rows | `BoardProjection.upcomingRows` from U4. U5 lists these. Earlier rows stay in the projection for U7's strip. |
| Good board | A successful projection already on screen for this Station visit. |
| Message pane | One of FirstLoadError, NotReady, NoData, NoMoreToday. Loading uses placeholders, never a message. |
| Freshness slot | Header text U5 shows while loading. U6 replaces it with `FreshnessPill`. |
| Navigation route | An app screen address such as `station/{crs}`. Not a KDD-002 Route. |

## Components touched

| Component (`components.md`) | Change | What it holds |
|---|---|---|
| `BoardSession` (new, `:domain`) | pure reducer | C7 events, state, effects; loading, rows, empty panes; named slots |
| `StationBoardViewModel` (new, `:app`) | thin | catalogue lookup, default request, projection, distance, timing |
| `StationBoardScreen` (changed, `:app`) | layout and events | header, slots, rows, panes, Station info sheet |
| `BoardDesignSystem` (new, `:app`) | tokens and `BoardRow`, message panes | 3 px strip, colours, 48 dp, contrast |
| `RowPhraseBuilder` (new, `:domain`) | one phrase per row | US1.3 wording |
| `AppNavigation` (changed, `:app`) | one route builder | `station/{crs}`; C11 keys reserved |
| `SearchFeature`, `ExploreBoard`, Nearby, Home | existing | Entry points keep using the one route. Lists are unchanged (AC1.4.7, AC1.4.8). |
| `LegacyDepartureBoard`, Home, refresh worker | unchanged | Stay on the legacy path (U4, AC5.3.3). |

`StationDetailViewModel` and its tests are replaced by `StationBoardViewModel` (ADR-006).

## Assumptions settled here

These corners were silent in the stories. Each is a design rule, not a question (`corner-checklist.md`).

| Corner | Rule |
|---|---|
| Default page | Default request as in the glossary. Show every upcoming row the projector returns. Do not cap at 10 and do not send a window: those are U7. |
| Live answer is mode-filtered | A C1 answer already lists one mode. U4's `otherModeHasUpcoming` re-projects that same answer, so U5 does not trust it for the other-mode mention. When the pane would be NoMoreToday, U5 issues one other-mode default request and uses that projection. |
| Empty trains after strict mode | If the active-mode answer has no trains, and `earlierCount` or `hasMoreBefore` or `hasMoreAfter` is set, the pane is NoMoreToday, not NoData. If those flags are clear, U5 asks the other mode once. NoData only when both modes have no trains and no paging flags. |
| Failed manual refresh | Last good board stays. The page is never blank because of a later failure (FR3.3). U6 later paints Stale. |
| Older answer arrives last | Only the current `requestId` (or the other-mode id) is applied (C7). |
| Distance | Header shows whole metres from the existing nearby/location path when a fix exists. No fix: CRS only, never "0 m". "You're here" is U8. |
| Dead controls | Pin star, mode switch, chips, disruption chip and Earlier strip are slots. U5 does not draw an inactive copy of a later control (D18). |
| Station info fields | Overflow's only item this release is "Station info". The sheet holds code, operator, address, accessibility and "Open station map" when a map URL exists, matching the current Station record and mockup Q1. AC1.1.3's three fields sit inside that set. |
| Delay figure | U5 shows `+N` from U4 `delayMinutes` on a Delayed row only. Cancelled and Deactivated rows never show `+N` (AC1.2.1, AC1.3.2). |
| Strip width | 3 px, as FR1.3 and AC1.1.8. Cancelled uses a magenta strip of that width. |

## Completed seam sketches

### C7. `BoardSession`

```kotlin
// :domain. Pure. Time arrives on the event. Later Units add; they do not rename these members.
enum class SessionLoad { Idle, Loading, Refreshing, Ready, Failed }
enum class SessionError { FirstLoad, NotReady }
enum class BoardPane { Loading, FirstLoadError, NotReady, Rows, NoData, NoMoreToday }

data class BoardSessionState(
    val crs: String,
    val mode: BoardMode,                 // Departures on open
    val filter: String,                  // slot; U5 keeps "All"
    val load: SessionLoad,
    val error: SessionError?,
    val requestId: Int,
    val otherModeRequestId: Int?,
    val projection: BoardProjection?,
    val otherModeHasUpcoming: Boolean,
    val loadStartedAt: java.time.ZonedDateTime?,
    val stillLoading: Boolean,           // true after 5 s of first load
    val hasGoodBoard: Boolean,
    val freshnessSlot: String?,          // "Loading" / "Still loading…" / null
    val disruptionSlot: Boolean,         // slot; false in U5
    val stripSlot: Boolean,              // slot; false in U5
    val pinSlot: Boolean,                // slot; false in U5
    val youAreHereSlot: Boolean,         // slot; false in U5
)

sealed interface BoardEvent {
    data class Opened(val crs: String, val now: java.time.ZonedDateTime) : BoardEvent
    data class RefreshRequested(val now: java.time.ZonedDateTime) : BoardEvent
    data class Tick(val now: java.time.ZonedDateTime) : BoardEvent
    data class BoardLoaded(
        val requestId: Int,
        val now: java.time.ZonedDateTime,
        val result: BoardResult,
    ) : BoardEvent
    data class OtherModeLoaded(
        val requestId: Int,
        val now: java.time.ZonedDateTime,
        val result: BoardResult,
    ) : BoardEvent
    data class ModeChanged(val mode: BoardMode, val now: java.time.ZonedDateTime) : BoardEvent
    data class CallingPointsLoaded(
        val guid: String,
        val runDate: String,
        val result: CallingPointsResult,
    ) : BoardEvent
}

sealed interface BoardEffect {
    data class LoadBoard(val requestId: Int, val request: BoardRequest) : BoardEffect
    data class LoadCallingPoints(val guid: String, val runDate: String) : BoardEffect
}

fun reduce(state: BoardSessionState, event: BoardEvent): BoardStep
data class BoardStep(val state: BoardSessionState, val effects: List<BoardEffect>)
```

`CallingPointsLoaded` and `LoadCallingPoints` exist from this version so U7 can fill expand-row without renaming C7. U5 never emits `LoadCallingPoints`.

Slots named in C7 stay empty: freshness policy, disruption, cache, paging, pins, youAreHere. U5's freshness slot is only the loading copy AC1.4.2 needs.

### C10. Screen state

```kotlin
sealed interface StationBoardUiState {
    data object NotFound : StationBoardUiState
    data object Loading : StationBoardUiState
    data class Message(
        val header: HeaderState,
        val kind: MessageKind,           // FirstLoadError, NotReady, NoData, NoMoreToday
        val otherModeHasUpcoming: Boolean,
        val hideModeChipsFreshness: Boolean,
    ) : StationBoardUiState
    data class Content(
        val header: HeaderState,
        val rows: List<BoardRowUi>,
        val pane: BoardPane,             // Loading (placeholders) or Rows
        val freshnessSlot: String?,
        val stationInfo: StationInfoState?,
    ) : StationBoardUiState
}

data class HeaderState(
    val name: String,
    val crs: String,
    val distanceMetres: Int?,            // null omits distance
    val youAreHere: Boolean,             // slot; false in U5
    val pinSlot: Boolean,                // slot
    val freshnessSlot: String?,
)

data class BoardRowUi(
    val key: String,
    val spokenPhrase: String,
    val scheduledLabel: String,          // HH:MM
    val expectedLabel: String?,          // HH:MM or null
    val delayLabel: String?,             // "+N" when Delayed
    val placeName: String,               // destination or origin; CRS if unknown
    val platformDisplay: String,         // "—" when unknown
    val operatorName: String,
    val statusWord: String,              // On time, Delayed, Scheduled, Cancelled
    val status: RowStatus,
    val isCancelled: Boolean,
)

@Composable
fun StationBoardScreen(state: StationBoardUiState, onEvent: (BoardEvent) -> Unit)
```

`Content` gains later fields for freshness, disruption, chips and the strip. Existing fields are not renamed.

### C11. Navigation (U5 half)

| Item | Value |
|---|---|
| Station route | `station/{crs}` |
| Route builder | one function; Nearby, Search, Home and Explore station taps all call it |
| CRS | trimmed, upper case |
| `pending_calling_at_crs` | reserved; U7 writes it |
| `board_reset_on_return` | reserved; U7 sets it before Track train |

## Workflow W1: open a Station

1. Entry from Nearby, Search, Home or an Explore station tap calls the one route builder (AC1.1.1, FR1.1, FR4.4).
2. Normalise the code. `bhm` becomes `BHM` (AC1.1.6).
3. Look the Station up in the catalogue. A miss shows "Station not found", sends no board request, and does not crash (AC1.1.6).
4. Otherwise reduce `Opened`. The session starts Departures, filter All, strip collapsed, Loading (shared rule 4).
5. Emit `LoadBoard` with the default request and a new `requestId`.
6. Show placeholder rows. Header, back, overflow and refresh stay usable. No empty message (AC1.4.1, AC1.4.2).
7. Freshness slot reads "Loading". After 5 seconds of first load it reads "Still loading…" (AC1.4.2).
8. Resolve distance off the first-board path so a missing fix never delays rows (AC1.1.2).
9. In debug builds, record `tap_to_first_board` when the first content or message pane appears (U4 recorder).

## Workflow W2: first answer

Pure reduce of `BoardLoaded`, then the view model may emit one other-mode load.

1. Ignore a `requestId` that is not the in-flight id.
2. `nowKey` comes from `ServiceDayClock` at the event's `now`. Cutover and service date come from the answer (U4).
3. Project with `BoardProjector.project(answer, mode, nowKey)`.
4. Choose the pane with the precedence in the state table. A message never shows while Loading (AC1.4.1).
5. Success with upcoming rows: pane Rows. List `upcomingRows` in the order U4 returned. Cancelled upcoming rows stay (AC1.2.6, AC1.4.5).
6. Success with no upcoming rows: apply the empty-train and other-mode rules in Assumptions. Then NoData or NoMoreToday.
7. `Missing`, `Deleted`, `Locked`, `OlderSchema` and no good board: NotReady (AC1.4.6).
8. Any other failure and no good board: FirstLoadError (AC1.4.3). A failure never shows NoData (AC1.4.4).
9. `ceilingCut` on a default request is accepted: the server already applied the 200-row ceiling. U7's planner owns paging.

## Workflow W3: manual refresh

1. Refresh is ignored while a board request is in flight (contract: no second refresh).
2. Otherwise emit `LoadBoard` with a new id. Rows already on screen stay (Refreshing, not Loading placeholders).
3. Success replaces the projection. Failure keeps the last good board (FR3.3). No automatic retry (C6 timeouts).
4. The 15-second poll is U6. U5's refresh control is the only reload.

## Workflow W4: draw one row

U5 maps `BoardRowModel` plus the catalogue into `BoardRowUi`. It does not re-order or re-classify.

1. Line one: scheduled `HH:MM`; expected `HH:MM` when `expectedHhmm` is present; `+N` when status is Delayed; place name; platform display (AC1.2.1 to AC1.2.3, FR1.4, FR1.5).
2. No forecast: expected omitted, status word "Scheduled", never "On time" (AC1.2.2, D2).
3. Equal times: both times present, status "On time" (AC1.2.2).
4. Line two: operator, then status word. Calling hint is omitted in U5 (US3.8 is U7).
5. Place name: trimmed catalogue name, else the CRS; never blank (AC1.2.8, FR9.1).
6. Cancelled or Deactivated: magenta 3 px strip, struck-through place, status "Cancelled", `isCancelled` (AC1.2.6).
7. Colours: On time cyan, Delayed amber, Cancelled magenta, Scheduled muted. Each has a word (AC1.2.5, FR1.7).
8. Row key is U4's key (AC1.2.9).
9. Spoken phrase from `RowPhraseBuilder` (W5). The row is one TalkBack stop.

U5 rows are not expandable. Expand, Track train and the calling hint land in U7.

## Workflow W5: spoken phrase

`RowPhraseBuilder.phrase(row, placeName)` returns exactly one string (AC1.3.1).

| Case | Phrase |
|---|---|
| On time, Departures | `18:42 to Birmingham New Street, platform 4, on time` |
| One minute late | `…, one minute late` |
| Two or more minutes late | `…, two minutes late` (and so on) |
| No platform | `…, platform not known, …` |
| Cancelled | `18:42 to Birmingham New Street, cancelled` |
| Arrivals on time | `18:42 from Wolverhampton, platform 2, on time` |
| No forecast | `…, platform 4, scheduled` |

The phrase never contains "—", `null` or `NaN`. One minute uses "minute"; any other count uses "minutes" (AC1.3.2, AC1.3.3). Every status maps to a non-empty fragment (AC1.3.4).

U5 names back, overflow ("More options") and refresh ("Refresh board"). AC1.3.5 also fixes the names for the mode control, a chip, the pin star and an expandable row; those controls stay slots in U5 (D18), and `frontend-components.md` records the names later Units must keep. The 15-second announcement is U6 (AC1.3.6).

## Workflow W6: Station info and map

1. Overflow opens a menu whose only item is "Station info" (`interaction-spec.md`).
2. The sheet lists code, operator, address, accessibility and "Open station map" when `stationMapUrl` is present.
3. The first view has no address, accessibility or map-link field (AC1.1.3).
4. "Open station map" starts the existing map URL. Dismiss by swipe or back. Focus returns to overflow.
5. String resources and board models contain none of `ticket`, `fare`, `advert`, `railcard`, `upgrade` (AC1.1.4, FR1.9).

## Workflow W7: empty-state actions

| Pane | Copy | Action |
|---|---|---|
| FirstLoadError | "Couldn't load the board. Check your connection." | Try again |
| NotReady | "Timetable is being updated. Try again in a moment." | Try again |
| NoData | "The timetable covers West Midlands Trains only." | Search stations |
| NoMoreToday | "No more departures today" or "No more arrivals today" | Show the other mode when that mode still has upcoming trains |

NoData hides the mode, chip and freshness slots (AC1.4.4). Search stations navigates to the existing Search route. Try again is W3 without keeping rows, because there is no good board.

"Show the other mode" reduces `ModeChanged` and loads that mode. U7 later draws the mode switch; U5 still needs this action for AC1.4.5.

## Screen state machine

```mermaid
stateDiagram-v2
    [*] --> Lookup
    Lookup --> NotFound: catalogue miss
    Lookup --> Loading: Station found
    Loading --> Rows: upcoming rows
    Loading --> NoData: both modes empty
    Loading --> NoMoreToday: data, no upcoming in this mode
    Loading --> FirstLoadError: failed, no good board
    Loading --> NotReady: 503 reason, no good board
    Rows --> Refreshing: manual refresh
    Refreshing --> Rows: success or failure with last good board
    NoMoreToday --> Loading: other mode or Try again
    FirstLoadError --> Loading: Try again
    NotReady --> Loading: Try again
    NoData --> [*]: Search stations or back
    NotFound --> [*]: back
```

Text fallback: a catalogue miss ends at Station not found. A found Station loads, then shows rows, no data, no more today, first-load error, or not ready. Manual refresh from rows keeps the last good board on failure. Try again reloads. Search stations and back leave the board.

## Pane precedence

Exactly one pane shows (AC1.4.1):

| Order | Pane | When |
|---|---|---|
| 1 | Loading | First load running, no good board. Placeholders. |
| 2 | FirstLoadError | First load failed, no good board, not a 503 reason. |
| 3 | NotReady | 503 `missing`, `deleted`, `locked` or `older-schema`, no good board. |
| 4 | Rows | Upcoming rows present, including cancelled upcoming rows. |
| 5 | NoData | Successful empty Station after the other-mode check. |
| 6 | NoMoreToday | Station has data, no upcoming rows in this mode, no filter. |

A row at exactly now is upcoming. NoMatch is U7.

## Failure and empty table

| Situation | Pane | Notes |
|---|---|---|
| Catalogue miss | NotFound | No request |
| First load in flight | Loading | Header usable; "Still loading…" after 5 s |
| Network, timeout, 500, decode, sign-in, 400, no good board | FirstLoadError | Try again |
| 503 reasons, no good board | NotReady | Try again |
| Both modes empty, no paging flags | NoData | Search stations; hide mode, chips, freshness |
| Rows exist, none upcoming | NoMoreToday | Mention the other mode when that ask has upcoming trains |
| Refresh fail with a good board | Rows | Last good board stays |
| Nearby or Search, Station with no board data | lists unchanged | Characterisation (AC1.4.7) |
| Search with no network | catalogue list | Characterisation (AC1.4.8) |

## How later Units extend this

| Slot | U5 leaves | Later Unit fills |
|---|---|---|
| freshness | loading copy in the header slot | U6 pill, 15 s poll, Stale / Live announcement |
| disruption | `disruptionSlot` false | U6 chip |
| cache | no saved copy | U6 `BoardCache` |
| paging | default request, all upcoming rows | U7 planner, Show more, Earlier strip |
| pins | `pinSlot` false | U7 star and `Toward ★` |
| youAreHere | distance only | U8 subtitle |
| mode switch and chips | state holds Departures / All; empty-state action may change mode | U7 composables |

A reviewer may note that some catalogue edges point forward. The Unit plan accepts that: U5 creates the slots, later Units fill them (`unit-of-work.md`).

## Derived views

### Screen structure

```mermaid
erDiagram
    APP_NAVIGATION ||--|| STATION_BOARD_SCREEN : hosts
    STATION_BOARD_SCREEN ||--|| STATION_BOARD_VIEW_MODEL : observes
    STATION_BOARD_VIEW_MODEL ||--|| BOARD_SESSION : reduces
    STATION_BOARD_VIEW_MODEL ||--|| BOARD_REPOSITORY : "default request"
    STATION_BOARD_VIEW_MODEL ||--|| BOARD_PROJECTOR : projects
    STATION_BOARD_VIEW_MODEL ||--|| STATION_CATALOGUE : "name and info"
    BOARD_SESSION ||--o| BOARD_PROJECTION : holds
    BOARD_PROJECTION ||--o{ BOARD_ROW_MODEL : lists
    BOARD_ROW_MODEL ||--|| BOARD_ROW_UI : "mapped for display"
    BOARD_ROW_UI ||--|| ROW_PHRASE_BUILDER : "one phrase"
    STATION_BOARD_SCREEN ||--|| BOARD_DESIGN_SYSTEM : "rows and panes"
```

Text fallback: navigation hosts the board screen. The view model looks up the Station, asks the repository, projects with U4, and reduces through BoardSession. Each projected row becomes a display row with one spoken phrase. The design system draws the rows and message panes.

### Rules summary

UI Unit: rules live as numbered workflows and the assumption table in this file, and as component rules in `frontend-components.md`. There is no `rules.md`.

| Group | Where | Subject |
|---|---|---|
| Open, not found, CRS | W1 | route, catalogue, normalisation |
| Load, pane, other mode | W2, precedence table | US1.4 |
| Refresh | W3 | manual only |
| Row layout and colour | W4 | US1.2 display |
| Phrase | W5 | US1.3 |
| Station info | W6 | US1.1 |
| Empty actions | W7 | US1.4 |

## How the design is tested

Android verification is a unit test on the session, the phrase builder, the row mapping, the route builder and the pane precedence (`stories.md` test conventions). Layout pixels, TalkBack merge and the emulator row count (AC1.1.5) stay residual or U9. Nearby and Search characterisation (AC1.4.7, AC1.4.8) pin that those lists are unchanged. Test-after, Standard strategy, no line-coverage gate (`requirements.md` NFR6, team testing posture). Code Generation writes the tests after each layer. The Construction Verification Command stays the recorded server, web and Android unit command.
