<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-19T14:55:00Z — C4 `expected.web` uses service-day and effective-time semantics; the live LED keeps scheduled `isUpcomingHhmm` (D20). The plan names assert versus skip for each `web` case.
- 2026-12-19T14:55:00Z — NFR7.5: board rows are paint-only; `getService` is only for a route train track.
- 2026-12-19T14:55:00Z — NFR1.1 50 ms stays a local smoke check; the merge gate is the correctness tests.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-19T15:10:00Z — Cancelled keep/hide was already the upcoming filter; Step 5 made that rule explicit and kept scheduled `isUpcomingHhmm`.
- 2026-12-19T15:10:00Z — NFR1.1 50 ms timed run left to Build and Test; this stage ran the correctness tests only.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
