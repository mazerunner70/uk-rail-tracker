<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-13T21:40:00Z — no infrastructure is added; the stage is conditional and the one deployment change is the optional BOARD_CUTOVER variable in compose.yaml (AWS reads it from the existing env file)

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-13T21:40:00Z — no questions file: nothing about deployment, sizing, secrets or scaling is open, and construction is autonomous; the three documents record the unchanged baseline instead of a new design

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-13T21:40:00Z — alerts, dashboards and tracing left out on purpose (NFR8); the benchmark table is the only performance record, run by hand, not in CI

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-13T21:40:00Z — none; the index on applied_updates reaches the file at the next load or the writer first write, as the NFR design already notes
