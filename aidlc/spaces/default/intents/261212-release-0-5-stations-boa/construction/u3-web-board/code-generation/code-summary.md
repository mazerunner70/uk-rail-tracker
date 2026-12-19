# Code Generation summary: u3-web-board

## Glossary

| Term | Meaning |
|---|---|
| LED projection | `projectStationBoard`: scheduled clock, `isUpcomingHhmm` ±12 hours, order from now, slice to 4 |
| C2 additives | Optional `serviceDate`, `cutover` and per-row `runDate` on the legacy `/board` answer |
| Fixture mapping | How each C4 case whose scope names `web` is asserted against the live LED |
| WebScreen | `controller.ts`, `dom.ts` and `main.ts`; this Unit leaves them unchanged |

## What was built (`apps/local-timetable/fe`)

The web LED board keeps a future cancelled (or deactivated) row, hides a past cancelled one, and stays on the legacy `/board` request. A cancelled row with `serviceGuid` null still projects when its scheduled time is upcoming.

- `src/types.ts`: optional `serviceDate` and `cutover` on `BoardAnswer`; optional `runDate` on `BoardTrain` (`trainUid` was already present).
- `src/stationBoard.ts`: cancelled and deactivated rows follow the existing upcoming filter, including a null `serviceGuid`. Upcoming still uses scheduled `isUpcomingHhmm`, order from now, and the cap of 4.
- `src/apiClient.ts` was left as it was: `getBoard` still sends only `crs` and optional `toCrs`.
- WebScreen (`controller.ts`, `dom.ts`, `main.ts`) was not edited. `stopTime.ts` stays a byte copy of the server file. No new package, lockfile change, Docker, Compose or CI file.

## Files created

| Path | What it is |
|---|---|
| `apps/local-timetable/fe/test/boardCompatibility.test.ts` | C2 golden with additives, older body without additives, unknown key, `/service` 200 with public calls only |
| `apps/local-timetable/fe/test/webBoardFixture.test.ts` | Every C4 case whose scope names `web`, asserted or skipped with the reason in the test name |
| `apps/local-timetable/fe/test/stopTimeCopy.test.ts` | `fe/src/stopTime.ts` bytes equal `server/src/stopTime.ts` |

## Files modified

- `apps/local-timetable/fe/src/types.ts`
- `apps/local-timetable/fe/src/stationBoard.ts`
- `apps/local-timetable/fe/test/stationBoard.test.ts`
- `apps/local-timetable/fe/test/apiClient.test.ts`
- `apps/local-timetable/fe/test/controller.test.ts`
- `apps/local-timetable/fe/test/dom.test.ts`

Deleted: none.

## Key implementation decisions

- Live LED stays on scheduled time and `isUpcomingHhmm`. C4 `expected.web` is asserted field-for-field only for `midnight-order-client`. Other `web` cases are characterised or skipped as the approved Fixture mapping table says.
- Decode stays `JSON.parse` plus the existing cast. Unknown keys already survive.
- Board paint stays `el(...)` with text children. `/service` stays on the route-train path (`routeTrack.kind === "train"`). A cancelled board row is paint-only.
- NFR1.1 50 ms median over 30 runs of a 613-train projection is a local smoke check for Build and Test. This stage's merge gate is the correctness tests.

## Results

Independent re-run after Steps 1–12, from the workspace root:

- `pnpm --dir apps/local-timetable/fe typecheck`: pass
- Unit command (seven test files named in `unit-test-instructions.md`): 89 pass, 0 fail, 0 skip
- `pnpm --dir apps/local-timetable/fe test`: 156 pass, 0 fail, 0 skip (baseline before the change, recorded by the developer: 130 pass)

Developer baseline before any change: typecheck pass, 130 pass.

## Tests written but not executed in this stage

- The 613-train 50 ms timed run of NFR1.1: reserved for Build and Test as a local smoke check (approved plan Step 13).
- CI web job: not run here; the existing U1 path-limited workflow still type-checks and tests `fe` on change. This Unit added no workflow.

## Deviations

- Step 2: `unit-test-instructions.md` already held the Unit command, so that file was not rewritten. Baseline green is recorded above.
- Cancelled keep/hide was already the upcoming filter. Step 5 made that rule explicit (`keepProjectedRow`) and kept scheduled time, `isUpcomingHhmm`, order from now, and the cap of 4.
- No other plan deviations.
