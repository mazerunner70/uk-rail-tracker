# Release 0.5 Mockups: Station board and Nearby

Release 0.5 "Stations & boards". These mockups show the station page (the board), its states and the Nearby change. They are drawn from the approved stories (US1.1 to US4.2, decisions D1 to D22) and your answers to the design questions. They are a design reference for the Compose build, not pixel specifications. Fonts are approximate (the app uses the Android default font).

Inputs: `stories.md` (approved stories), `requirements.md` (the approved requirements, FR1 to FR10 and NFR1 to NFR10), the existing Android screens, and the answers in `refined-mockups-questions.md`.

## Glossary

| Term | Meaning |
|---|---|
| Board | The list of trains at a station (the station page) |
| Row | One train on the board, drawn as an LED-style line (no card) |
| Pill | The small Live / Stale / Cached label in the header |
| Chip | A filter button in the pinned chip row (`All`, `Toward ★`, `Next 60 min`, `Calling at…`) |
| Earlier strip | The collapsed list of trains already gone today (US3.4) |
| Peek | The one-line next train on the closest Nearby card (US4.2) |
| NOW divider | The thin line that separates the Earlier strip from upcoming trains |

## Decisions applied from your answers

| Q | Choice | Effect on the mockups |
|---|---|---|
| Q1 | A | Station code, operator, address and accessibility move into a "Station info" bottom sheet, opened from the overflow menu |
| Q2 | A | Default font, with a monospace face for times and platforms so columns line up |
| Q3 | A | The Departures/Arrivals switch and the chip row are one pinned block |
| Q4 | A | A pill in the header (dot plus word) with the refresh control beside it |
| Q5 | A | WCAG 2.1 AA; rows readable up to 1.5 times font scale |
| Q6 | A | Phone portrait only; the web board is not mocked up |
| Q7 | A | One picture per screen state, plus the state table and flows below |

## Board layout

The board is one column, top to bottom (US1.1 section order):

1. **Header:** back, station name, pin star (outline or filled), overflow menu. Under it, the subtitle `CRS · distance · You're here` (the last part only for the closest station within 200 m), the freshness pill and the refresh control.
2. **Mode switch:** two segments, Departures and Arrivals.
3. **Chips:** `All`, `Toward ★`, `Next 60 min`, `Calling at…` (scrolls sideways if the screen is narrow).
4. **Disruption chip:** one line, dismissible, shown only when there is one.
5. **Earlier strip** (collapsed: "Earlier · N trains"), then the NOW divider, then rows, then "Show more".

A row has two lines. Line one: booked time, expected time (with `+N` if late), destination, platform box. Line two: operator, then the status word. The row is tappable to expand (chevron) except cancelled rows.

## Mockup images

![Core layout](images/01-board-core.png)

Core layout: live board, a row expanded to calling points, and the station info sheet.

![Loading, error and empty states](images/02-board-states.png)

Loading, first-load error, no data (station outside West Midlands Trains), and no more departures today.

![Modes and filters](images/03-board-modes.png)

Arrivals mode (with its Earlier arrivals strip), `Next 60 min` with the Earlier strip open and the optional calling hint, and a `Calling at` filter with no match (the active chip scrolled into view with its close mark).

![Freshness, text scale and Nearby](images/04-board-freshness-scale-nearby.png)

Stale with `Toward ★` and a disruption chip, 1.5 times font scale (the destination wraps and the operator name is cut first), and the Nearby screen with "You're here" and the peek.

The first draft (before the stories' row layout was applied) is kept for the record as `images/00-station-page-draft.png`. It is superseded by the four images above: its rows show one time and use magenta for late trains, where the stories say amber for late and magenta for cancelled.

## State inventory

| # | Screen state | Shown in | Story |
|---|---|---|---|
| 1 | Live board | image 1 | US1.1, US1.2, US2.1 |
| 2 | Row expanded (calling points, Track train, Alert disabled) | image 1 | US3.7 |
| 3 | Station info sheet | image 1 | US1.1 |
| 4 | Loading (placeholder rows, "Still loading…" after 5 s) | image 2 | US1.4 |
| 5 | First load failed | image 2 | US1.4 |
| 6 | No data for this station | image 2 | US1.4 |
| 7 | No more departures or arrivals today | image 2 | US1.4 |
| 8 | Arrivals (Toward ★ and Calling at dimmed) | image 3 | US3.1 |
| 9 | Next 60 min with Earlier strip open | image 3 | US3.2, US3.4 |
| 10 | Calling at filter, no match | image 3 | US3.2, US3.3 |
| 11 | Stale with Toward ★, pin note and disruption chip | image 4 | US2.1, US2.3, US3.6 |
| 12 | Text at 1.5 times scale | image 4 | NFR2, US5.10 |
| 13 | Nearby with "You're here" and peek | image 4 | US4.1, US4.2 |
| 14 | Calling hint "via A, B" on line two (Could Have, spike first) | image 3 (middle) | US3.8 |

States not drawn, because they reuse a drawn pattern: Cached (grey pill, same board), Not ready ("Timetable is being updated. Try again in a moment." as state 5), `Toward ★` unavailable (chip dimmed, message "Pin a station with the star to use this"), calling points loading or failed (one line inside the open row: "Loading stops…", "Couldn't load stops" with Try again), unknown station ("Station not found").

## Flows

```mermaid
flowchart LR
    N[Nearby] -->|tap station| B[Board station/CRS]
    S[Search] -->|tap station| B
    H[Home station tap] --> B
    B -->|overflow: Station info| I[Station info sheet]
    B -->|Calling at chip| P[Station picker]
    P -->|pick| B
    B -->|expand row: Track train| T[Explore route]
    T -->|back| B
```

## Open points for later stages

- The pill sits in the header, next to the refresh control, as you chose (Q4). The US1.1 model still lists "Freshness" as its own section; design should keep the section as a model slot and place it in the header row.
- At 1.5 times scale the destination wraps to two lines and, on line two, the operator name is cut with an ellipsis before anything else (and the calling hint before the operator). The real limits are checked by the UI tests (US5.10).
- The pill is hidden when nothing has been loaded (first-load error) and for stations with no data; it reads "Still loading…" after 5 seconds of loading (AC1.4.2).
- Font and spacing values in the images are approximate. Exact dp values are set in the design-system mapping and in Domain Design.
