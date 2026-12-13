<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-13T13:53:59Z — Treated the Kotlin seams inside the app (repository, reducer slots, clock) as inter-unit boundaries because U5 to U8 build against them in sequence; wrote them as interface sketches, not full specs.
- 2026-12-13T13:53:59Z — Used the real wire field name `board` for the stop-times object, not the catalogue's `stopTimes`, because existing fields must keep their names (AC5.1.3).

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-13T13:53:59Z — Amended AC5.2.1: a limit above the ceiling is clamped, not a 400, because ADR-019's appliedLimit only makes sense if an over-limit request is accepted (Q3 A).

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-13T13:53:59Z — Chose YYMMDD for serviceDate and HHMM for cutover to match calendarDate and the after and before parameters, at the cost of the cutover setting being written 04:00 and sent as 0400.
- 2026-12-13T13:53:59Z — Ceiling of 200 rows is a sizing guess, not measured; kept as one setting so the U2 NFR check can change it.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-13T14:20:00Z — Closed after the review: unknown crs and toCrs are decided by the server geo file (a 400 that needs no database); omitted mode keeps every public call.
- 2026-12-13T14:20:00Z — Open for U2 Functional Design: does the geo file hold every station that has calls, and does the per-call delay agree with the row's delayMinutes?
- 2026-12-13T14:20:00Z — The review gave NOT-READY with five major findings; I fixed all fourteen in the document, but the stage allows one review pass, so the fixes have not been reviewed again.
