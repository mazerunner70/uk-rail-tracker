# Release 0.5 Interaction Spec: Station board

How each part of the board behaves. Values (numbers, wording) come from the approved stories; the story is named so it can be traced. Platform: Android, phone, portrait. Components are Compose composables; names are working names for Domain Design to confirm.

## Glossary

| Term | Meaning |
|---|---|
| Poll | The 15-second automatic refresh (US2.1) |
| Pin | A station saved with the header star |
| Window | The `Next 60 min` time range (US3.2) |
| Service identity | The id that lets a row open its calling points |

## Interaction patterns

| Pattern | Behaviour | Story |
|---|---|---|
| Open a station | Opens on Departures, `All`, Earlier strip collapsed, scrolled to top. A saved copy shows at once (pill "Cached"), then the live board replaces it | US2.2, shared rule 4 |
| Auto refresh | About every 15 s while the screen is visible; stops 120 s after it is hidden. Never moves the row the user is touching; expanded rows, chip, mode and strip pages are kept | US2.1, shared rule 3 |
| Manual refresh | Refresh button starts one refresh and restarts the timer | AC2.1.7 |
| Switch mode | Instant if the rows are already loaded; otherwise one request with the old rows shown meanwhile. `Toward ★` and `Calling at` reset to `All` in Arrivals | US3.1 |
| Chip | One active at a time; tapping the active chip does nothing; kept through refresh, reset on leaving | US3.2 |
| Calling at | Opens the station picker; a pick shows "Calling at <Station> ✕"; ✕ clears; backing out keeps the old filter | US3.3 |
| Expand a row | Tap opens calling points under the row; tap again closes (no request); several can be open; cancelled rows do not expand | US3.7 |
| Earlier strip | Collapsed "Earlier · N trains"; Show opens 60 minutes at a time; "Show earlier" loads the hour before; stops at the 04:00 cutover with "Start of today's timetable" | US3.4 |
| Show more | Adds 10 rows; gone when no more | US3.2 |
| Pin | Star toggles at once; message "Pinned <station>" or "Removed <station> from pins" | US3.5 |
| Dismiss disruption | Hides the chip for this station until the app process ends | US2.3 |
| Station info | Overflow menu (its only item for this release), "Station info" opens a bottom sheet; "Open station map" opens the existing map link | US1.1 |

## Component specs

### BoardHeader

| Field | Value |
|---|---|
| Component | `BoardHeader` |
| Description | Station name, subtitle, pin star, overflow menu, freshness pill and refresh |
| Category | navigation |

| State | Description | Trigger |
|---|---|---|
| default | Name, `CRS`, distance if a good fix | board opens |
| closest | Subtitle adds "You're here" | closest station within 200.0 m, accuracy 100.0 m or better, fix under 2 minutes old (US4.1) |
| pinned | Star filled | station is in favourites |
| no fix | Subtitle `CRS` only, no "0 m" | no location permission or no fix |

| Item | Spec |
|---|---|
| Layout | Row 1: back, name (one line, ellipsis; wraps at large font scale), star, overflow. Row 2: subtitle, pill, refresh |
| Touch targets | Back, star, overflow, refresh each at least 48 dp (the mockup shows 42 to 44 px; the build uses `minimumInteractiveComponentSize`) |
| Accessible names | Star: "Pin <station>" or "Unpin <station>" with state; overflow: "More options"; refresh: "Refresh board" |

### FreshnessPill

| Field | Value |
|---|---|
| Component | `FreshnessPill` |
| Description | Says whether the board is Live, Cached or Stale and how old it is |
| Category | feedback |

| State | Pill text | Colour (word always shown) | Rule |
|---|---|---|---|
| Live | "Live · 12 s" | `NeonGreen` | refresh succeeded and age at most 90 s |
| Cached | "Cached · 2 h" | `NeonMuted` | saved copy, no live refresh completed yet |
| Stale | "Stale · 3 min" | `NeonAmber` | last refresh failed, or age over 90 s |
| Loading, no copy | "Loading", after 5 s "Still loading…" | `NeonMuted` | first load running (AC1.4.2: the freshness line carries the text) |
| Nothing loaded | no pill (the refresh button stays) | n/a | first load failed, so there is no age to show |
| No data | no pill and no refresh | n/a | the station has no timetable data (AC1.4.4) |

The pill shows the short age ("12 s", "3 min", "2 h"). The accessible name spells it out: "Live, updated 12 seconds ago". The subtitle never wraps; it is cut with an ellipsis (the "You're here" part last) so the pill always fits.

Age units follow AC2.1.8 (seconds, then minutes, then hours); the visible pill drops the word "ago" and the accessible name keeps it. A change to Stale or back to Live is announced once, and a poll does not move TalkBack focus (AC1.3.6).

### ModeSwitch and ChipRow

| Field | Value |
|---|---|
| Component | `ModeSwitch`, `ChipRow` |
| Description | Pinned block: Departures/Arrivals switch and filter chips |
| Category | input |

