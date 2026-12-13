# Code Quality Assessment — uk-rail-tracker

## Test coverage

| Suite | Location | Framework | Notes |
|-------|----------|-----------|-------|
| Android JVM | `android/app/src/test/` | JUnit 4, coroutines-test, Robolectric | Session/commute/parsers/use cases; ~28 files on the prior inventory. Not opened since. |
| Android simulator | `android/app/src/testSimulator/` | same family | GPS-gated. Prior scan. |
| Android instrumented | — | disabled (`enableAndroidTest = false`) | Not blocking this POC scan |
| Live-sched POC | `server/poc/live-sched/tests/` | pytest 8 (`>=8.0,<9`) | 45 `def test_` functions across 11 modules. Not executed. |
| Schedule POC | `server/poc/schedule/tests/` | pytest | loader, db, identity, harvest_replay. Not opened since. |
| Kafka POC | — | none | Manual only. Prior scan. |
| Local timetable server | `apps/local-timetable/server/test/{mca-load (9), timetable-query (7), kafka-overlay (8)}` | `node:test` + `assert` (tsx) | 24 files including 2 `helpers.ts`, ~3.9 k lines, 3 `.mca` fixtures. Listed by name; board assertions by grep; not executed |
| Local timetable fe | `apps/local-timetable/fe/test/` | `node:test` + happy-dom | 12 test files plus `register-hooks.ts` (names and line counts only) |
| Local timetable Android JVM | `android/domain/src/test` (6 files: `JourneySpineTest`, `CorridorHeatTest`, `SchematicMarkersTest`, `MergeNetworkAnswerTest`, `RouteTest`, `StationVBoardTest`), `android/app/src/test/.../data/remote/LocalTimetableApiClientTest.kt` (the only app test) | JUnit 4.13.2, coroutines-test, MockWebServer, `org.json` | No instrumented tests. Listing re-verified 2026-12-12 |
| Local timetable Python | `server/lambda/schematic_process/test_layout_input.py` | pytest-style | 1 file, not read |

**Coverage tooling**: absent everywhere (no JaCoCo, Kover, coverage.py, pytest-cov, c8, or nyc). No `[tool.coverage]` section or threshold in live-sched.

### Local timetable board and station coverage (2026-12-12)

The area release 0.5 builds on:

- **Server.** `trainViews.test.ts` "trainViews board" covers listing LM trains at a CRS, `toCrs` match and reversal, and the cancellation row. `httpServer.test.ts` covers `/board` 400 and 503 and the 200 path for `CRE` / `BHM` (both by grep). The Kafka overlay has an 8-file test directory; its contents were not read.
- **Web.** `stationBoard.test.ts` (182 lines) covers the projection and the upcoming filter. `controller.test.ts` (1,076 lines) and `dom.test.ts` (942 lines) exist and were not read. The only tests touching `stationNames` or `station-geo` are `dom.test.ts` and `networkSchematic.test.ts` (matched by file-name grep).
- **Android (re-verified by listing).** The only board or station test is `StationVBoardTest.kt` (208 lines). No tests exist for `StationBoardProjector`, `McaBoardMappers`, `DepartureRepositoryImpl`, `StationRepositoryImpl`, `StationDao.search`, `StationsJsonParser`, `SearchViewModel`, `StationDetailViewModel`, `RecentSearchStore`, or `NearbyViewModel`.
- **Catalogue.** No test anywhere reads `stations.xml` or `stations.json`, checks the three station copies against each other, or checks that every CRS in a `/board` answer resolves to a station.

### Live-sched tests (2026-10-25)

Shared fixtures in `conftest.py`: in-memory SQLite `db_conn` / `repo`, `fixtures/lm_tiny.mca`, `fixtures/kafka_payloads.jsonl`. A third fixture file `fixtures/g43975_overlay.mca` is named by `tests/test_service_day.py`. That module body and the fixture bytes were not opened. Synthetic HD, CFA, and zip builders live in `tests/cfa_fixtures.py`. Tests do not open the multi-GB production MCA. No test opens a live broker.

That run opened `test_db.py`, `test_feed_sequence.py`, `test_cfa_apply.py`, and `test_apply.py`. The other seven modules were inventoried by name. The 2026-10-20 store recorded 44 test functions and the lock table below. The 2026-10-25 run counted 45 `def test_` functions and did not reconcile which function was added.

