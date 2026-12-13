<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs. Add observations at the review step, not by editing here directly.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-13T08:50:00Z — read "track in jira" as: Epics = Confluence epics 1-4 plus a new Epic 5 (Platform) so Tasks have a parent; Tasks block Stories, per the ways-of-working page.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-13T08:50:00Z — 24 stories against a 15-18 plan: the developer review found five drafted stories each hiding two or more jobs, plus one missing Task (US5.7).

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-13T08:50:00Z — row order by scheduled time (user chose over expected time) so rows do not jump on every delay; "upcoming" and `Next 60 min` still use expected time.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-13T08:50:00Z — Epic 5 and the story-to-Jira mapping are not yet on Confluence epics page 5210113; the page is canonical for epics so it needs updating.
