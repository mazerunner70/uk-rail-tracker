<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs. Add observations at the review step, not by editing here directly.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-13T11:12:03Z — Q4 puts the freshness pill in the header, but US1.1 lists Freshness as its own section. Kept the section as a model slot and drew the pill in the header row; flagged in mockups.md for Domain Design.
- 2026-12-13T11:12:03Z — Rough mockups and user flow absent (classic scope has no Ideation); designed from the approved stories, requirements and the existing Compose screens; no missing artifact invented. Station used in the pictures is Birmingham New Street because timetable data covers West Midlands only.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-13T11:12:03Z — Q7 option A asked for ASCII wireframes; the person asked in chat for rendered images (as in an earlier draft), so the mockups are PNG sheets built from HTML (mockup-src/build.py) with a state table and a Mermaid flow in mockups.md. First draft image kept as 00-station-page-draft.png, marked superseded: it showed one time per row and magenta for late, against US1.2 and AC1.2.5.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-13T11:12:03Z — Control borders: existing NeonOutline is 1.7:1, below the 3:1 WCAG needs for UI components. Proposed a new NeonOutlineStrong (4.1:1) rather than loosening the requirement. Flagged AC1.1.8 should include it.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-13T11:12:03Z — Existing DepartureRow colours Delayed magenta; stories say amber. Confirm in design that this behaviour change is intended. AC5.10.3 to AC5.10.5 are still loose.
