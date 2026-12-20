<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-19T16:50:39Z — plan settles frozen FD conflicts for the build: BR3.2 keep-if-either-time; BR5.1 empty-state and otherModeHasUpcoming as written; load-gate failures map to named BoardFailure kinds; calling-points stops use C3 fields
- 2026-12-19T16:50:39Z — baseline `gradlew :domain:test :app:testDebugUnitTest` was already green (UP-TO-DATE) before the plan was written

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-19T16:50:39Z — frontend layer omitted: this Unit changes no screen
- 2026-12-19T16:50:39Z — timing recorder is planned before the clock and projector so later Units can call it (unit-of-work), while still writing tests after each implemented slice
- 2026-12-20T14:57:44Z — reused existing `BoardMode` rather than adding a second enum; `:app` unit tests gained `board.contract.dir` so client tests can read C4 `reasons.json`

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-19T16:50:39Z — `:domain` fixture tests parse JSON with test-only org.json rather than adding kotlinx.serialization to the JVM module; runtime Gradle dependencies stay unchanged

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
