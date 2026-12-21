# Frontend components: U7 `u7-modes-filters-depth` (Release 0.5 "Stations & boards")

The Compose pieces U7 adds to the Station board: `ModeSwitch`, `ChipRow`, `EarlierStrip`, the pin star, expanded calling points and the calling hint. Behaviour order is in `functional-spec.md`. Inputs: `unit-of-work.md`, `stories.md`, `requirements.md`, `components.md`, `contract-summary.md`, `interaction-spec.md`. U5 and U6 hierarchy, tokens, pill and chip stay in those Units' `frontend-components.md`.

## Glossary

| Term | Meaning |
|---|---|
| Mode switch | Departures / Arrivals segmented control. |
| Chip | One filter: `All`, `Toward ★`, `Next 60 min`, `Calling at…`. |
| Dimmed | Dashed outline and muted text, still 4.5:1, never opacity (interaction-spec). |
| Strip | Collapsed Earlier control and the past-row list. |
| Now divider | Label between strip rows and upcoming rows. |
| Chevron | Expand mark on a row that has a service identity. |

## Hierarchy

```
StationBoardRoute
  StationBoardScreen(state, onEvent)
    Header
      back, station name, pin star, overflow, refresh
      subtitle: CRS [, distance]
      FreshnessPill
    ModeSwitch
    ChipRow
    DisruptionChip     (when present and not dismissed)
    EarlierStrip       (when the strip slot is filled)
    Body
      Loading placeholders
      or BoardRow list, with Show more and optional expansion
      or MessagePane
    StationInfoSheet
    NotFound
CallingAtPicker        (separate route; returns pending_calling_at_crs)
```

Section order stays Header, ModeControl, Chips, Freshness, DisruptionChip, Rows (AC1.1.2). The pill stays in the header row (ADR-015). The strip sits above the upcoming rows when filled. NoData still hides mode, chips and freshness (AC1.4.4).

## `StationBoardScreen`

Stateless. Takes `StationBoardUiState` and reports `BoardEvent` (C10). The screen does not navigate, except that the route host reads picker results and the Track train flag.

| State | Body | Mode and chips | Strip | Pin |
|---|---|---|---|---|
| NotFound | "Station not found" | none | none | none |
| Loading, no copy | placeholder rows | drawn | collapsed | drawn |
| Content | rows, Show more when offered | drawn | when the slot is filled | drawn |
| Message FirstLoadError or NotReady, no board | `MessagePane` | drawn | none | drawn |
| Message NoData | `MessagePane` | hidden | none | drawn |
| Message NoMoreToday with a good answer | `MessagePane` | drawn | filled when earlier rows exist | drawn |
| Message FilterEmpty | per-filter copy and action | drawn | drawn | drawn |

A filter, Show more, strip or unfilled mode request shows placeholder rows in the body (AC3.2.4).

## `ModeSwitch`

| State | Visible text | Style | Accessible name |
|---|---|---|---|
| Departures selected | Departures | cyan text, underline, tinted background | `Departures, selected` |
| Arrivals selected | Arrivals | same | `Arrivals, selected` |
| unselected | the other label | muted text, outline at 3:1 | the mode name |

A tap on the other mode emits `ModeChanged`. A tap on the selected mode does nothing. Height at least 48 dp.

## `ChipRow`

The row scrolls sideways. The active chip scrolls into view. Chips are at least 48 dp tall.

| Chip | Active label | Dimmed | Unavailable |
|---|---|---|---|
| All | `All` | never | never |
| Toward ★ | `Toward ★` | Arrivals: dashed, "Departures only" | no other pin: dashed, still tappable |
| Next 60 min | `Next 60 min` | never | never |
| Calling at… | idle: `Calling at…`; active: `Calling at <Station> ✕` | Arrivals: dashed, "Departures only" | never |

| State | Style |
|---|---|
| selected | cyan text, underline, tinted background |
| unselected | muted text, outline at 3:1 |
| dimmed | `NeonOutlineStrong` dashed, `NeonMuted` text, "Departures only" |
| unavailable | same dashed outline as dimmed |

A long Calling at name is cut with an ellipsis before the ✕. The full name is in the accessible name. Tapping the active chip is a no-op (AC3.2.1). Tapping `Calling at…` opens the picker. The ✕ clears the filter.

Accessible names: `Next 60 minutes`; `Toward favourites, unavailable: pin a station first` when unavailable (AC1.3.5, AC3.6.1).

## `EarlierStrip`

| State | Visible text |
|---|---|
| collapsed, All or Calling at | `Earlier · N trains` (`Earlier arrivals · N trains` in Arrivals) and Show |
| collapsed, Toward ★ | `Earlier` (`Earlier arrivals`) and Show, no count |
| expanded | dimmed past rows, cancelled listed as Cancelled; `Show earlier` at the bottom |
| empty hour | `Show earlier` stays |
| at cutover | `Start of today's timetable` replaces the control |

Past rows use muted booked and expected times. Destination stays normal. The status word keeps its colour. Colours are never reduced by opacity. A "Now" divider sits between strip rows and upcoming rows (AC3.4.3).

## Pin star

Sits in header row 1, between the name and overflow.

