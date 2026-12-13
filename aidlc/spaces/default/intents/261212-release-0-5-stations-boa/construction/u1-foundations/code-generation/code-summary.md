# Code Summary — u1-foundations

**Stage:** Code Generation, Unit U1 (Bolt B1), classic / Standard / brownfield. Branch `u1-foundations`. Nothing is deployed.
**Stories:** US5.9 (SCRUM-35), US5.5 (SCRUM-31), US5.7 (SCRUM-33), and the contract and fixture part of US5.1 (SCRUM-27). The server part of US5.1 is U2's.

## Summary

U1 lays the shared groundwork the later Units build to: a shared board fixture (49 cases, 20 golden responses, one reason list) with its loader, the written board contract (KDD-008), the catalogue agreement check, a web and server type-check, the CI workflow, an `.editorconfig`, and the Android station-name trim. No route, schema, Room version or runtime dependency changed.

## Files created

| Path | What it is |
|---|---|
| `.editorconfig` | Editor settings only; no linter added (AC5.7.3) |
| `.github/workflows/local-timetable-ci.yml` | Path-limited CI: `server`, `web` and `contract` jobs (AC5.7.2, AC5.5.3) |
| `docs/kdd/008-board-contract.md` | The written contract C1 to C5 and C12, glossary first (AC5.1.2) |
| `apps/local-timetable/contract/` | New package: `package.json`, `tsconfig.json`, `pnpm-lock.yaml`, `README.md`, `catalogue-known-issues.md`, `src/` (`catalogueCheck.ts`, `checkCatalogue.ts`, `boardFixture.ts`), `scripts/generateCeilingCases.ts`, `test/` (5 test files plus synthetic fixtures), `board/` (`reasons.json`, `cases/` 49 files, `golden/` 20 files) |
| `apps/local-timetable/fe/tsconfig.typecheck.json` | Narrowed type-check scope for the web app (AC5.7.1) |
| `apps/local-timetable/android/domain/src/test/kotlin/com/ukrailtracker/localtimetable/domain/contract/BoardContractFixtureReadTest.kt` | Android read path for the fixture (AC5.9.2) |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/data/mapper/StationMappersTest.kt` | Characterisation and trim tests (AC5.5.1) |
| `apps/local-timetable/android/app/src/test/java/com/ukrailtracker/localtimetable/data/local/parse/StationsAssetVersionTest.kt` | Pins `STATIONS_ASSET_VERSION` at 2 |

## Files modified

- `.github/workflows/local-timetable-android.yml`: `apps/local-timetable/contract/**` added to the `push` and `pull_request` paths.
- `docs/kdd/README.md`: KDD-008 listed.
- `apps/local-timetable/package.json`: `check:catalogue` and `test:contract` entries.
- `apps/local-timetable/fe/package.json`: `typecheck` script (`tsc --noEmit -p tsconfig.typecheck.json`).
- `apps/local-timetable/server/package.json`: `typecheck` script (`tsc --noEmit`).
- `apps/local-timetable/android/domain/build.gradle.kts`: `board.contract.dir` system property on `tasks.test`.
- `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/mapper/StationMappers.kt`: `toDomain()` trims the name.

Deleted: none.

## Key implementation decisions

- One shared fixture folder on disk; Android reads it through a Gradle system property, not a copy (AC5.9.2 allows either; one copy cannot drift). The KDD says "reads".
- Case files that need both server rows and a client view are two files, `<stem>.json` (server) and `<stem>-client.json`, because `rows.services`, `stations` and `simulate` are server-only and `rows.answer` is client-only.
- `expected.server` is a list of `{ status, body }`, one per request; error wording is illustrative and not part of the contract (stated in KDD-008).
- `row-ceiling-cut` (205 calls) is written by `contract/scripts/generateCeilingCases.ts` from the contract rules, the one case not written by hand; a test checks the committed file equals the generator output.
- Web `upcoming` uses the same effective-key rule as Android (found by the content test on `delayed-train-paging-client`).
- Android empty state is named `no-data` provisionally until U4 and U5 design is done.
- The `BUU` allow-list is kept as C5 requires, although `BUU` is identical in both lists today.
- The web type-check uses `tsconfig.typecheck.json`, which excludes `test/routeLiveModel.test.ts` (one existing error: missing `sideBranches`). That error is outside the check and was not fixed here. No `@ts-ignore`, no `any`, `strict` unchanged.

## Test results (run from the workspace root)

| Command | Pass | Fail | Skip |
|---|---|---|---|
| `pnpm --dir apps/local-timetable/contract test` (11 catalogue, 8 loader, 6 content, 3 guardrails) | 28 | 0 | 0 |
| `pnpm --dir apps/local-timetable/contract typecheck` | passes | | |
| `pnpm --dir apps/local-timetable/contract check:catalogue` | agrees: 2,612 stations, 2,612 names, 2,612 coordinates | | |
| `pnpm --dir apps/local-timetable/fe typecheck` | passes | | |
| `pnpm --dir apps/local-timetable/fe test` | 123 | 0 | 0 |
| `pnpm --dir apps/local-timetable/server typecheck` | passes | | |
| `pnpm --dir apps/local-timetable/server test` | 143 | 0 | 1 (existing) |
| `./gradlew :domain:test` | 61 | 0 | 0 |
| `./gradlew :app:testDebugUnitTest` | 18 | 0 | 0 |

The contract tests, type-check and `check:catalogue` were re-run by the orchestrator after the build and agree with the figures above. The other rows are from the developer's runs.

## Evidence that is not a unit test

- **AC5.7.1:** a throwaway type error made the web `typecheck` exit 2; it was reverted and the real tree exits 0.
- **AC5.5.3:** `check:catalogue` against the real lists reports `catalogue agrees: 2612 stations, 2612 names, 2612 coordinates`.
- **AC5.7.4:** GitHub settings read with `gh api` (read-only; both were already on, so nothing was changed).

```
gh api repos/mazerunner70/uk-rail-tracker ...   (repository mazerunner70/uk-rail-tracker, branch main)
{"dependabot_security_updates":{"status":"enabled"},"push_protection":{"status":"enabled"},"secret_scanning":{"status":"enabled"}}
vulnerability-alerts (204 = enabled): HTTP/2.0 204 No Content
open secret-scanning alerts: 0
open dependabot alerts: 0
```

- **AC5.7.5:** the diff holds no key, token or `.env` content (checked by the developer; nothing under `.env`, no credentials in any added file).

## Tests written but not executed in this stage

- The new CI workflow `local-timetable-ci.yml` has not run on GitHub, because nothing is pushed yet; it runs when the pull request opens.
- The Room `ORDER BY` and station search run in SQL and are not unit-tested here (stated residual of AC5.5.1).
- Instrumented Android tests stay off, per the project posture.

## Deviations from the plan

- Step 7: the six content tests merge the AC5.9.1 and C4-list presence checks into one test and add the generator-equals-committed-file test; the loader tests use two fixture folders (`valid`, `invalid`) instead of one folder per case.
- Extra path: `contract/scripts/` is in the contract `tsconfig.json` include list.
- The dependabot open-alert count is 0 by the orchestrator's read; the developer reported 6, probably counting alerts in all states.

## Not done in this stage (left for delivery after review)

- Step 1: Jira status moves for SCRUM-31, SCRUM-33, SCRUM-35 and the comment on SCRUM-27.
- Step 14: the pull request `[SCRUM-27][SCRUM-31][SCRUM-33][SCRUM-35] U1 foundations: board fixture, catalogue check, CI`, the Sonar read after it opens, and the Jira comments on the four stories. These touch GitHub and Jira, so they are done as delivery after the review, not by the developer.
