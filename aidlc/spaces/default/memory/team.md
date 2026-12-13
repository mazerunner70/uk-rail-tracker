# Team-Level Rules

> This team's affirmed practices and corrections. Loaded after `org.md` as
> strict-additive guidance; contradictions with broader policy are rejected.
> Populated by the practices-discovery affirmation gate. Edit at the gate,
> not directly.

## Way of Working

We use trunk-based development. Every change reaches `main` through a GitHub pull request that is squash-merged, including small fixes. We do not commit straight to `main`. New work goes on a short-lived branch. We do not keep work on long-lived milestone branches (`m4`, `m5`, `journey-tracker`, `athena-timetable-lake`, `kafka-updates` and the like); they stay history. We do not invent a `develop` or `release/*` line, and release 0.5 ships from `main`.

Construction worktrees use `main` as both base and merge target. Each Bolt becomes one squash commit on the trunk.

This is one person working from one session, so there is no separate review team. The pull request and its squash merge are the review point, and the AI-DLC gates are the approval record.

Release 0.5 ships on two surfaces: local Docker Compose and the existing hand-deployed AWS stack. We add no new environments. The old "never create dev, staging or prod" rule is dropped as a standing rule; the commitment now is simply that release 0.5 stands up no environment beyond those two.

## Walking Skeleton

We build a thin running slice first, then widen it. For release 0.5 the slice is the existing local timetable stack (database file, `/board` on the server, one board view on the web screen and Android) plus enough of the new station behaviour to see it end to end.

The classic scope leaves the skeleton ceremony off (`skeleton: off`). There is no separate skeleton checkpoint: the first build is the thin slice. A design review is not the slice.

## Testing Posture

- **Methodology**: test-after
- **Ordering**: Implement each applicable testable layer (station catalogue and server first, then web, then Android `:domain`, then Android `:app`), then write and run that layer's tests before the next layer starts.
- **Green means**: the layer's tests pass and, for TypeScript layers, the type-check passes. `tsx` and esbuild do not type-check, so a passing `pnpm test` alone is not green. The server has `tsc` inside `pnpm build` (it covers `src` only, not the tests). The web app has a `noEmit` TypeScript config but no script; release 0.5 adds a type-check script for `fe`.
- **Coverage**: There is no line-coverage gate and no coverage tool (no JaCoCo, Kover, coverage.py, pytest-cov, c8 or nyc). The bar is that each suite we touch is green and that changed behaviour has tests. Counts of existing tests come from the code knowledge base, not from running the suites.
- **Android**: every changed behaviour gets a new or characterisation test, tied to the acceptance criteria of its story. Much of what 0.5 touches (the station DAO and search, repositories, the Station Detail board, ViewModels) has no tests today, so a green run on an empty suite proves nothing. Where the old behaviour is untested, pin it with a characterisation test, then change it. JUnit 4 with coroutines-test and MockWebServer runs `:domain:test` and `:app:testDebugUnitTest`. Robolectric is not used in this app. Instrumented tests stay off, so a device-only check is a recorded manual check.
- **Server (TypeScript)**: `node:test` run through `tsx` with `pnpm test` in `apps/local-timetable/server` (`mca-load`, `timetable-query`, `kafka-overlay`). Tests use synthetic `.mca` fixtures and never open the multi-GB production MCA or a live broker. Tests do not read the 54.7 MB production station catalogue; use a small synthetic station fixture. `test:metro-layout` is a separate script and is not part of `pnpm test`.
- **Web screen (TypeScript)**: `node:test` with happy-dom in `apps/local-timetable/fe/test`. Run it when `fe` changes.
- **Live-sched (Python)**: pytest 8 from a project-local `.venv`. Run `.venv/bin/pytest tests/ -q` and record pass, fail, and skip totals before and after any edit under `server/poc/live-sched`; treat new failures as regressions. It only runs when that package changes.
- **Cross-client board parity**: the board logic (`stationBoard`, `StationVBoard`, `isUpcomingHhmm`, stop time) is hand-ported across the web screen, the server and Android `:domain`, with "FE parity" comments only. We add one shared board-logic fixture (same input, expected output) asserted by each client's implementation.
- **Station catalogue**: the three copies (`stations.xml`, `stationNames.ts`, `station-geo.json`) and the Android `stations.json` asset have no test today. We add a catalogue agreement test that the three station lists agree, and any station-identity change in 0.5 carries a check.
- **Failure contract**: nothing tests that the three hand-mirrored 503 `{reason}` definitions agree (see Code Style). A change to the reason set updates all three and their client tests in the same Bolt.
- Reader tests must not change the SQLite file.
- Given/When/Then on Inception stories is the story format. We do not switch to TDD or BDD, and we add no Gherkin or feature files.

## Guard Policy

<!-- Affirmed by the team. Mode: strict, relaxed, or off. Strict here holds for every intent and cannot be changed from chat. A section under the retired Change Control heading, written by an earlier release, is still read. -->

## Deployment

The service runs as local Docker Compose on this machine (`apps/local-timetable/compose.yaml`: `server` 8080, `screen` 8081, `db` volume holder). Local deploy is a manual script run (`pnpm rebuild-and-deploy-all`). Compose publishes both ports on all host interfaces with no authentication.

An AWS stack also exists in the repo (Terraform under `apps/local-timetable/deploy/aws`: EC2, S3, CloudFront, Cognito, API Gateway, schematic Lambda) and is deployed by hand with `pnpm terraform:aws` and `pnpm rebuild-and-deploy-all:aws`. There is no automated deploy and no CD pipeline.

