<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
- 2026-12-20T16:07:04Z — No Functional Design questions: stories, mockups, interaction spec, C6 to C11 and the landed U4 projector already settle the board-first page. Construction questions stay exceptional.
- 2026-12-20T16:07:04Z — Default request is crs plus Departures, with no window or limit, because U5 has no planner. Upcoming rows are listed in full; the 10-row cap is U7.
- 2026-12-20T16:07:04Z — Live C1 answers are mode-filtered, so the other-mode mention on No more today uses one extra default request rather than U4 otherModeHasUpcoming.

## Deviations
- 2026-12-20T16:07:04Z — US1.1 lists Freshness as its own section; the approved mockup places the freshness slot in the header (ADR-015). The model keeps the slot.
- 2026-12-20T16:07:04Z — AC1.3.5 names mode, chip, pin and expand controls that U7 draws. U5 leaves those slots empty (D18) and still records the names, because US1.3's story-map row does not name U7.

## Tradeoffs
- 2026-12-20T16:07:04Z — Empty trains after server strict mode could look like NoData. U5 checks paging flags and one other-mode ask before showing the West Midlands Trains message.
- 2026-12-20T16:07:04Z — ModeChanged exists in the reducer so No more today can offer the other mode, while the ModeSwitch composable stays a U7 slot.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
