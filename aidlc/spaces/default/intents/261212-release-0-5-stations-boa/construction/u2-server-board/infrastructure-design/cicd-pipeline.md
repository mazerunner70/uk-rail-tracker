# CI/CD pipeline: U2 `u2-server-board`

The pipeline already exists: `.github/workflows/local-timetable-ci.yml` (jobs `server`, `web`, `contract`) and the rebuild scripts under `apps/local-timetable/scripts/`. This Unit changes the test script it runs, not the workflow file. The design below says what each stage must prove and how a bad release is undone.

## Glossary

| Term | Meaning |
|---|---|
| Server job | The `server` job of `local-timetable-ci.yml`: install, `pnpm typecheck`, `pnpm test` in `apps/local-timetable/server`. |
| Fixture driver | The new test that reads U1's board contract fixtures and asserts every server-scope case against the real query code. |
| Benchmark helper | The new test-only script that times the board on a built timetable (NFR8.5). It is not run in CI. |
| Rebuild scripts | `rebuild-and-deploy.sh`, `rebuild-and-start-server.sh`, `rebuild-server.sh` and the AWS variants. |

## Build and test stages

| Stage | What runs | Gate |
|---|---|---|
| 1. Install | `pnpm install --frozen-lockfile` | Lockfile unchanged: no new dependency (tech-stack decisions, NFR6.1). |
| 2. Type check | `pnpm typecheck` (TypeScript strict) | No errors. |
| 3. Tests | `pnpm test`, whose list of folders gains `test/board/*.test.ts` (NFR6.4). Also a new `test:board` script for the one folder. | All pass, including the fixture driver, the validators, the cutover and service-day tests, the hostile-input list and the log-silence test. |
| 4. Coverage | Manual report, not enforced in CI: `node --import tsx --test --experimental-test-coverage test/board/*.test.ts`, run in `apps/local-timetable/server`, read for the `src/board/` rows. The output is pasted into the Build and Test report. | At least 80% of lines (NFR6.6). |
| 5. Contract job | `pnpm test` and `pnpm check:catalogue` in `contract` | Unchanged; it protects the fixtures this Unit reads. |
| 6. Benchmark | The benchmark helper, run by hand before release | The table meets NFR1.1 and NFR1.2; attached to the Build and Test report. |

`test:metro-layout` stays out of CI (it needs Python), as today.

## Deployment

| Facet | Design |
|---|---|
| Strategy | Replace in place: rebuild the `server` image and restart the container, using the existing rebuild scripts. One instance, so no rolling or blue-green step exists. |
| Order | The server is deployed and checked first. An old app against the new server is safe, because legacy mode is chosen by the absence of the new parameters (BR2.10, NFR4.4, NFR4.5). A new app (U4, U5 and later) against an old server is unsupported: the old server has no board mode, no `/service` run date and no `cutover` in the answer. Before an app release, request a board with the new parameters and confirm the new shape. |
| Data | The run-date columns and the index arrive when the writer opens the file (this needs the Kafka settings) or at the next daily load, whichever comes first. A file the writer has not opened keeps scanning `applied_updates` until the next load. After the columns arrive the state is mixed: stored values from before have no run date and show as scheduled only, while newer ones show live values (NFR3.5, NFR3.7). No manual migration step. |
| Promotion | Local compose first, then the AWS host. `BOARD_CUTOVER` is left unset unless the owner wants a different cutover; it is set in the root `.env` (or the AWS env file) and reaches the container through `env_file` or `--env-file`. |
| Feature flags | None. Legacy mode is selected by the absence of the new parameters, so an old client never sees the new shape. |

## Rollback

| Situation | Action |
|---|---|
| The new image misbehaves | Rebuild and start the previous commit with the same scripts. The timetable file stays valid for the old code: the new columns are nullable, the old code never reads them, and the extra index is ignored. |
| A bad cutover value | Remove `BOARD_CUTOVER` from the env file and restart; the default is `0400`. |
| A bad load | The existing replace-on-load flow (`sqliteReplacer`) is unchanged; reload the previous day's file as today. |

## Secrets in CI and deploy

None added. CI uses no secrets for the server job. The Kafka credentials stay in the root `.env` and the AWS `ENV_FILE`, and are untouched.

## Stage to gate mapping

| Stage | Proves | NFR |
|---|---|---|
| Type check | Strict types, no `any` | NFR6.1, NFR6.7 |
| `pnpm test` | Behaviour, validation, error bodies, log silence, fixtures | NFR3, NFR7, NFR8.1, NFR8.2 |
| Coverage | Floor on new modules | NFR6.6 |
| Benchmark | Speed | NFR1, NFR8.5 |
| Lockfile check | No new dependency | NFR6.1 |
| Path-limited workflow | Server tests run on server and fixture changes | NFR6.8 |