| Module | What the tests lock |
|--------|---------------------|
| `test_loader.py` | Prior scan: LM filter, guid `SVC-CREBHM2605170925`, progress log, docs markdown |
| `test_service_day.py` | Prior scan: O beats P, C cancels, G43975 overlay versus the later Sunday |
| `test_cfa_zip.py` | Prior scan: lexicographic zips, `.CFA` member, `RJTTC991CFA.txt` among companions, missing member |
| `test_cfa_apply.py` | Re-read 2026-10-25: accept/refuse, N/R/D, and the member-name accept path (`test_member_name_sequence_when_hd_has_no_digits`). Prior scan also locked seed 990 then accept 991, N duplicate, R override, CRS from stored stops, unmatched and matched D, wrap 999 to 000, empty folder, and refuse-continues |
| `test_cfa_cli.py` | Prior scan: CLI nothing / accepted / refused, zip left on disk, sequence unchanged on refuse |
| `test_feed_sequence.py` | Re-read 2026-10-25: HD sequence and the member-name fallback. Prior scan also locked seed once, wrap, and refuse a header without digits |
| `test_apply.py` | Re-read 2026-10-25: TS forecast columns versus booked times, and `deactivated`. Prior scan also locked schedule logged, non-LM ignored, non-apply types ignored, CSV archive, and duration stop |
| `test_kafka_offsets.py` | Prior scan: resume map, next offset after handle, Ctrl+C partial counts, overwrite |
| `test_config.py` | Prior scan: default MCA path, relative `SCHEDULE_DIR` from the workspace root, `--mca` override |
| `test_db.py` | Re-read 2026-10-25: schema creation. Seven tables. Guid example `SVC-CREBHM2605170925` |
| `test_repository.py` | Prior scan: upsert, replace stops, `known_lm_uids` |

No test opened covers XML or Avro, a zip with more than one CFA member, or `applied_updates` when a journey is deleted. README command: `.venv/bin/pytest tests/ -q` from the package root.

## Linting and typecheck

