<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs. Add observations at the review step, not by editing here directly.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-12T18:40:00Z — read the "calling at a station" request as a new chip using the server's existing second-station parameter, and the extra "scroll back to departed trains" ask as paging in both directions on the board endpoint; confirmed through follow-up questions.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-12T18:40:00Z — the Android favourites assumption in the requirements may be wrong: the reviewer says the code knowledge base shows an existing favourite picker and DataStore favourites. Not corrected in this pass because the review is advisory and the artifact is frozen after the verdict; flagged at the gate.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-12T18:40:00Z — recorded Q8 as unit tests only (the human chose C), which drops the manual device checklist the Confluence pages assumed; the timing logs (FR10) are the only evidence for the under-one-second target.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-12T18:40:00Z — overnight and after-midnight rules for windows and the earlier strip; empty states other than no-data; which board cache the Cached state refers to.
