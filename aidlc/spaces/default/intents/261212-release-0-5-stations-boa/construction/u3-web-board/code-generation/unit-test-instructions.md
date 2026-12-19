# Unit test instructions: U3 `u3-web-board`

How to run this Unit's tests. Every command runs as written from the workspace root (`/home/william/code/personal/2025/uk-rail-tracker`).

## Glossary

| Term | Meaning |
|---|---|
| Board tests | The web board tests named in the Unit command below. |
| Fixture driver | `apps/local-timetable/fe/test/webBoardFixture.test.ts`, which reads U1's board contract and applies the plan's Fixture mapping. |
| LED projection | `projectStationBoard` with scheduled time, `isUpcomingHhmm` and the cap of 4. |

## Framework and setup

| Item | Value |
|---|---|
| Runner | `node:test` through `tsx`, with happy-dom hooks, as `fe` already uses. |
| Type check | `tsc --noEmit`; `tsx` does not type-check, so a layer is green only when its tests and the type check both pass. |
| New dependency | None; the lockfile must not change. |
| Fixture | Read `apps/local-timetable/contract/board/` through `loadBoardFixture` in `apps/local-timetable/contract/src/boardFixture.ts`; do not copy cases into `fe/test`. |

## Commands

| Purpose | Command |
|---|---|
| Runnable now (before Step 1): the existing web suite | `pnpm --dir apps/local-timetable/fe test` |
| Type check | `pnpm --dir apps/local-timetable/fe typecheck` |
| This Unit's board tests | `pnpm --dir apps/local-timetable/fe exec node --import ./test/register-hooks.ts --import tsx --test test/stationBoard.test.ts test/apiClient.test.ts test/boardCompatibility.test.ts test/webBoardFixture.test.ts test/stopTimeCopy.test.ts test/controller.test.ts test/dom.test.ts` |
| Existing projector tests (kept green, extended) | `pnpm --dir apps/local-timetable/fe exec node --import ./test/register-hooks.ts --import tsx --test test/stationBoard.test.ts` |
| Existing client tests (kept green, extended) | `pnpm --dir apps/local-timetable/fe exec node --import ./test/register-hooks.ts --import tsx --test test/apiClient.test.ts` |

The Unit command lists exact test files. Build and Test also runs the full `fe` suite (`pnpm --dir apps/local-timetable/fe test`) so neighbouring screen tests stay green.

## What the tests cover

| Test file | Component | Cases |
|---|---|---|
| `stationBoard.test.ts` (extended) | LED projection: future cancelled shown, past cancelled hidden in both modes, null `serviceGuid` still projects when upcoming, overnight wrap, cap of 4 | about 6 new, plus existing |
| `boardCompatibility.test.ts` | C2 golden with additives, older body without additives, unknown key, `/service` 200 with public calls only | about 5 |
| `webBoardFixture.test.ts` | Every C4 case whose scope names `web`, by the Fixture mapping table (assert or skip with reason) | 8 |
| `stopTimeCopy.test.ts` | `fe/src/stopTime.ts` bytes equal the server copy | 1 |
| `apiClient.test.ts` (extended) | Legacy `/board` URL; no `mode`, `after`, `before`, `limit`; additive 200; existing 503 mapping | about 3 new, plus existing |
| `controller.test.ts` / `dom.test.ts` (characterisation) | `getService` only for a train track; cancelled board row paint-only; existing screen tests green | about 2 new, plus existing |

## Expected coverage targets

| Target | Value | Where it is judged |
|---|---|---|
| Every `web`-scoped C4 case is asserted or skipped with a stated reason | all 8 | This Unit's fixture driver. |
| Existing `fe` tests and type-check | green | The existing-suite command and type-check above. |
| Line coverage | no gate (team carve-out); every changed board behaviour has a test | NFR6.8. Build and Test checks the full suite. |
| NFR1.1 613-train projection | 50 ms median over 30 runs is a local smoke check | Recorded in the Build and Test report. A miss is surfaced. The merge gate is the correctness tests. |

## Mocking and stubbing

| Rule | Detail |
|---|---|
| Network | `apiClient` tests inject `fetchFn`. No live server. |
| Clock | Projection takes `nowHhmm` as an argument. Fixture cases use the case `now.time`. |
| Fixture files | Read from the contract folder; a failed loader result fails the test. |
| DOM | happy-dom is already registered for `fe` tests. Board paint characterisation may use the existing `dom.test.ts` helpers. |

## Test data management

| Data | Source |
|---|---|
| Board contract cases and goldens | `apps/local-timetable/contract/board/`, via U1's loader. |
| Synthetic LED rows | Built in `stationBoard.test.ts` as today. |
| `stopTime.ts` | The two source files; no third copy. |
