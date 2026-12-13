# Release 0.5 Design System Mapping

Maps the mockups to the app's existing theme and screens (`apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/`, the local timetable app; paths below are relative to it). Rule from the stories (US1.1): keep the neon theme and make rows read as LED-style lines, not cards.

## Glossary

| Term | Meaning |
|---|---|
| Token | A named colour or text style in `theme/Color.kt`, `theme/Type.kt` |
| Neon theme | The dark canvas with a cyan accent that the app already uses |
| Strong outline | A new outline colour that reaches 3:1 contrast on the canvas, for control borders |

## Colour tokens

Contrast is computed on the canvas `NeonBackground` `#0B0F1A` (and `NeonSurface` `#121826`).

| Use in the mockups | Token | Value | Contrast on canvas | Meets |
|---|---|---|---|---|
| Canvas | `NeonBackground` | `#0B0F1A` | n/a | n/a |
| Row background | new `NeonRow` | `#0E1422` | n/a | n/a |
| Booked time, On time, selected chip, links | `NeonCyan` | `#00F0FF` | 13.6 | text 4.5:1 |
| Delayed time and word, Stale pill, disruption chip, pin star | `NeonAmber` | `#FFB020` | 10.5 | text 4.5:1 |
| Platform box text | `NeonOnBackground` with `NeonOutlineStrong` border | `#E8F7FF` | 17.5 | text 4.5:1 |
| Booked time of a cancelled or past row | `NeonMuted` | `#8AA4C8` | 7.5 | text 4.5:1 |
| Cancelled, errors | `NeonMagenta` | `#FF2BD6` | 6.0 | text 4.5:1 |
| Live pill, "You're here" | `NeonGreen` | `#3DDC97` | 10.8 | text 4.5:1 |
| Secondary text, Scheduled, Cached | `NeonMuted` | `#8AA4C8` | 7.5 | text 4.5:1 |
| Body text | `NeonOnBackground` | `#E8F7FF` | 17.5 | text 4.5:1 |
| Divider only (not a control) | `NeonOutline` | `#1E3A5F` | 1.7 | decorative, no requirement |
| Control borders (chips, switch, refresh) | new `NeonOutlineStrong` | `#56769F` | 4.1 | UI components 3:1 |

Findings from the check:

1. The existing `NeonOutline` is only 1.7:1, too faint to identify a chip or the mode switch. Controls use the new `NeonOutlineStrong`; `NeonOutline` stays for dividers.
2. `DepartureRow` today colours Delayed magenta (`StatusKind.Delayed -> NeonMagenta`). The stories (AC1.2.5) say Delayed is amber and Cancelled is magenta. This is a change to existing behaviour.
3. Amber is not magenta, and each status also has a word, so status never relies on colour.
4. AC1.1.8 covers the status and text tokens only. This design adds pairs it does not cover (`NeonGreen`, `NeonMuted`, `NeonOutlineStrong` on the canvas and on `NeonRow`); add them to that unit test, with the numbers above as expected values.
5. No text is dimmed with opacity. Dimmed controls and past rows use the muted token, so they stay above 4.5:1 (an opacity of 40 percent on `NeonMuted` would fall to about 2.2:1). Amber is kept for Delayed, Stale, the disruption chip and the pin star only; platform boxes are white-on-outline so Delayed stands out.

## Typography

| Use | Existing style | Change |
|---|---|---|
| Station name | `headlineMedium` (28 sp) | Header uses a smaller 20 sp semibold style (new `boardTitle`) so the name fits beside the star and menu |
| Booked time | `bodyLarge` 16 sp | New `boardTime`: 19 sp bold, monospace |
| Expected time | none | New `boardExpected`: 13 sp, monospace |
| Platform | none | New `boardPlatform`: 15 sp bold, monospace |
| Destination | `bodyLarge` | no change |
| Line two, subtitle, chips | `bodyMedium` 14 sp | no change |
| Pill text | none | 12 sp semibold (uses `labelMedium`, add to `Typography`) |

All sizes are in sp so they follow the system font scale. Monospace is used for times and platforms only, so columns line up (Q2).

## Existing screens and components

| Existing | Change in 0.5 | Story |
|---|---|---|
| `station/StationDetailScreen.kt` | Replace the card stack (code, operator, address, accessibility, map) with the board-first layout; move the info into a bottom sheet; rows become `BoardRow` | US1.1, US1.2 |
| `DepartureRow` (private) | Two-line row; amber for Delayed; expected time; cancelled strip; chevron and expansion | US1.2, US3.7 |
| `BoardHeader` (private) | Becomes the new header; the "stale" text becomes the pill | US2.1 |
| `DetailBlock`, `AccessibilityBlock` | Move into the Station info sheet unchanged | US1.1 |
| `nearby/NearbyScreen.kt` `ClosestStationCard` | Add the "You're here" tag and the peek line | US4.1, US4.2 |
| `components/AppScreen.kt` | Reused for the top bar; check it allows a custom header with star and menu | US1.1 |
| `search/SearchScreen.kt` | Reused as the `Calling at…` picker through a result contract; no change to normal Search | US3.3 |

## New components

| Component | Purpose |
|---|---|
| `BoardHeader` (rewritten) | name, subtitle, star, overflow, pill, refresh |
| `FreshnessPill` | Live / Cached / Stale / Loading |
| `ModeSwitch` | two-segment switch |
| `ChipRow` | scrolling chips |
| `BoardRow` | two-line row |
| `CallingPoints` | expanded area |
| `EarlierStrip` | collapsed and open strip |
| `DisruptionChip` | one-line dismissible chip |
| `StationInfoSheet` | modal bottom sheet |
| `BoardMessage` | the message panes |

The Material 3 pieces used: `ModalBottomSheet`, `FilterChip`, `SingleChoiceSegmentedButtonRow`, `DropdownMenu`, `IconButton`. They are restyled with the neon tokens through the existing `Theme.kt`.

## Spacing and size

| Item | Value |
|---|---|
| Screen edge padding | 14 dp |
| Row padding | 8 dp vertical, 14 dp horizontal |
| Row height at normal text | about 56 dp, so a 780 dp phone shows 5 or more rows below the controls |
| Touch targets | 48 dp minimum for star, overflow, refresh, chips, switch segments, Show more, strip Show/Hide, Show earlier, the chip close mark and disruption close mark (hit area, not the drawn glyph), message buttons, Track train, Alert and the row itself |
| Chip gap | 8 dp |
| Cancelled strip | 5 dp wide (the value in FR1.3, AC1.1.8) |

At least 3 full rows must show on the emulator's default phone without scrolling (AC1.1.5). The mockup shows 6.

## Web board

Not mocked up. The web board keeps working and receives only the fixes in US5.4 (D20).
