<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs. Add observations at the review step, not by editing here directly.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-12T15:55:00Z — treated the existing store as CURRENT but not covering the intent area, so ran a focused merge (human chose focused scan of apps/local-timetable); prior live-sched prose kept, statements that the local timetable server/UI did not exist were rewritten.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-12T17:20:00Z — revision after Request Changes: scan widened to all of apps/local-timetable plus stations.xml; the shell guard blocked python/sqlite in the developer and architect subagents, so the conductor ran the stations.xml JSON checks and SQLite read-only checks itself and passed the figures to the architect as verified facts.
- 2026-12-12T15:55:00Z — publish refused the original snapshot paths (`apps/local-timetable`) because the candidate listed narrower slice paths; took a fresh snapshot over the exact candidate analyzed paths and published with that. Source fingerprint changed only because the path set changed; git status showed no edits under apps/.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-12T17:20:00Z — kept the earlier trailing-slash path form for the six prior analyzed paths because the coverage compare reported NARROWER when they were rewritten without it; the fingerprint is the same either way.
- 2026-12-12T15:55:00Z — recorded only the deeply read slices (server/src, fe/src, Android data/search/station, domain/board) as analyzed and put the rest of apps/local-timetable in shallow, which gives honest coverage but means later stages must widen the scan if they touch other packages. Some skimmed modules sit inside analyzed directories and are named in prose only.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-12T15:55:00Z — repo-root stations.xml (source of Android stations.json) was not inspected; confirm its schema and station count in requirements/design. Also confirm with real MCA data whether operational stops appear as board calls.
