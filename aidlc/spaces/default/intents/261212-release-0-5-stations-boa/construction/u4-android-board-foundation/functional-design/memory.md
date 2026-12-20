<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
- 2026-12-19T15:49:26Z — Skipped Functional Design questions; Construction questions are exceptional, and Inception, C1–C9, the Android fixture and the stories already settle U4. The stage still applies because BoardProjector, ServiceDayClock and the row model are new domain rules.
- 2026-12-19T15:49:26Z — C9 row key `serviceGuid or trainUid` plus `callIndex` supersedes the AC1.2.9 fallback `scheduledTime|destinationCrs|originCrs|n`; cancelled rows have `trainUid` on the wire.
- 2026-12-19T15:49:26Z — Display order uses destination CRS in Departures and origin CRS in Arrivals, matching the Android fixture; catalogue names stay U5 (AC1.2.8), because `:domain` has no catalogue.
- 2026-12-19T15:49:26Z — Cutover comes from the board answer, with 0400 only when the answer lacks it (ADR-003); Android has no cutover build setting.
- 2026-12-19T15:49:26Z — Existing `BoardAnswer` and `BoardTrain` gain additive defaults so Explore and Home keep working; the new path still sends `mode`.
- 2026-12-19T15:49:26Z — Empty-state classifier returns NoData, NoMoreToday or NoMatch; message copy and the other-mode mention are U5. `otherModeHasUpcoming` is exposed for that later message.
- 2026-12-19T15:49:26Z — Row status is derived at the call, including Scheduled when there is no expected time (AC1.2.2); wire `statusLabel` and `delayMinutes` stay on the answer.
- 2026-12-19T15:49:26Z — Strict-mode omission is not the AC5.3.3 silent drop; blank place codes and missing sort times stay on the new path.

## Deviations
- 2026-12-19T15:49:26Z — AC1.2.9 asks for destination-name order; U4 orders by CRS as the fixture and C9 require, and records that as D-U4-1.

## Tradeoffs
- 2026-12-19T15:49:26Z — Extended the existing answer types rather than introducing a second decoded model, so additive decode stays one path.

## Open questions
- 2026-12-19T15:49:26Z — None that block Code Generation. U5 Functional Design should confirm whether the phone re-sorts by catalogue name after U4's CRS order.
