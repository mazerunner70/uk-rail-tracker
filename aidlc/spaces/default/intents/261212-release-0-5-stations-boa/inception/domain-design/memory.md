<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-13T12:07:26Z — treated the existing and unchanged code (Home board path, explore board, search, web screen) as components so new work has something to depend on; each is marked [unchanged] in its summary. Without them the catalogue would have had dangling dependencies.
- 2026-12-13T12:07:26Z — modelled test and delivery code (shared fixture, UI test harness, CI and guardrails, catalogue check) as components because this release writes them and other components assert against them; edges to the fixture are marked "Test time".
- 2026-12-13T12:07:26Z — read the person's Q2 comparator idea as the core of option A (one pure `serviceDayKey`), and Q3 as server-only config returned in each answer; both confirmed with "Q2:A, Q3:A".

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-13T12:07:26Z — added ADR-017 to ADR-020 and a component (`BoardPagePlanner`) after the architecture review found the first catalogue did not match how `service_day.calendar_date` is stored, had an `:app` dependency inside `:domain` and left paging unowned. The questions file did not cover these; they are marked as decisions taken without a question.
- 2026-12-13T12:20:00Z — the person asked for a second review pass (iteration 2, allowed only because they asked). It confirmed READY and listed seven new findings (R-17 to R-23), which I fixed in ADR-017, ADR-019 and the catalogue after the verdict: no count in the collapsed strip under Toward star, a server row ceiling, effective key as scheduled key plus delay, rollover from scheduled public times only, a log sink interface for the timing recorder, and the missing type-level edges.
- 2026-12-13T12:07:26Z — my first Q5 had two options that were the same (A and C). Restated them after the person asked what the two projectors were.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-13T12:07:26Z — legacy mode versus service-day mode on `/board` (ADR-018): two selection paths on the server in return for keeping the web unchanged (D20) and AC5.2.2 true. The alternative was one path and amended web fixtures.
- 2026-12-13T12:07:26Z — stateless paging with a growing limit (ADR-019) over a cursor: larger responses on Show more, but no tie-break state and no loss or duplication across pages.
- 2026-12-13T12:07:26Z — a duplicate severity rule in `:domain` (ADR-011, ADR-020) over moving the `:app` use case, kept equal by a test.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-13T12:07:26Z — the stop-order rollover rule in ADR-017 (compare with the previous stop's departure or arrival) needs checking against real loaded data in Functional Design; the D19 spike also settles which run dates the timetable holds.
- 2026-12-13T12:07:26Z — whether up to 10 requests per refresh on Toward star with the strip open is acceptable for NFR1; flagged as an amendment to AC3.6.5 for the gate.
