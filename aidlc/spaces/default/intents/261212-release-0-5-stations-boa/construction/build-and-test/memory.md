<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-22T15:32:41Z — NFR9 still reads "3 to 6" in requirements.md, but the approved stories ruling D9 sets the pass line at least 3 full rows and says 6 is not a limit. Build and Test used D9 as the density pass line and recorded the visible count.
- 2026-12-22T15:32:41Z — U2 NFR1.3 is verified by statements.test.ts (at most four statements in readBoardData). The end-to-end bench still counts 12 prepares because reader schema checks sit outside that counter.
- 2026-12-22T15:32:41Z — Testing Contract "CI before merge" is N/A because the plan lists ci-pipeline as SKIP.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-22T15:32:41Z — Recovered the missing U2 NFR1.7 / NFR1.8 baseline by timing the pre-U2 server from worktree commit be69ad5 against the same synthetic file as the current server, rather than leaving those targets Unverified.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-22T15:32:41Z — team.md still says Robolectric is unused; U9 and this stage ran Robolectric under D21 / ADR-008. The practice amendment waits for a human gate.
