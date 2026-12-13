# Release 0.5 Accessibility Checklist: Station board

Target: WCAG 2.1 level AA, with 1.4.4 (resize text) met to 1.5 times only, Android TalkBack (Q5). Each line says how it is checked, using the test levels from the stories: `[U]` unit test, `[I]` Android UI test (US5.10), `[R]` one-off emulator check, `[N]` not verifiable here.

## Glossary

| Term | Meaning |
|---|---|
| TalkBack | Android's screen reader |
| Merged element | A row exposed to TalkBack as one focus stop |
| Font scale | The system text size setting (1.0 is normal) |

## Perceivable

| # | Requirement | How it is met | Check |
|---|---|---|---|
| P1 | Text contrast at least 4.5:1 (1.4.3) | All text tokens are 6.0 to 17.5 on the canvas (see design-system mapping). Nothing is dimmed with opacity: dimmed controls and past rows use the muted token (7.5) | `[U]` AC1.1.8, extended to the green, muted and outline-strong pairs |
| P2 | Control borders at least 3:1 (1.4.11) | `NeonOutlineStrong` is 4.1; the existing `NeonOutline` is 1.7 and is not used for controls | `[U]` extend AC1.1.8 to include the control border token |
| P3 | Colour is not the only signal (1.4.1) | Every status has a word; cancelled also has a strip and a struck-through name; Stale and Cached have a word in the pill | `[U]` AC1.2.5, AC1.3.4 |
| P4 | Text resizes to 200 percent without loss (1.4.4) | Target for this release is 1.5 times; text is in sp. 2.0 is not claimed | `[I]` AC5.10.2 at 1.5 |
| P5 | Reflow (1.4.10) | Single column; name wraps; chip row scrolls sideways | `[I]` |
| P6 | Text spacing (1.4.12) | No fixed-height text containers; rows grow | `[I]` |

## Operable

| # | Requirement | How it is met | Check |
|---|---|---|---|
| O1 | Touch targets at least 48 dp | Star, overflow, refresh, chips, switch, row, strip Show/Hide, Show earlier, chip and disruption close marks (hit area), message buttons, Track train, Alert | `[U]` AC1.1.7 on the constants; `[R]` rendered size |
| O2 | Everything reachable by TalkBack and switch access | Focus order matches the drawing: header (back, name, star, overflow, subtitle, freshness pill, refresh), mode, chips, disruption chip, Earlier strip, rows | `[I]` AC5.10.3 |
| O3 | No time limit and no moving content | A refresh never moves the touched row or TalkBack focus | `[U]` AC1.3.6; `[I]` AC5.10.4 |
| O4 | Dismissible overlays | Station info sheet closes with swipe or back; focus returns to the overflow button | `[I]` |
| O5 | Pointer gestures have a simple alternative | Expand, pin and clear are single taps; no swipe-only action | design review |

## Understandable

| # | Requirement | How it is met | Check |
|---|---|---|---|
| U1 | Errors say what happened and offer one action | Message panes (US1.4, US3.2) | `[U]` AC1.4.x |
| U2 | Consistent naming | "Departures", "Arrivals", "Earlier", "Show more" used the same everywhere | review |
| U3 | Status changes are announced | Stale and Live changes announced once; polls are silent | `[U]` AC1.3.6 |

## Robust (TalkBack)

| # | Requirement | Exact wording | Check |
|---|---|---|---|
| R1 | One spoken phrase per row | `18:42 to Birmingham New Street, platform 4, on time` | `[U]` AC1.3.2 |
| R2 | Late | `…, one minute late` / `…, two minutes late` | `[U]` AC1.3.2 |
| R3 | No platform | `…, platform not known, …` (never "dash", null or NaN) | `[U]` AC1.3.3 |
| R4 | Cancelled | `18:42 to Birmingham New Street, cancelled` | `[U]` AC1.3.2 |
| R5 | Arrivals | `18:42 from Wolverhampton, platform 2, on time` | `[U]` AC1.3.2 |
| R6 | Mode switch | "Departures, selected" | `[U]` AC1.3.5 |
| R7 | Chips | "Next 60 minutes"; "Toward favourites, unavailable: pin a station first" | `[U]` AC1.3.5, AC3.6.1 |
| R8 | Pin star | "Pin Birmingham New Street" or "Unpin Birmingham New Street", with state | `[U]` AC3.5.1 |
| R9 | Expandable row | state "collapsed" or "expanded"; calling points read after the row | `[U]` AC1.3.5 |
| R10 | Earlier strip | "Earlier, 3 trains, collapsed" | `[U]` AC1.3.5 |
| R11 | Pill | "Live, updated 12 seconds ago" or "Stale, updated 3 minutes ago" | `[I]` AC5.10.4 |

## Gaps and decisions needed in later stages

1. AC5.10.3 to AC5.10.5 are written loosely. They should name the exact semantics asserted (the list above is a starting point). Carried to delivery planning.
2. Control border contrast (P2) is not in AC1.1.8 yet. Add the `NeonOutlineStrong` pair to that unit test.
3. The text-scale claim stops at 1.5 times (Q5). A user at 2.0 times gets a working but untested layout.
4. Haptics, high-contrast mode and landscape are out of scope for this release.
5. Screen-reader pronunciation of station names and "CRS" codes is not verifiable here `[N]`.
