<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-19T13:57:00Z — functional-design skipped; design derived from NFR requirements, C2/C3/C4, D20 and the current fe board path
- 2026-12-19T13:57:00Z — live C2 additives are serviceDate, cutover and per-row runDate; NFR7.1 design splits those from unknown-key ignore and from C1-shaped fixture answers (NFR Requirements R-01)
- 2026-12-19T13:57:00Z — NFR1.1 50 ms median kept as a local smoke check; merge gate is correctness tests (NFR Requirements R-02)

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-19T13:57:00Z — no NFR design questions: D20, AC5.4.x and the NFR requirements already fix the patterns
- 2026-12-19T13:57:00Z — ui Unit: no scalability, reliability or observability design files

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-19T13:57:00Z — keep isUpcomingHhmm ±12h unless a web fixture case requires a different cancelled-row clock; no new service-day clock on the web

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-19T13:57:00Z — none
