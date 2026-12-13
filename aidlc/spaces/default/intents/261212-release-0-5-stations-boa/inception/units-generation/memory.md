<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-13T13:00:31Z — Read "units follow epics" as a hybrid: Epics 1 to 4 are one Unit each, and the Epic 5 enablers are layered Units (foundations, server, web, Android foundation, UI tests), which keeps one owner per component.
- 2026-12-13T13:00:31Z — Treated the user's "commit and PR at the end of each Unit and once before it starts" as one Unit equals one Bolt, one squash commit and one pull request; recorded under "Delivery rhythm" in unit-of-work.md.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-13T13:00:31Z — Merged the contract, guardrails and catalogue Units into u1-foundations (nine Units instead of eleven) at the user's request to cut per-Unit overhead.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-13T13:00:31Z — Per-Unit stage skips (no infrastructure design; NFR stages only for U2 and U6; functional design for U2, U4 to U7) trade ceremony for speed; the risk is carried by code-generation plan approval on every Unit.
- 2026-12-13T13:00:31Z — Catalogue edges that run against Unit edges (view model, session and page planner) are handled by extension slots instead of reordering Units.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-13T13:00:31Z — Construction entry settings (continue automatically, reviews capped at advisory) are not yet applied; apply them when Construction starts.
- 2026-12-13T13:00:31Z — The vague criteria AC5.10.3 to AC5.10.5 need pinning down in U9's Code Generation plan.
