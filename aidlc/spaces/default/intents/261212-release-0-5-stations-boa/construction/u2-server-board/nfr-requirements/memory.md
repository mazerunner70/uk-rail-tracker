<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-13T21:10:00Z — server share of NFR1 set as median 60 ms and p95 150 ms for the busiest station (613 calls) and p95 30 ms for a typical one; the device 1-second record stays with U4 and U6
- 2026-12-13T21:10:00Z — NFR2 and NFR9 are client concerns and are N/A for this Unit; NFR8 reduces to the one cutover warning because the app, not the server, holds the debug timing

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-13T21:10:00Z — none

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-13T21:10:00Z — no memo of the candidate query is built now; NFR1.5 records the trigger (benchmark miss) and the invalidation key (generation plus highest applied update id) so it can be added without redesign
- 2026-12-13T21:10:00Z — window functions are not used; physical time and filters are computed in memory to keep the rules pure and independent of the bundled SQLite version

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-13T21:10:00Z — the NFR1 numbers are targets: they are verified by a benchmark in Build and Test, not measured here
- 2026-12-13T21:10:00Z — package.json test script lists test folders explicitly, so Code Generation must add test/board to it (NFR6.4) or the new tests will not run in CI
