# Frontend components: U5 `u5-board-first-page` (Release 0.5 "Stations & boards")

The Compose pieces for the board-first Station page. Behaviour order is in `functional-spec.md`. Inputs: `unit-of-work.md`, `stories.md`, `requirements.md`, `components.md`, `contract-summary.md`, `mockups.md`, `interaction-spec.md`.

## Glossary

| Term | Meaning |
|---|---|
| LED-style row | A two-line line on the dark canvas, not a card (FR1.10, D13). |
| Slot | An empty place in the section order that U6, U7 or U8 fills. |
| Touch target | At least 48 dp (`minimumInteractiveComponentSize`). |
| Canvas | `NeonBackground` `#0B0F1A`. |

## Hierarchy

```
StationBoardRoute
  StationBoardScreen(state, onEvent)
    Header
      back, station name, overflow, refresh
      subtitle: CRS [, distance]
      freshness slot (loading copy)
    Mode slot          (empty in U5)
    Chips slot         (empty in U5)
    Disruption slot    (empty in U5)
    Strip slot         (empty in U5)
    Body
      Loading placeholders
      or BoardRow list
      or MessagePane
    StationInfoSheet   (when overflow item chosen)
    NotFound           (catalogue miss; no board body)
```

Section order in the model is Header, ModeControl, Chips, Freshness, DisruptionChip (when present), Rows (AC1.1.2). Freshness is a model slot and sits in the header row (ADR-015, mockup Q4). Mode, chips, disruption and the strip stay empty until their Units.

## `StationBoardScreen`

Stateless. Takes `StationBoardUiState` and reports `BoardEvent` (C10). A UI test can drive it with a fake state (U9).

| State | Body | Header |
|---|---|---|
| NotFound | "Station not found" | back only |
| Loading / Content Loading | placeholder rows | name, CRS, refresh, overflow; freshness "Loading" or "Still loading…" |
| Content Rows | `BoardRow` list of upcoming rows | full header |
| Message | `MessagePane` | NoData hides freshness and later mode/chips |

The screen does not navigate. It emits back, refresh, overflow, Try again, Search stations, Show other mode, Open station map.

## Header

| Field | Rule |
|---|---|
| Back | 48 dp. Leaves the Station. |
| Name | Trimmed catalogue name. One line, ellipsis; wraps at large font scale. |
| CRS | Always shown. |
| Distance | Whole metres when a fix exists. Omitted when there is no good fix. Never "0 m" (AC1.1.2). |
| You're here | Slot. U5 never sets it. |
| Pin star | Slot. U5 draws no star (D18). |
| Overflow | Accessible name "More options". Only item: "Station info". |
| Refresh | Accessible name "Refresh board". Ignored while a request is in flight. |
| Freshness slot | "Loading", then "Still loading…" after 5 s. Hidden on NoData and when nothing loaded after a first-load error (`interaction-spec.md`). |

Subtitle is `CRS` or `CRS · {n} m`. It does not wrap; it ellipsises.

## `BoardRow`

Two lines, 3 px status strip on the left (FR1.3, AC1.1.8). Not a card. Not tappable in U5.

| Line | Contents |
|---|---|
| One | scheduled `HH:MM`; expected `HH:MM` when present; `+N` when Delayed; place name; platform box |
| Two | operator; status word |

| Status | Strip and word colour | Line-one delay | Place |
|---|---|---|---|
| On time | cyan | none | normal |
| Delayed | amber | `+N` in amber | normal |
| Scheduled | muted | none | normal |
| Cancelled or Deactivated | magenta | none | struck through |

Platform box shows the platform, or "—" when U4 left `platform` null (AC1.2.3). Times use a monospace face so columns line up (mockup Q2). Destination wraps to two lines at 1.5 times font scale; operator is cut with an ellipsis first; time, destination and status word stay visible (`interaction-spec.md`).

Calling hint is omitted. Chevron is omitted. Past/Earlier styling is U7.

List key is `BoardRowModel.key`.

## `RowPhraseBuilder`

