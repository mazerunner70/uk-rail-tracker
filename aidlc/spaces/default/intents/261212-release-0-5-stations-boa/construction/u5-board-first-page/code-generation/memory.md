<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-20T17:55:00Z — settled advisory FD and NFR Design findings in the code plan (session owner, other-mode failure pane, session-mode refresh, sheet/map owner, cold tap_to_first_board) without rewriting the reviewed design files.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-20T17:55:00Z — plan written only; build waits for plan approval.
- 2026-12-20T18:05:00Z — baseline Android suites green (`:domain:test :app:testDebugUnitTest` BUILD SUCCESSFUL, UP-TO-DATE) before production edits; Unit command already recorded in unit-test-instructions.md.
- 2026-12-20T18:20:00Z — BoardSession owns projection and the other-mode LoadBoard; StationBoardViewModel only executes effects and feeds OtherModeLoaded.
- 2026-12-20T18:20:00Z — other-mode failure keeps the successful first answer and never becomes NoData; hasGoodBoard stays true after a successful first answer.
- 2026-12-20T18:20:00Z — StatusKind kept in StatusKind.kt so Home and journey chrome still compile after StationDetailViewModel was removed.
- 2026-12-20T18:25:00Z — Step 17 full Android suites green: 119 domain tests and 89 app tests, 0 fail; NFR1.5 map-plus-phrase median 1 ms.
- 2026-12-20T18:26:00Z — Step 18 wrote code-summary.md, source-manifest.json and mapped traceability.json; AC1.1.5 Deferred (emulator); AC1.3.6 N/A U6.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