Authentication is only at the gateway. The Node server does no JWT check and no caller check; the API Gateway Cognito authorizer protects `/api/*` only. The EC2 origin on TCP 8080 is open to `0.0.0.0/0` by default (`open_api_to_internet = true`), so the origin can be called without a token, including `POST /load`. Docs and Terraform descriptions that say Node verifies the JWT are wrong. Closing the origin is not decided for 0.5; do not assume it.

CI today is one workflow, `.github/workflows/local-timetable-android.yml`, which runs the Android domain and app unit tests on pushes and pull requests that touch `apps/local-timetable/android/**`. Release 0.5 adds a path-limited GitHub Actions workflow for the server and web tests plus the type-check. The classic scope skips the CI-pipeline stage and every Operation stage, so that workflow is a delivery task inside the construction work, not a stage. The pytest suite, Terraform validation and the catalogue test are not in CI unless the new workflow includes them.

For security we turn on GitHub secret scanning and dependency alerts. We run no local scanner. No SAST, container, IaC or DAST scanning exists, and none is added for 0.5.

## Code Style

The server and the web screen are TypeScript (`strict`, Node 22, ESM). We prefer a functional style as the direction (`.cursor/rules/senior-typescript.mdc`): small pure helpers, parse and reshape as values, I/O at the edges. That is not fully met. The query builders in `trainViews.ts` open the reader, run SQL, map rows and close the database in one function; the effect boundary is the builder, and the clock and `openDatabase` are injected through an optional `deps` object so tests need no mocks. Large files (`trainViews.ts`, `fe/dom.ts`, `fe/controller.ts`) are not a pattern to copy.

TypeScript conventions as followed: server `NodeNext` with `verbatimModuleSyntax`, `.js` import suffixes and `import type`; `type` aliases and named exports only (no `interface`, `enum`, default export or `any`); camelCase files. A failed or skippable result is data (`X | FailureBody`); we throw only when the whole operation cannot continue. The layout for the long term is `apps/local-timetable/{db,server,fe,android}`, and this monorepo will hold other apps later.

The Android local-timetable app is Kotlin with `kotlin.code.style=official` (not checked for the separate root `android/` app). `:domain` is pure JVM; `:app` layers `ui` (ViewModel and screen), `data/repository`, `data/remote` (client, `dto`, `mapper`), then `:domain` models. `:app` also has its own Android-coupled `…domain` package with an overlapping name, so put pure projections in `:domain`. `StationVBoard.kt` exists in two layers; do not add more same-named files.

The SQLite file has three writers and one reader. The MCA load (`sqliteReplacer`) deletes and replaces the file. The Kafka overlay (`kafkaWorker` and `overlayWriter`) writes `applied_updates` and related columns into it. The HTTP reader (`sqliteReader.openTimetableReader`) opens it read-only, never creates or rewrites it, and answers 503 `{reason}` if the file is missing, deleted, locked or an older schema. The reader stays outside `server/poc/live-sched` and does not import `schedule_poc`.

The 503 `{reason}` set (`missing | deleted | locked | older-schema`) is mirrored by hand in `trainViews`/`sqliteReader`, `fe/src/types.ts` with `apiClient.ts`, and `LocalTimetableApiClient.kt`. Other errors use `{error}` with 400, 404 or 500, and both clients currently report them as a train failure. A new endpoint defines its error body and client mapping. Other hand-kept copies: `stopTime.ts` (fe and server), the Kotlin ports of the web logic, and the three station lists. Change them together or say why not.

Android storage hazard: the Room database uses `fallbackToDestructiveMigration()`, `version = 2` and `exportSchema = false`, with a manual `STATIONS_ASSET_VERSION` bump. A stations schema change would wipe the journey log, and a catalogue change without a bump leaves stale rows. Whether to accept that or add a migration is not decided; flag it in design.

Stations catalogue provenance: the source and licence of `stations.xml` are not recorded in the repo, and its location was not confirmed this session. The Android build copies it silently if present. Record the source with any change.

We keep the store names: `service_guid`, `train_uid`, `stp_indicator`, `origin_crs`, `dest_crs`, `run_date`, `days_run`. Dates stay `YYMMDD` text, times stay `HHMM` text, sequence codes stay zero-padded three-digit strings, and CIF record codes and STP letters stay CIF tokens. TypeScript identifiers around those tokens use camelCase.

The Python `live-sched` package keeps its observed style: Python 3.12, `from __future__ import annotations`, PEP 604 unions, frozen dataclasses, snake_case, and `logging.getLogger(__name__)`. Python installs use a project-local `.venv`.

Secrets stay in the gitignored workspace-root `.env`, untracked `*.tfvars`, and Android `local.properties`. We do not hardcode Kafka or Darwin keys, and we do not commit CIF dumps. An ignore-file is not a scanner.

There is no ESLint, Prettier, Biome, detekt or ktlint. We add an `.editorconfig` now, for editor and linting settings only, and pick linters later. Until then the style gates are TypeScript `strict` (executed through the type-check) and the Kotlin compile. Project terminology follows KDD-002 (`docs/kdd/002-terminology-map.md`), and design documents live in `docs/kdd/`.
## Forbidden

<!-- Team-specific forbidden patterns -->

## Mandated

<!-- Team-specific mandates -->

## Corrections

<!-- Self-learning loop appends here. -->
