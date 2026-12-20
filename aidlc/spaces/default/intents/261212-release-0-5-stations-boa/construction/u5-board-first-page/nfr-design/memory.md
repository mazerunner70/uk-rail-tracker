<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-20T17:39:00Z — no NFR design questions: patterns are the existing client contract (no retry), last good board, off-path location, no cache until U6.
- 2026-12-20T17:39:00Z — NFR10.2 design uses Departures on open and the session mode on later U5 asks, filling the review note without rewriting the NFR Requirements files.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-20T17:39:00Z — did not write scalability, reliability or observability design files: ui kind produces performance-design, security-design, logical-components and traceability.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-20T17:39:00Z — kept the 5 s still-loading timer in the view model rather than the pure reducer, so BoardSession stays clock-free (C7).

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
