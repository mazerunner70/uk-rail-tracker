<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-20T17:26:00Z — no NFR questions: inception already settled NFR1–NFR10, U5 is a ui unit so scalability/reliability/observability files are out of produces_kinds, and last-good / first-load / density live in performance and security.
- 2026-12-20T17:26:00Z — NFR1 warm median stays U6's one-off emulator record; U5 still owns placeholders, off-path distance, tap_to_first_board, and cheap 200-row mapping.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-20T17:26:00Z — did not write scalability, reliability or observability artifacts: ui kind produces performance, security, tech-stack and traceability only. Reliability of last-good board is NFR3.1 in both performance and security.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-20T17:26:00Z — accepted a second board call on empty first answers rather than trusting U4 otherModeHasUpcoming, matching the Functional Design other-mode rule; Loading stays up until that ask finishes so NoData does not flash.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
