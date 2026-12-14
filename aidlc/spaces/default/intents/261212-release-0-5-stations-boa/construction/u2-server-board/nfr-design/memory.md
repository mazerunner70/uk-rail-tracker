<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-13T21:25:00Z — statement count fixed at four (day records, stops, live columns of returned rows, updates of returned rows) plus one generation lookup; BR4.13 and NFR1.3 reworded to match (query 1 is two statements)
- 2026-12-13T21:25:00Z — one short read transaction around the four statements gives a single snapshot, so a recorded update arriving mid-request cannot make rows and live values disagree (NFR10.6); NFR10.6 requirement text updated

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-13T21:25:00Z — none from the NFR requirements; one added design item: an index on recorded updates by schedule and run date, because that table has none today and S4 and /service would scan it

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-13T21:25:00Z — no memo of the candidate result now; it is specified (key: station, generation, highest update id; 32 entries) but built only if the benchmark misses NFR1.1
- 2026-12-13T21:25:00Z — a file not yet touched by the writer lacks the new index; the reader does not create it (read-only), so those reads scan until the writer's first message

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-13T21:25:00Z — none; the sensor lists only the NFR IDs from the four requirement tables it parses, so NFR8.x, NFR6.x, NFR4.1 to 4.3 and NFR5.1 are covered in the design prose but not listed as upstream IDs