| State | Description | Trigger |
|---|---|---|
| selected | Cyan text, cyan underline bar, tinted background | active mode or chip |
| unselected | Muted text, outline strong enough to see (3:1) | default |
| dimmed | Dashed outline (`NeonOutlineStrong`) and `NeonMuted` text, still 4.5:1, plus a "Departures only" note. Never reduced by opacity | `Toward ★` or `Calling at` in Arrivals |
| unavailable | `Toward ★` with the same dashed outline; stays tappable and says "Pin a station with the star to use this" | no favourite other than this station |

Calling at chip: when active it reads "Calling at <Station> ✕", the row scrolls so the whole chip is visible, and a long station name is cut with an ellipsis before the ✕ (the full name is in the accessible name).

Accessible names: "Departures, selected"; "Next 60 minutes"; "Toward favourites, unavailable: pin a station first" (AC1.3.5, AC3.6.1). Chips are at least 48 dp tall in the build.

### BoardRow

| Field | Value |
|---|---|
| Component | `BoardRow` |
| Description | One train as a two-line LED-style row |
| Category | display |

| State | Description | Trigger |
|---|---|---|
| on time | Booked and expected time equal; word "On time", cyan | no delay |
| delayed | Expected time in amber with `+N`; word "Delayed", amber | at least 1 minute later |
| scheduled | Expected time "—"; word "Scheduled", muted | no forecast (never "On time") |
| cancelled | 5 dp magenta strip, struck-through destination, word "Cancelled", magenta; no chevron | cancelled or deactivated service |
| expanded | Calling points open below, chevron up | tap |
| past (in the Earlier strip) | Booked and expected time in `NeonMuted`; destination in normal text; status word keeps its colour. Colours are never reduced by opacity | time before now |

| Item | Spec |
|---|---|
| Line one | booked time, expected time (and `+N`), destination, platform box ("—" if none) |
| Line two | operator, optional calling hint ("via A, B", at most 3 stops, US3.8, Could Have, only when the board data carries it), status word, chevron. When space runs out: the hint is cut first, then the operator name; the status word and chevron are never cut |
| Order | scheduled time, then destination name, then platform (AC1.2.9) |
| Spoken phrase | one phrase per row, e.g. "18:42 to Birmingham New Street, platform 4, on time" (AC1.3.2) |
| Row key | stable across refreshes (AC1.2.9) |

### CallingPoints (expanded row)

| State | Description | Trigger |
|---|---|---|
| loading | "Loading stops…" in the open area | first expand |
| loaded | Stops with booked and expected times; this station marked cyan; stops already passed in `NeonMuted`; the `Calling at` station marked | response |
| failed | "Couldn't load stops" and Try again; board unchanged | error or 404 |

Buttons: `Track train` (opens the existing explore route) and `Alert` (disabled, label "Coming soon"). A second tap while loading makes no second request.

### EarlierStrip

| State | Description |
|---|---|
| collapsed | "Earlier · N trains" (Arrivals: "Earlier arrivals · N trains") and Show |
| expanded | Past trains dimmed, cancelled ones listed as Cancelled; "Show earlier" at the bottom |
| at cutover | "Start of today's timetable" replaces the control |

### DisruptionChip

One line "Disruption affecting <station>" with a close mark. Appears only when present. A chip that arrives late never moves the first visible row (AC2.3.3).

### StationInfoSheet

A modal bottom sheet from the overflow menu. Fields: code, operator, address, step-free category, ramp, toilets, wheelchairs, tactile paving, "Open station map". Dismiss by swipe down or back. Focus returns to the overflow button.

### Message panes (US1.4, US3.2)

Exactly one message at a time, in this precedence: Loading, FirstLoadError, NotReady, Rows, NoData, NoMoreToday. Each says what happened and offers one action.

| Message | Action |
|---|---|
| "Couldn't load the board. Check your connection." | Try again |
| "Timetable is being updated. Try again in a moment." | Try again |
| "The timetable covers West Midlands Trains only." | Search stations |
| "No more departures today" / "No more arrivals today" | Show the other mode (when it has trains) |
| "No trains in the next 60 minutes." | Show all |
| "No trains toward your pinned stations." | Show all |
| "No trains from here stop at <X>. Only trains that stop there are shown." | Clear filter |

### Nearby closest card

| State | Description | Trigger |
|---|---|---|
| default | Name, `CRS · distance` | closest station known |
| you're here | Green outlined "You're here" tag beside the name | closest within 200.0 m, good fix |
| with peek | One line under a divider: time, destination, platform, `+N` if late | one board request, 3 rows, returned a non-cancelled departure |
| peek omitted | No peek line | none upcoming, all cancelled, no data, or request failed |

The peek is requested once per closest station and not polled (D16). It never delays the list.

## Content rules

- No ticket, fare, advert, railcard or upgrade wording anywhere (AC1.1.4).
- Status is always a word as well as a colour.
- "—" is shown for a missing platform in the row but never read aloud (spoken: "platform not known").

## Responsive and orientation

Phone portrait only for this release (Q6). The layout is one column and fills the width; landscape and tablet stretch the same layout and are not designed or tested.

| Condition | Behaviour |
|---|---|
| Font scale up to 1.5 | Name and destination wrap to two lines; on line two the hint, then the operator name, are cut with an ellipsis; time, destination and status word always stay visible |
| Narrow chip row | Scrolls sideways; the active chip scrolls into view |
| Long destination | One line with ellipsis; the full name is in the spoken phrase |
