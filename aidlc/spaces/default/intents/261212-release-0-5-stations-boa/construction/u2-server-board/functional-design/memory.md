<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-13T20:55:00Z — read the contract's 'selects using this station's calls alone' as: query 1 returns this station's own live columns plus a narrow scheduled projection of every stop of the candidate schedules, because physical time (ADR-017) needs the earlier stops; full live columns and tags are read for returned rows only (BR4.13, D-U2-3)
- 2026-12-13T20:55:00Z — read Data rule 3's 'ssd stored YYYY-MM-DD' as: run-date columns hold YYMMDD, the same token as service_day.calendar_date; ssd is normalised by the existing extractSsd (BR5.1, D-U2-5)
- 2026-12-13T20:55:00Z — no `before` means no window end, so a delayed 03:55 train (key 1445) stays on the board at 03:58; before equal to the cutover means key 1440 (BR3.4, from case delayed-0355-at-0400-client)

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-13T20:55:00Z — ADR-017 reads run dates S and S+1; the design reads S-1, S and S+1 so a train that starts the evening before and calls after the cutover is not lost (BR3.6, D-U2-2); no fixture case depends on it
- 2026-12-13T20:55:00Z — CIF loader: a blank public column still falls back to the working time but a raw 0000 does not (BR1.4, D-U2-6); the real feed never leaves the column blank so behaviour on real data is only the intended fix

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-13T20:55:00Z — left /pair matching passes (BR1.6, D-U2-1) rather than make it public-call-only; AC5.8.3 and C3 say /pair is unchanged and the change is its own feature
- 2026-12-13T20:55:00Z — cancelled day records with no schedule are never rows in any mode (BR4.14, D-U2-4), as today; the alternative (find the base schedule by train identity) would add new behaviour no story asks for
- 2026-12-13T20:55:00Z — callIndex is counted over the whole run, not only the part inside the service day, so a row keeps its index however the filters change (BR4.5)

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-13T20:55:00Z — none needing the person before Code Generation; D-U2-1 (/pair vs toCrs on a pass-only station) and D-U2-2 (third run date) are the two decisions a reviewer is most likely to want to overturn