Pure, `:domain`. One phrase, rules in `functional-spec.md` W5. The row exposes that phrase as its only semantics content (AC1.3.1). The dash is never spoken.

## Message panes

One pane, one action (`functional-spec.md` W7). Copy is exact.

| Pane | Action control |
|---|---|
| FirstLoadError | Try again |
| NotReady | Try again |
| NoData | Search stations |
| NoMoreToday | Show departures / Show arrivals, only when the other mode has upcoming trains |

Loading is placeholders, not a pane. A message never appears while a first load is running.

## Station info sheet

Modal bottom sheet. Fields from the catalogue `Station`: code, operator, address lines and postcode, accessibility lines already shown on today's Station page, "Open station map" when `stationMapUrl` is set. Missing text shows "—". Dismiss by swipe or back.

## Tokens and density

Keep the existing neon theme (FR1.10). Add:

| Token | Value | Use |
|---|---|---|
| `NeonOutlineStrong` | outline that reaches 3:1 on the canvas | later chips; U5 may define it now |
| `NeonRow` | row metrics: 3 px strip, two-line padding, LED spacing | every `BoardRow` |
| `NeonAmber` | already `#FFB020` | Delayed |
| `NeonCyan` | already `#00F0FF` | On time |
| `NeonMagenta` | already `#FF2BD6` | Cancelled |
| `NeonMuted` | already `#8AA4C8` | Scheduled, secondary text |

A unit test checks cyan, amber, magenta and `NeonOnBackground` against the canvas at 4.5:1 (AC1.1.8). Amber is not magenta.

At least 3 full rows on the emulator default phone is the density bar (D9, AC1.1.5, NFR9). The count is noted with the later NFR1 record. U5's layout leaves room for that by keeping the first view to header plus rows.

No ticket, fare, advert, railcard or upgrade chrome (AC1.1.4).

## Interaction flows

| User action | Event | Result |
|---|---|---|
| Open Station | `Opened` | W1 |
| Tap refresh | `RefreshRequested` | W3 |
| 5 s of first load | `Tick` | freshness slot "Still loading…" |
| Try again | `RefreshRequested` | reload |
| Search stations | navigation to Search | leave board |
| Show other mode | `ModeChanged` | load that mode |
| Overflow, Station info | sheet open | W6 |
| Open station map | existing URL intent | leave to maps |
| Back | pop | leave board |

No form. CRS validation is the catalogue lookup and the three-letter code.

## API integration

| Call | When |
|---|---|
| Catalogue `getByCrs` | every open |
| `BoardRepository.board(BoardRequest(crs, Departures))` | open, refresh, Try again |
| `BoardRepository.board(BoardRequest(crs, Arrivals))` | only when deciding NoMoreToday / other-mode mention |
| Calling points | not in U5 |
| Location / nearby | distance only, off the first-board path |

Home, the worker and Explore keep the legacy board call.

## Accessibility names (AC1.3.5)

U5 owns the name-and-state contract. Controls U5 draws are named now. Mode, chip, pin and expand are slots: U5 draws none of them (D18), and the names below are the ones later Units must keep when they fill those slots. Pin star and `Toward ★` names are asserted in US3.5 and US3.6.

| Control | Name and state | Drawn in |
|---|---|---|
| Back | system back | U5 |
| Overflow | More options | U5 |
| Refresh | Refresh board | U5 |
| Row | the one spoken phrase | U5 |
| Try again | Try again | U5 |
| Search stations | Search stations | U5 |
| Mode | "Departures, selected" or "Arrivals, selected" | slot; U7 draws |
| Chip | "Next 60 minutes"; one selected at a time | slot; U7 draws |
| Pin star | "Pin <station>" or "Unpin <station>" with state | slot; U7 draws; asserted in US3.5 |
| Expandable row | "collapsed" or "expanded" | slot; U7 draws |

## Out of this Unit

Saved copy, 15-second poll, Live / Cached / Stale pill, disruption chip, mode switch drawing, chips, Show more, Earlier strip, pin star, expand row, calling hint, Track train, You're here, Nearby peek, Robolectric UI tests.
