<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-20T17:49:40Z — stage condition fails for this Unit: NFR Design handover is nothing deployed, scaled or provisioned, and no port, volume, environment variable or service; the Station page is built into the existing Android app, and `.github/workflows/local-timetable-android.yml` already runs `:domain:test` and `:app:testDebugUnitTest`; unit plan skips infrastructure-design because nothing new is deployed

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-20T17:49:40Z — report skipped rather than writing the four design artefacts; U2 ran this stage because BOARD_CUTOVER needed mapping, which this Unit does not have

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
