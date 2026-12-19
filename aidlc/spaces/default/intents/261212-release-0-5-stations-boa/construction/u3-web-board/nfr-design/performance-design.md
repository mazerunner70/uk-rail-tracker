# Performance design: U3 `u3-web-board`

How the web board meets the targets in `../nfr-requirements/performance-requirements.md`. There is no cache, memo or extra poll: the existing held answer and the existing screen refresh stay as they are. Functional design was skipped, so there is no `functional-spec`; the behavioural sources are `inception/contract-design/contract-summary.md` (C2, C3, C4), D20, and the current `apps/local-timetable/fe` board path. `../nfr-requirements/tech-stack-decisions.md` keeps projection in pure helpers.

## Current path (kept)

```
controller loadBoard  ->  api.getBoard(crs[, toCrs])  ->  boardHeld  ->  projectStationBoard  ->  DOM paint
```

`loadBoard` is the only board fetch. A failed comms ask leaves `boardHeld` as it is and sets "comms is lost". Projection runs on paint from the held answer, the current mode and London now. The client cap stays `BOARD_ROW_LIMIT` (4).

## Design points

| ID | Solution |
|---|---|
| NFR1.1 | `projectStationBoard` stays a pure map/filter/sort/slice over `answer.trains`. Cost is O(n log n) in the day's trains (today at most one row per service). Build and Test records a local timed run of a 613-train synthetic answer (30 iterations after a short warm-up). The 50 ms median in the requirements is a local smoke check on the development machine; the merge gate is the correctness tests, not that timer (see the NFR Requirements review). |
| NFR1.2 | No second board timer and no overlapping `/board` call. `controller` keeps calling `loadBoard` on the existing screen interval only. Controller tests stay green. |
| NFR4.1 | `getBoard` keeps building the query from `crs` and optional `toCrs` only (`URLSearchParams`). A test asserts the request URL has none of `mode`, `after`, `before`, `limit`. |
| NFR10.1 | WebScreen is unchanged. No planner, earlier strip or Show-more control is added. Windowing stays an Android concern. |
| NFR4.2 | Existing `fe` tests and `pnpm --dir apps/local-timetable/fe typecheck` stay green against additive C2 fields, whether or not the cancelled-row change has landed. |

## Projection work

The projector maps each train to a row (scheduled label, place, platform, status), drops a row with no usable time, then applies the upcoming filter and sort, then slices to 4.

Upcoming uses `isUpcomingHhmm` as today (overnight wrap ±12 hours) unless a `web`-scope fixture case requires the cancelled-row behaviour of D12 / AC5.4.1: keep a future cancelled row, hide a past cancelled one. That filter is still one pass over the day's rows.

No new index, no worker thread, no request coalescing beyond the existing single `loadBoard` path.

## Out of scope

Phone tap-to-board timing, server query budgets, and Android 15-second refresh. Those stay with U2, U4 and U6.
