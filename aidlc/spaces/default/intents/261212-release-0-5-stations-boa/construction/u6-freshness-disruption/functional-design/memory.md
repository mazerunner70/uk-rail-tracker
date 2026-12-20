<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
- 2026-12-20T19:39:59Z — Followed interaction-spec pill wording (`Live · 12 s`) over FR3.2's older "Updated Ns ago" line, because ADR-015 and the approved mockups already moved the freshness line into the header pill.
- 2026-12-20T19:39:59Z — Saved-copy writes follow ADR-007 and C12 (default view at any Show more depth) rather than AC2.2.1's "first page of 10 rows" clause; U6 has no Show more, and U5's default request is uncapped, so U6 writes that default Departures / All answer.
- 2026-12-20T19:39:59Z — Chip dismissal lasts for the app process (AC2.3.2), not a looser "session".
- 2026-12-20T19:39:59Z — Polling stops as soon as the screen is hidden (FR3.1); the 120-second figure is the test that no repository calls happen after that much hidden time (AC2.1.1).

## Deviations
- 2026-12-20T19:39:59Z — No functional-design questions file: stories, ADR-007, ADR-011, C12 and the interaction spec already settle the open points, and Construction questions are exceptional.

## Tradeoffs
- 2026-12-20T19:39:59Z — Kept DeriveBoardDisruption unchanged in :app and added BoardDisruptionRule in :domain, matching ADR-011, with a characterisation test first (AC2.3.1).

## Open questions
- 2026-12-20T19:39:59Z — None for this Unit's Functional Design. AC2.2.7 timing record is deferred to U6 NFR work.
