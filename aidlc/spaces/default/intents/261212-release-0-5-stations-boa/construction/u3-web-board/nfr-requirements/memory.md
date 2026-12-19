<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-15T17:30:00Z — functional-design was UNIT_SKIPPED for u3-web-board; NFR context taken from requirements, contract-summary (C2/C4) and the fe stack in the code knowledge base
- 2026-12-15T17:30:00Z — NFR1 on-device 1s median stays with U4/U6; this Unit takes projection cost (NFR1.1) and no second board poll (NFR1.2)
- 2026-12-15T17:30:00Z — NFR2, NFR3, NFR5, NFR8 and NFR9 are N/A for the web catch-up Unit; NFR4, NFR6, NFR7 and NFR10 are in scope via D20 / AC5.4.x

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-15T17:30:00Z — no NFR questions file: Unit responsibilities and AC5.4.1–AC5.4.3 already fix the measurable targets

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-15T17:30:00Z — web stays on legacy /board (no window or limit) rather than adopting service-day mode; D20 and AC5.4.1

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-15T17:30:00Z — none
