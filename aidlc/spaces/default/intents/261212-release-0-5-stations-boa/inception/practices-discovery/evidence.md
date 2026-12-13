# Practices Discovery Evidence (integrated)

Intent `261212-release-0-5-stations-boa`, classic scope, Standard depth, brownfield re-run. HEAD `f129fc77288e7f1335de54497d7af4eb936f28a8` on `main`. Nothing was executed (no tests, linters or git log); test counts come from the code knowledge base and file listings.

## Participants and what they inspected

- **Lead (draft)**: baseline `memory/team.md` and `project.md`; codekb `code-structure`, `technology-stack`, `code-quality-assessment`; git reflog and refs read directly; the one workflow `local-timetable-android.yml`; `compose.yaml`, package scripts, `scripts/`, `deploy/aws/` and its Terraform README; workspace rules; `aidlc-state.md`.
- **Quality reviewer**: package scripts, the workflow and `code-quality-assessment.md`; inventory of suites and fixtures; gap list G1 to G12 (catalogue untested, Android search and Station Detail untested, thin `/board` contract, no cross-client parity, type-check not in green, CI blind to server and web, Room destructive fallback).
- **Developer reviewer**: source under `server/src`, `fe/src` and the Android modules. Found the real SQLite write set (`sqliteReplacer`, `kafkaWorker`/`overlayWriter`, read-only `openTimetableReader`), the mirrored 503 `{reason}` contract, duplicated `stopTime.ts` and Kotlin ports, the `:domain` vs `:app/domain` package overlap, and that `trainViews` is not purely functional.
- **DevSecOps reviewer**: Terraform, the Dockerfile, the compose file, the client auth code and the workflow. Found that Node does no JWT check, the origin on 8080 is open by default, `POST /load` is unauthenticated, and no scanning of any kind is configured.
- **Interview**: seven questions answered by the human (below).

## Interview decisions (these win)

1. **Q1**: every change goes through a GitHub pull request, squash-merged.
2. **Q2**: release 0.5 ships on local Docker and the existing hand-deployed AWS stack. The "no dev/staging/prod" rule is dropped; no new environments.
3. **Q3**: green is tests pass plus the TypeScript type-check; add a type-check script for the web app.
4. **Q4**: new or characterisation tests for every changed Android behaviour, tied to story acceptance criteria.
5. **Q5**: add a shared board-logic fixture across clients and a catalogue agreement test for the three station lists.
6. **Q6**: add a path-limited GitHub Actions workflow for server and web tests plus type-check.
7. **Q7**: add an `.editorconfig` now (editor and linting settings only); linters later.
8. **Q8**: turn on GitHub secret scanning and dependency alerts; nothing local.

## Reviewer corrections applied

- Reader and writers: the MCA load replaces the file, the Kafka overlay writes `applied_updates`, the HTTP reader is read-only. The draft Forbidden rule keeps its human-stated wording and notes the overlay.
- Purity: described as a direction, with `trainViews` named as the effect boundary (developer).
- Hand-mirrored 503 `{reason}` contract and the non-503 `{error}` caveat.
- Node does no JWT check; the origin is exposed by default; the false "Node verifies the JWT" claim is flagged (devsecops).
- Robolectric dropped (quality P5). Android Testing Posture rewritten around changed behaviour (P2).
- Classic scope skips the CI-pipeline stage, so the new workflow is a delivery task, not a stage (quality P4).
- Room destructive-migration hazard recorded; `stations.xml` provenance recorded as unknown.
- Type-check gap: `tsx` and esbuild do not type-check, the server tests are outside `tsc`, and the web `noEmit` config has no script.

## Declined or narrowed reviewer objections

- **Quality P1 (name a layer order)**: accepted only as a parenthetical inside the single Ordering sentence, with no new mandate. The answers keep test-after per layer, so the methodology stays `test-after`.
- **Quality P7 / Room**: recorded as an open hazard, not a mandate. The human did not decide on a migration or an asset-version test.
- **Developer suggested rules** (route every read through `openTimetableReader`; change the three wire copies together; never open the file writable outside the replacer and overlay): not promoted. The human did not state them. They appear as observed practice in Code Style. The "change together" rule is a convention the repo does not enforce.
- **DevSecOps rules** (`npm ci` and lockfile discipline, locking the origin, scanner adoption, committed-path bans for `.tfvars` and bytecode): not promoted, per the lead brief. The human chose GitHub-side scanning only. The Dockerfile's `npm install` against two lockfiles is a known debt, not a decision.
- **DevSecOps origin and `/load` exposure questions, Android cleartext and token storage, CORS, request size limits, security headers**: not put to the human this round. They are recorded as facts (origin exposed, no Node auth) and left for design. Not decided.
- **Quality "manual on-device check" and "synthetic station fixture"**: kept as testing guidance, not mandates.
- **Developer 2d (root `android/` app)**: `kotlin.code.style=official` is stated for the local-timetable app only.
- **Cursor SonarQube namespace**: not part of the repo; ignored.

## Unresolved uncertainty

1. Where `stations.xml` lives, its source and its licence (a glob for it was blocked, so its path is unconfirmed). The server `station-geo.json` and `fe/src/stationNames.ts` were located.
2. Whether GitHub secret scanning and dependency alerts are already on (a commit `fix depdency alert` hints that alerts are). The answers say to turn them on; the repository settings were not checked.
3. Whether `local.properties` is covered by a gitignore entry (not visible in the root file).
4. Whether the origin on AWS is closed, and whether `POST /load` should be reachable there.
5. Whether a stations search endpoint is added on the server or search stays client-side (it decides where search tests live).
6. How the catalogue defects are handled (trailing-space names, `BUU` longitude, `X*`/`Z*` codes) and whether the Room fallback is acceptable.
7. Contents of `controller.test.ts`, `dom.test.ts` and the Kafka overlay tests were not read, so what they pin for stations is unknown.
8. The reflog shows a local view only; pull-request use is now settled by Q1.
9. Terraform and the clients' error-handling details are from reviewers' reads, not from running anything.
