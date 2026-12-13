<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs. Add observations at the review step, not by editing here directly.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-12T18:00:00Z — treated this as a re-run against an existing affirmed team.md; several baseline statements (no CI, local Docker only, no dev/staging/prod) were out of date, so the interview asked the human to restate them rather than keep them silently.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-12T18:00:00Z — the interview was presented as one structured form of eight questions, not one at a time; the engine would not log the answers because the form reply was not seen as a typed human reply, so the answers are recorded in practices-discovery-questions.md and logged once the human replies in text.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-12T18:00:00Z — kept test-after per layer (not custom) because the human affirmed the same per-layer cadence while adding stricter requirements (type-check in green, tests for changed Android behaviour).

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-12T18:00:00Z — confirm whether GitHub secret scanning/dependency alerts are already on, and whether the AWS origin port (8080) will be closed to API Gateway only.
