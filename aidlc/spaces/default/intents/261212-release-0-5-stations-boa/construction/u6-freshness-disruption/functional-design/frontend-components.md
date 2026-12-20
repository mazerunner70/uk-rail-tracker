# Frontend components: U6 `u6-freshness-disruption` (Release 0.5 "Stations & boards")

The Compose pieces U6 adds to the Station board: `FreshnessPill` and `DisruptionChip`. Behaviour order is in `functional-spec.md`. Inputs: `unit-of-work.md`, `stories.md`, `requirements.md`, `components.md`, `contract-summary.md`, `interaction-spec.md`. U5 hierarchy and tokens stay in `construction/u5-board-first-page/functional-design/frontend-components.md`.

## Glossary

| Term | Meaning |
|---|---|
| Pill | Header freshness control. Always shows the state word and a short age. |
| Chip | One-line disruption banner with a close mark. |
| Short age | `12 s`, `3 min`, `2 h`. Spoken form keeps "ago". |

## Hierarchy

```
StationBoardRoute
  StationBoardScreen(state, onEvent)
    Header
      back, station name, overflow, refresh
      subtitle: CRS [, distance]
      FreshnessPill          (U6; replaces U5 loading copy once a board exists)
    Mode slot          (empty until U7)
    Chips slot         (empty until U7)
    DisruptionChip     (when present and not dismissed)
    Strip slot         (empty until U7)
    Body
      Loading placeholders
      or BoardRow list
      or MessagePane
    StationInfoSheet
    NotFound
```

The pill sits in the header row (ADR-015). The chip sits under the header, above the rows. Section order stays Header, ModeControl, Chips, Freshness, DisruptionChip, Rows (AC1.1.2). Mode, chips and the strip stay empty.

## `StationBoardScreen`

Stateless. Takes `StationBoardUiState` and reports `BoardEvent` (C10).

| State | Body | Pill | Chip |
|---|---|---|---|
| NotFound | "Station not found" | none | none |
| Loading, no copy | placeholder rows | "Loading", then "Still loading…" | none |
| Content Cached / Live / Stale | rows | `FreshnessPill` | when `chip` is set |
| Message FirstLoadError or NotReady, no board | `MessagePane` | none | none |
| Message NoData | `MessagePane` | none; refresh hidden | none |
| Message NoMoreToday with a good answer | `MessagePane` | pill stays | when present |

The screen does not navigate. U6 adds chip dismiss to the events U5 already emits.

## `FreshnessPill`

| State | Visible text | Colour | Accessible name |
|---|---|---|---|
| Live | `Live · 12 s` | `NeonGreen` | `Live, updated 12 seconds ago` |
| Cached | `Cached · 2 h` | `NeonMuted` | `Cached, updated 2 hours ago` |
| Stale | `Stale · 3 min` | `NeonAmber` | `Stale, updated 3 minutes ago` |
| Loading, no copy | `Loading` or `Still loading…` | `NeonMuted` | same text |
| Nothing loaded | omitted | n/a | n/a |
| NoData | omitted | n/a | n/a |

The state word is always shown; colour is never the only cue. The subtitle ellipsises so the pill always fits (`interaction-spec.md`). Age units follow W4. A change to Stale or back to Live is announced once. A poll does not move TalkBack focus (AC1.3.6).

`NeonGreen` is added for Live. Cached uses existing `NeonMuted`. Stale uses existing `NeonAmber`. Contrast against the canvas is checked at 4.5:1 with the other board colours.

## `DisruptionChip`

One line: `Disruption affecting <station>`. Close mark at the end. Shown only when `BoardDisruptionRule` is amber or red and the Station is not in the process dismissal set (AC2.3.1, AC2.3.2).

| Item | Rule |
|---|---|
| Copy | Exact: `Disruption affecting <catalogue name or CRS>` |
| Close | Accessible name `Dismiss disruption`. Touch target at least 48 dp. |
| Absent | No chip section. No reserved empty row. |
| Late appear | First visible row keeps its place (AC2.3.3). |
| Dismiss | Hides for this Station until the process ends. |

## Header

U5 header fields stay. Refresh still has accessible name "Refresh board". A tap starts one refresh and restarts the 15-second timer (AC2.1.7). Refresh is ignored while a request is in flight.

## Interaction flows

| User or clock action | Event | Result |
|---|---|---|
| Open Station | `Opened` then `ReadCache` | W1 |
| Saved copy found | `CacheHit` | Cached board, then live load |
| No usable copy | `CacheMiss` | Loading, live load |
| 15 s timer | `RefreshRequested` | W3 poll |
| Tap refresh | `RefreshRequested` | one refresh, timer restart |
| Age or minute boundary | `Tick` | pill age; re-project rows |
| Leave screen | `ScreenStopped` | stop poll |
| Return after > 15 s | `ScreenStarted` | one refresh |
| Close chip | `ChipDismissed` | hide for this Station |
| Try again | `RefreshRequested` | reload |

No form.

## API integration

| Call | When |
|---|---|
| `BoardCache.read` | every open, before the live request |
| `BoardRepository.board(default Departures)` | open, poll, refresh, Try again |
| `BoardRepository.board(Arrivals)` | U5 other-mode check only; never written to the cache |
| `BoardCache.write` | successful live default-view answer |
| `BoardCache.touch` | successful open of a saved copy |
| Calling points, peek, favourites | not in U6 |

Home, the worker and Explore stay on the legacy path.

## Accessibility names

| Control | Name and state |
|---|---|
| Refresh | Refresh board |
| Pill | state and spoken age, for example `Live, updated 12 seconds ago` |
| Chip close | Dismiss disruption |
| Chip text | `Disruption affecting <station>` |

U5 names stay. Mode, chip row, pin and expand stay slots for U7.

## Out of this Unit

Mode switch, filter chips, Show more, Earlier strip, pin star, expand row, calling hint, Track train, You're here, Nearby peek, Robolectric UI tests. The NFR1 timing record is named here and taken in U6 NFR work (AC2.2.7).