| State | Glyph | Accessible name | Message |
|---|---|---|---|
| not pinned | outline | `Pin <station>` | after tap: `Pinned <station>` |
| pinned | filled | `Unpin <station>` | after tap: `Removed <station> from pins` |

Touch target at least 48 dp. The tap updates the store once (AC3.5.1).

## `BoardRow` additions

U5 two-line layout stays. U7 adds:

| Item | Rule |
|---|---|
| Calling hint | Line two, after the operator, "via A, B", at most 3 stops. Omitted when empty. Cut first when space runs out; then the operator. Status and chevron never cut. |
| Chevron | Shown only when the row has a service identity. Accessible state `collapsed` or `expanded`. |
| Cancelled | No chevron. Does not expand. |
| Past strip row | Muted times. Still one merged element. |
| Expanded | Calling points under the row. Several rows may be open. |

Arrivals line one: arrival time, expected time with delay, "from \<origin\>", platform (AC3.1.2).

## Calling points

| State | Copy | Action |
|---|---|---|
| loading | `Loading stops…` | none; a second tap makes no second request |
| loaded | stops with booked and expected times | Track train; Alert disabled |
| failed | `Couldn't load stops` | Try again |

Loaded marks: this Station cyan; passed stops `NeonMuted`; the Calling at Station marked when that filter is active (AC3.7.1).

| Button | Rule |
|---|---|
| Track train | Opens `explore/route/train/{serviceGuid}`. Disabled when the row has no identity. |
| Alert | Disabled. Label `Coming soon`. Does nothing. |

## Show more and ceiling

| Control | When |
|---|---|
| Show more | `All`, `Toward ★` or `Calling at…`, more upcoming rows exist, no ceiling cut |
| hidden | last page, `Next 60 min`, or ceiling cut |
| ceiling note | `Showing the first rows` |

Show more is at least 48 dp.

## Filter-empty panes

| Filter | Copy | Action |
|---|---|---|
| Next 60 min | `No trains in the next 60 minutes.` | Show all |
| Toward ★ | `No trains toward your pinned stations.` | Show all |
| Calling at X | `No trains from here stop at <X>. Only trains that stop there are shown.` | Clear filter |

These replace "No more today" while a filter is active (AC3.2.5).

## Notes

| Note | When |
|---|---|
| `Showing trains toward your 5 latest pins` | more than 5 favourites remain after excluding this Station |
| `1 pinned station couldn't be checked` | one Toward ★ request failed; use the count when more than one failed |
| `Pin a station with the star to use this` | Toward ★ tapped while unavailable |

## Calling at picker

A Station search opened from the board. A pick writes `pending_calling_at_crs` and pops. Back leaves the previous filter. Picking this Station is refused. The existing Search entries keep today's navigation (AC3.3.4).

## Interaction flows

| User or clock action | Event | Result |
|---|---|---|
| Open Station | `Opened` then cache | W1 first page |
| Tap other mode | `ModeChanged` | W2 |
| Tap chip | `FilterChanged` or open picker | W3, W4, W7 |
| Picker returns | `CallingAtPicked` | W4 |
| Tap Calling at ✕ | `CallingAtCleared` | W4 |
| Show more | `ShowMore` | W3 |
| Strip Show / Hide | `StripToggled` | W5 |
| Show earlier | `ShowEarlier` | W5 |
| Pin star | `PinToggled` | W6 |
| Tap row | `RowToggled` | W8 |
| Track train | navigate explore | W8, reset on return |
| 15 s timer or refresh | `RefreshRequested` | W10 |
| Try again on stops | `CallingPointsRetry` | W8 |

No form.

## API integration

| Call | When |
|---|---|
| `BoardCache.read` | every open, before the live request |
| Planner upcoming plan | open, chip, mode fill, Show more, poll, refresh |
| Planner strip plan | strip open, Show earlier, poll while open |
| `BoardRepository.callingPoints` | first expand or Try again on that row |
| `BoardCache.write` | successful live default-view answer at any Show more depth |
| `FavouritesStore.toggle` | pin star |
| Search catalogue | Calling at picker |

Each `/board` request carries at most one `toCrs`. Home, the worker and Explore stay on the legacy path.

## Accessibility names

| Control | Name and state |
|---|---|
| Mode | `Departures, selected` / `Arrivals, selected` |
| Next 60 min | `Next 60 minutes` |
| Toward ★ unavailable | `Toward favourites, unavailable: pin a station first` |
| Calling at active | `Calling at <station>` |
| Calling at close | `Clear filter` |
| Pin | `Pin <station>` / `Unpin <station>` |
| Row | U5 phrase, plus `collapsed` or `expanded` when a chevron is shown |
| Strip | `Earlier` or `Earlier arrivals`, collapsed or expanded |
| Show more | `Show more` |
| Show earlier | `Show earlier` |
| Track train | `Track train` |
| Alert | `Coming soon` |

U5 and U6 names stay.

## Out of this Unit

You're here, Nearby peek, Robolectric UI tests, changing Home / worker / Explore, changing `DeriveBoardDisruption`, AWS deploy, and changing `docs/kdd/`. U9 asserts names, 48 dp targets and merged rows.
