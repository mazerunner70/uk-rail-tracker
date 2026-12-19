# Performance requirements: U3 `u3-web-board`

Scope: the web screen's share of staying responsive and efficient while it keeps working against the additive `/board` answer (C2, D20). The 1-second warm tap record (NFR1) is an Android on-device check owned by U4 and U6; it is not measured here. Functional design for this Unit was skipped, so there is no `functional-spec` or `rules` artifact here; targets come from `requirements.md`, `contract-summary.md` (C2, C4), and the existing `apps/local-timetable/fe` stack in the code knowledge base.

## Basis

| Fact | Value | Source |
|---|---|---|
| Web board request | Legacy `GET /board` only: no `mode`, `after`, `before` or `limit` (AC5.4.1, ADR-018) | US5.4, C2 |
| Display cap | Client-side `BOARD_ROW_LIMIT` (4) after upcoming filter | `stationBoard.ts` today |
| Busiest station day | Up to 613 public calls; server may return the whole legacy day | U2 performance basis |
| Web runtime | One browser tab, hand-rolled DOM, polls on the existing refresh interval | Existing `fe` |

## Requirements

| ID | Requirement | Measure | How verified | Upstream |
|---|---|---|---|---|
| NFR1.1 | Projecting a legacy board answer into LED rows stays cheap on a busy-station payload. | On the development machine, projecting a synthetic answer of 613 trains to rows (upcoming filter + sort + client cap) completes in under 50 ms median over 30 runs. | Micro-benchmark or timed unit harness in Build and Test; recorded in the test report. | NFR1 |
| NFR1.2 | The existing poll interval and held-answer behaviour do not grow a second network loop for the board pane. | One in-flight `/board` fetch path for the station board; no new timer beside the screen's existing refresh. | Code review of `controller.ts` / board fetch; existing controller tests stay green. | NFR1 |
| NFR4.1 | A request for the web board never carries a window or limit query parameter. | Every `/board` URL built for the web board omits `mode`, `after`, `before` and `limit`. | Unit or characterisation test of the board fetch builder (AC5.4.1). | NFR4, NFR10 |
| NFR10.1 | The web screen does not adopt service-day windowing in this Unit (D20). | No new planner, earlier strip or Show-more control on the web. | Diff review: WebScreen unchanged; only WebBoardProjection and its tests change for board behaviour. | NFR10 |
| NFR4.2 | Existing web board tests and the type-check stay green against the additive server answer, whether or not the cancelled-row fixes have landed. | `pnpm --dir apps/local-timetable/fe test` and `pnpm --dir apps/local-timetable/fe typecheck` pass. | CI path for `fe/**` (US5.7) and local green (AC5.4.3). | NFR4, NFR6 |

## Out of scope

- Phone tap-to-board median (NFR1 acceptance on emulator): U4 / U6.
- Server query budgets and payload ceilings: U2.
- Accessibility phrase timing and dense-row count on a phone (NFR2, NFR9): Android Units.
