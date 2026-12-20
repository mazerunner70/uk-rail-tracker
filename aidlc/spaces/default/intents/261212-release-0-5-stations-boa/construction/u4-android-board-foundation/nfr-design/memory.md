<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-19T16:06:00Z — Asked no questions: timeouts, no-retry, debug-only timings and the existing stack already settle the patterns.
- 2026-12-19T16:06:00Z — Library kind produces security-design, logical-components and traceability; reliability and observability patterns for this Unit live in those files.
- 2026-12-19T16:06:00Z — Bound BoardTimingRecorder enabled to BuildConfig.DEBUG at the composition root in this Unit, with domain tests injecting the flag.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-19T16:06:00Z — Did not write performance, scalability, reliability or observability design files: produces_kinds limits those to service or ui Units.
- 2026-12-19T16:06:00Z — Did not add a circuit breaker or retry: the contract keeps failed asks as typed failures with no automatic retry.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