- Kotlin official style (`kotlin.code.style=official`); no Detekt or ktlint project configs found on the prior scan
- Pyright: `server/pyrightconfig.json` scoped to `poc/kafka` — schedule and live-sched excluded (prior scan)
- Live-sched: no Ruff, Flake8, Black, or mypy config. `pyproject.toml` has no lint or format section. Three `# noqa: SLF001` sites on `repo._conn` in `cfa_apply.py` (lines 237, 391, 423). Two `# noqa: E402` sites after a `sys.path` insert in `demo/run_demo.py` and `scripts/compare_mca_to_db.py`
- Local timetable: no ESLint, Prettier, Biome, detekt, ktlint, or `.editorconfig`. TypeScript `strict` and Kotlin compile are the only gates; the fe has a `noEmit` type-check config but no script wired to it. The workspace rule `.cursor/rules/senior-typescript.mdc` (small pure functions, I/O at the edges) governs the TS style and the server follows it (the Kafka overlay's pure `planOverlayWrite` plus transactional writer is the clearest example). Comment hygiene: 0 `TODO` / `FIXME` / `HACK` in the four source trees; about 27 suppressions, nearly all `@Suppress("UNCHECKED_CAST")` in Android `ViewModelProvider.Factory` blocks.

## CI/CD

One workflow exists: `.github/workflows/local-timetable-android.yml`, which runs `./gradlew :domain:test :app:testDebugUnitTest` on changes under `apps/local-timetable/android/**` only. **No CI runs the local timetable server or fe tests, `tsc`, the live-sched pytest suite, or Terraform validation, and nothing checks `stations.xml`.** Because `stations.xml` is outside the `android/**` path filter, changing the catalogue triggers no workflow at all. Deploy is manual (`scripts/*.sh` and `pnpm` aliases). Delivery confidence for everything except the local timetable Android is local test runs.

## Documentation quality

Product docs (`docs/`, READMEs) on the prior scan include vision, milestones, and Darwin client KDoc, with a Retrofit-versus-OkHttp drift note. Not reopened, except that `docs/data-sources.md` documents `stations.xml` with a key table covering only 9 of its 27 keys and no counts or defects.

Live-sched `README.md` covers setup, the three commands, default outputs, and the `schedule_poc` boundary. Public functions have docstrings. `docs_gen.py` writes `docs/schedule-code-summary.md` and `docs/schedule-code-algorithms.md` on each load; the generated copies were not opened. Naming is consistent (`train_uid`, `service_guid`, `stp_indicator`, `YYMMDD`, `HHMM`). No `TODO`, `FIXME`, or `HACK` comments in the live-sched Python sources searched. Style: `from __future__ import annotations`, PEP 604 unions, frozen dataclasses, `logging.getLogger(__name__)`, snake_case, domain exceptions mapped to CLI exit codes.

Local timetable: good operational docs (`server/README.md`, `server/layout/README.md`, `scripts/README.md`, `deploy/aws/terraform/README.md`, `docs/aws-deployment-plan.md`, `docs/mca-RJTTF012-field-analysis.md`, Kafka notes). **No HTTP API reference**: the contract lives in TS types and Kotlin DTOs, hand-synchronised. Code comments are sparse but meaningful. `docs/aws-deployment-plan.md` §3 claims JWT verification in the Node server that the code does not perform.

## Technical debt

### Local timetable (2026-12-12)

Cost, scope, and contract facts are recorded once in `architecture.md` (Key Design Decisions); the list below is what remains as debt or open verification.

1. **Android Station Detail board diverges from the explore board.** `StationBoardProjector` (via `DepartureRepositoryImpl` and `StationDetailViewModel`) takes the first N rows (`limit`) of the all-day list with no "upcoming from now" filter, and `McaBoardMappers.toDepartureBoard` sets `isArrival = false`. `StationVBoard.projectStationVBoard` (explore route board) applies `isUpcomingHhmm` and supports arrivals. Station Detail therefore likely shows early-morning services all day. Confirm on a device before building on it; converge on `StationVBoard`.
2. **`/board` cost and correctness.** Whole-day payload, N+1 `loadCallingPoints`, `loadEventTagsByGuid` scanning all of `applied_updates`, no overnight handling in `boardTimeSortKey`, no CRS normalisation or validation (the response cannot distinguish "unknown station", "station without LM service", and "no trains left today"), no `activity` filter (operational stops can appear), terminating and originating services not separated server-side. `/pair` scans every LM journey. No server-side cache or rate limiting.
3. **Station identity drift and weak search.** Three sources with one origin and no generator, version, or contract test (CRS sets identical today; see `architecture.md`). Android `StationDao.search` is `LIKE '%q%'` on name and CRS only, limit 50: `%` and `_` in user input are not escaped (so `_` matches everything), and there is no tokenising, accent folding, slug or 16-character-name matching, or ranking beyond CRS-first. `StationRepositoryImpl.search` skips `ensureImported()`. The web screen has no name search or picker, and its "search" matches CRS codes and service guids only. There is no "stations with timetable data" signal under the LM-only scope.
4. **Android catalogue import cost and fragility.** `AssetStationsDataSource` reads the whole 54.7 MB asset into one `ByteArray` before streaming, and the APK carries that data although 20 of 27 keys are ignored. `STATIONS_ASSET_VERSION = 2` is a manual re-import switch: if `stations.xml` changes without a bump, installed apps keep old rows. `replaceAll` is `deleteAll()` plus chunked `insertAll`. `copyStationsAsset` is a silent no-op when the source is missing, so a build can succeed and fail only at runtime.
5. **`fallbackToDestructiveMigration()` on a shared database.** `AppContainer.kt:53` builds Room (`AppDatabase` `version = 2`, `exportSchema = false`, no migrations) with a destructive fallback, and `StationEntity` shares the database with `JourneyLogEntity`. Any Room schema change for stations (added columns, FTS) wipes the user's journey history.
6. **`DepartureRepositoryImpl` quirks.** `forceRefresh`, `filterType`, and "fromCache" are ignored legacy parameters; destination names resolve through N sequential Room lookups; `stationNameResolver` is a stub (`{ code -> code }`).
7. **Hand-ported duplicated logic.** `stopTime`, `journeySpine`, `routeStrip`, `corridorHeat`, `stationBoard` exist in fe, server, and Android `:domain` ("FE parity" comments) with no shared fixture or contract test; two `hhmm` / `isUpcoming` implementations can drift. `londonYyyymmdd` is defined twice in the server (`londonClock.ts` and `dayMcaLocator.ts`).
8. **`StatusLabel` mixing.** Cancellation is a separate row with `serviceGuid = null`, and `problem` is forecast-mismatch only: a delayed train with no forecast mismatch is never "delayed".
9. **Kafka overlay.** `applied_updates` stores each full payload as JSON and grows without a prune path (none seen). `LiveConsumer` rethrows an apply failure inside `eachMessage`, which lets kafkajs retry or crash the group member. One consumer per group id is allowed by RDM.
10. **Hard-coded values.** `OPERATOR_LM = "West Midlands Trains"`; `BOARD_ROW_LIMIT = 4` (fe) and `VBOARD_ROW_LIMIT = 4` (Android); API base `http://10.0.2.2:8080`; release `isMinifyEnabled = false`; `MAX_RECENT = 8`.
11. **Security posture.** Node server has no auth or CORS and trusts the edge; locally 8080 and 8081 are open; `POST /load` is unauthenticated and replaces the whole DB; on AWS `run-server.sh` binds all interfaces, so the EC2 security group and the API Gateway Cognito JWT are the only locks.
12. **Build and repo hygiene.** Committed Python `__pycache__/*.pyc` under `server/lambda/schematic_process/`; `apps/local-timetable/scripts/__pycache__/` untracked and not git-ignored; `server/package-lock.json` alongside `pnpm-lock.yaml`; Dockerfile uses `npm install`; `server/pnpm-workspace.yaml` has unresolved `allowBuilds` placeholders; root `pnpm-lock.yaml` is 114 bytes; fe built on the host, server built in Docker; KSP `2.3.6` against Kotlin `2.2.10` needs verifying.
13. **Large files.** `fe/src/dom.ts` (1,820), `fe/src/controller.ts` (1,236), `server/src/networkSchematic.ts` (1,160), `server/src/trainViews.ts` (883), `fe/src/stationNames.ts` (2,618, data).
14. **Verification gaps.** `networkSchematic.ts`, `metro_layout.py`, the Lambda support modules, most of `dom.ts` and `controller.ts`, the fe map and route modules, the Android UI, session, location, worker, and domain slices outside `board/`, Terraform beyond `apigateway.tf`, and every test file's contents were not read.

### Station catalogue data quality (`stations.xml`, 2026-12-12)

Schema, populations, and consumers are in `api-documentation.md`. Defects, verified with a JSON parser unless noted:

1. **Six names carry trailing whitespace**: `'East Croydon '`, `'Highbury & Islington '`, `'Motherwell '`, `'Scunthorpe '`, `'St Neots '`, `'Yatton '`. The same names are copied verbatim into `stationNames.ts` (six trailing-space names checked), and `StationsJsonParser` does not trim, so a search that does not trim mis-sorts or mis-matches them.
2. **`BUU` (Burnham-on-Crouch) has longitude 2.308** (the real position is about 0.81 E), roughly 100 km out in the North Sea. `station-geo.json` carries the same value (`lat 51.83777485955504, lon 2.3081857979999976`), so it affects the Android nearby sort and geofences and the schematic layout. Other positional errors were not hunted; latitudes are all within 49–62.
3. **Pseudo-station CRS.** One `X*` code (`XRD` Ryde Hoverport, a non-rail hover terminal) and three `Z*` codes (`ZCW` Canada Water, `ZFD` Farringdon, `ZLW` Whitechapel; Elizabeth line / TfL codes). The schema has no mode flag.
4. **`sixteenCharacterName` is unreliable as a key**: sometimes the CRS, sometimes upper case with a trailing full stop, sometimes mixed case with typos (for example `Aylebury V Pkwy`).
5. **Name shapes.** 171 names contain a parenthetical disambiguator (for example "Armadale (West Lothian)"), 25 of them ending "Elizabeth line)". Slug uniqueness was not verified.
6. **Time-bound alerts.** 413 stations carry alerts (427 items; 352 with no `validTo`), including "NOT YET OPEN", closed, and "lifts out of order" states, written for an early-August 2026 snapshot. No code consumes them; any use needs a date filter and a refresh path because the file is static. `alertText` and notes are HTML and must be treated as untrusted markup.
7. **Overlap with the timetable.** On the loaded local DB sample day, 34 of 213 calling-point CRS (the 10 listed in `architecture.md` plus 24 X-prefixed codes) have no catalogue entry, and only 179 of the 2,612 catalogue stations have timetable data. This is one local day; do not generalise.
8. **Drift exposure.** No generator, no contract test, and no CI trigger tie `stations.xml` to `stationNames.ts` and `station-geo.json`.

### Live-sched (2026-10-25)

The choice to keep full-load and CFA parsing independent is recorded in `architecture.md`. Reader-facing contract gaps are specified once in `api-documentation.md`. What remains:

1. CIF fixed-width parsing is copied. `cif_loader.py` and `cfa_apply.py` each define `_slice`, `_public_time`, `_parse_ti_crs`, `_Location`, and a schedule draft. `scripts/compare_mca_to_db.py` starts a third copy (`_slice`, `_Location`, `_parse_ti`). The full-load parser ignores the BS transaction byte; the CFA parser implements N/R/D. Column indexes are literals, with no shared layout table. Line counts from 2026-10-20 (352, 474) were not re-measured. The TypeScript `cif.ts` is a further independent parser.
2. `cfa_apply.py` uses `ScheduleRepository._conn` for `feed_meta` (three `noqa: SLF001` sites, lines 237, 391, 423).
3. `apply.py` `resolve_service_guid`, when a message has a UID and no usable schedule date, scans `list_journeys()` and returns the first UID match. `list_journeys` orders by `service_guid` and has no date predicate. That can attach a `rid` to the wrong schedule when several STP rows share a UID.
4. `upsert_journey` on `IntegrityError` calls `rollback()` and forces `_auto_commit = True` (recorded 2026-10-20; not reopened). `upsert_journey` on conflict overwrites `status`, so CFA `R` clears `deactivated` and, through `replace_calling_points`, clears forecasts.
5. `applied_updates` does not cascade. `delete_journey` deletes the journey row only. With foreign keys on, a journey that already has `applied_updates` rows cannot be deleted. CFA `D`, and `R` when the new `service_guid` differs, call `delete_journey`. No test read deletes a journey after `record_applied_update`.
6. `--format xml` and `--format avro` select topics and then pass bytes through a JSON decoder. No test in the inventory exercises them.
7. `load` unlinks an existing SQLite file, so offsets, feed sequence, aliases, forecasts, and applied updates go with it. `cfa-update` assumes the MCA load has already filled TIPLOC to CRS. There is no schema version; `CREATE TABLE IF NOT EXISTS` will not alter an older file.
8. CFA intake is a one-shot directory listing. Nothing moves or marks a processed zip, so a second run of an accepted sequence refuses it. A refuse does not stop the rest of the lexicographic list.
9. TOC filter `LM` and seed `990` are constants (`LM_TOC`, `DEFAULT_FEED_SEQUENCE_SEED`). `get_feed_sequence` commits that seed when the key is absent. `connect` creates a missing database file. A reader that calls those helpers writes.
10. The 2026-10-20 note that `repository.py` is 442 lines was not re-measured. The checked-in schedule-code summary is a large-load artifact and is not produced by the unit tests; it was not opened.
11. `overlay_calling_point_times` updates one row (`fetchone`) when a TIPLOC repeats. Its arguments are named `public_arr` and `public_dep`; it writes `forecast_arr` and `forecast_dep`.
12. There is no index on `service_day.calendar_date` or `calling_points.crs`, and no repository method for a calendar day or an ordered CRS pair in the Python package.

### Broader (preserved from the prior store)

1. POC duplication across Schedule, Kafka, and Live-sched stacks (now also the TypeScript local timetable server)
2. No CI or coverage for the Python POCs and the local timetable server and web; Pyright does not include schedule or live-sched
3. Ephemeral Darwin `serviceID` is still central on `android/`; the server `serviceGUID` bridge is unfinished
4. AWS-oriented PLAN versus local SQLite reality

## Health summary

| Component | Rating |
|-----------|--------|
| Android Application | healthy |
| Darwin LDB Clients | healthy |
| Live-sched POC | healthy (MCA, CFA, and JSON Kafka paths covered by the unit tests); at-risk (parser copies, UID-wide scan, no CI or coverage gate). 45 tests counted, not executed; the 2026-10-20 store said 44 |
| Local Timetable Server | healthy (routes, load, Kafka overlay design, and board tests); at-risk (whole-day `/board` without CRS validation, LM-only, unauthenticated `POST /load`, unbounded `applied_updates`, no CI) |
| Local Timetable Web Screen | healthy (board projection tested); at-risk (no lint, type-check not wired, large files, no station picker) |
| Local Timetable Android App | at-risk (divergent Station Detail board, thin search, 54.7 MB asset import, destructive-migration fallback, untested repositories, parser, and ViewModels) |
| Local Timetable Android Domain | healthy (parity test); at-risk (hand-ported logic) |
| Station catalogue (stations.xml) | at-risk (trailing-space names, one wrong coordinate, no generator or contract test for its copies, no CI trigger) |
| Local Timetable Schematic Tooling | unrated (Lambda handler and pipeline read; layout engine not read) |
| Local Timetable AWS Deploy | unrated (API Gateway file and three scripts read; the rest by grep) |
| Schedule POC | healthy |
| Kafka PubSub POC | at-risk |
| Timetable CIF Notes | degraded |
| Server Harvest Plan | design-only |
| Product Documentation | healthy |
