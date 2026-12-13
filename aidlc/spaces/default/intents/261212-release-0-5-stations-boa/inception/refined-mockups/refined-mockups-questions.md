# Refined Mockups — Questions

Release 0.5 "Stations & boards". Inputs: the approved user stories (27 stories, decisions D1 to D22) and requirements. The story decisions already settle a lot, so these questions cover only what the stories leave open: where things sit on the screen and how they look. Answer each by writing a letter after `[Answer]:` (add words to qualify it). Recommended options are marked.

Already settled, so not asked again: dark neon theme kept and LED-style rows (D13), rows ordered by scheduled time (D1), two-line row content (US1.2), chips `All`, `Toward ★`, `Next 60 min` and `Calling at…` (US3.2, US3.3), strip label "Earlier" (D3), at least 3 full rows visible (D9), tap targets of 48 dp and 4.5:1 text contrast (AC1.1.8), inline row expansion for calling points (US3.7), app first and the web board only has to keep working (D20).

## Q1. [Designer] Where station details go

Today the station page opens with a stack of cards: station code, operator, address and accessibility, with the departures board at the bottom. The stories put the board first and "demote" this information (US1.1). Where should it go?

A. A "Station info" bottom sheet, opened from an info icon in the header. The board gets the full screen (Recommended)
B. A collapsed "Station info" card at the very bottom of the board list, below the rows
C. A second tab next to the board ("Board" and "Info"), with the board as the default tab
D. Keep the cards above the board but collapsed into one line that expands in place
X. Other (please specify)

[Answer]: A

## Q2. [Designer] Typography for the LED-style rows

The rows must look like a station departure board (D13), and times and platforms must line up down the list. The app uses the default Android font today.

A. Default font, with tabular (equal-width) numerals for times and platforms, in bold cyan for the time. Lowest effort and most legible (Recommended)
B. A monospace font for the time and platform columns only, default font for destinations
C. A bundled dot-matrix or LED display font for the time and platform columns (adds a font file and needs a legibility check at large font sizes)
X. Other (please specify)

[Answer]: A

## Q3. [Designer] Where the mode switch and chips sit

The board has a Departures and Arrivals switch (US3.1) and a row of chips (US3.2, US3.3). The list needs to keep at least 3 full rows visible (D9), so the controls must not take much height.

A. One pinned header block: a two-segment Departures / Arrivals switch, then a single horizontally scrolling chip row below it. Both stay pinned while the rows scroll (Recommended)
B. The switch is pinned, the chip row scrolls away with the list and returns when the user scrolls up
C. Both scroll away with the list. A small floating button brings them back
D. Mode as two tabs in the top bar, chips in a pinned row below
X. Other (please specify)

[Answer]: A

## Q4. [Designer] How freshness (Live, Cached, Stale) is shown

The board tells the user how fresh it is (US2.1). The words are fixed. The question is how loud the indicator is and where it sits.

A. A small pill in the header next to the station name: a dot and the word ("Live", "Stale 2 min"), coloured and always with the word. The refresh control sits beside it (Recommended)
B. A single muted text line under the header ("Updated 18:41 · Live"), coloured only when Stale
C. A thin coloured bar under the header, with the word shown only when it is not Live
X. Other (please specify)

[Answer]: A

## Q5. [Accessibility] Accessibility target and text scaling

The stories require status never by colour alone, 48 dp targets, 4.5:1 contrast on status text, and one spoken phrase per row. The new UI tests (US5.10) check the layout at 1.5 times font scale. Which target should the mockups design to?

A. WCAG 2.1 AA, rows must stay readable at up to 1.5 times font scale; at larger scales the second line may wrap or truncate with an ellipsis, but the time, destination and status stay visible (Recommended)
B. WCAG 2.1 AA, readable at up to 2.0 times font scale (rows grow taller, fewer rows fit)
C. WCAG 2.1 AAA contrast (7:1) for status text, 1.5 times font scale
X. Other (please specify)

[Answer]: A

## Q6. [Product owner] Which devices and orientations the mockups cover

A. Phone in portrait only. Landscape and tablets simply stretch the same layout, and are not designed or tested for this release. The web board is not mocked up (it only has to keep working) (Recommended)
B. Phone portrait, plus a landscape layout with the controls moved to the side
C. Phone portrait, plus a two-pane tablet layout (board on one side, calling points on the other)
X. Other (please specify)

[Answer]: A

## Q7. [Designer] How the mockups are drawn

I can't produce image files, so the mockups are text.

A. ASCII wireframes in markdown, one per screen and state (loading, empty, error, populated, stale, cached, long names, cancelled, expanded), plus a state table and flow diagrams in Mermaid (Recommended)
B. ASCII wireframes for the main states only (populated, loading, error, empty), with the rest described in a state table
C. A written component spec only, with no wireframes
X. Other (please specify)

[Answer]: A. Also produce rendered PNG images of the mockups (as in the station page draft), kept in the v0.5 docs and on the Confluence page

**Mode:** chat. Answers given 2026-12-13 11:01 UTC: "1:A, 2:A, 3:A, 4:A, 5:A, 6:A, 7: you did generate an iage do so in future". For Q7 the person also asked that the rendered mockup images be retained in the v0.5 docs and on the Confluence page.
