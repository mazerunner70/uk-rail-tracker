# Code Structure — uk-rail-tracker

## Top-level layout

| Path | Role |
|------|------|
| `android/` | Kotlin `:app` — UI, domain, data, JVM tests |
| `apps/local-timetable/` | **Local timetable app** — TypeScript server, web screen, second Android app, compose, AWS deploy. Focused deep scan 2026-12-12 (widened the same day) |
| `stations.xml` | **Station catalogue** — JSON data asset (54.7 MB, 2,612 stations), tracked in git. Not part of any Node package. Schema and consumers in `api-documentation.md` |
| `server/poc/schedule/` | Python `schedule_poc` library, demo, pytest. Not opened since the prior scan |
| `server/poc/kafka/` | Exploratory Kafka consumers / utils. Not opened since the prior scan |
| `server/poc/timetable/` | CIF design notes + sample MCA (no parser package). Not opened since the prior scan |
| `server/poc/live-sched/` | `live_sched` package, CLI, tests, fixtures, demo, CFA watch folder |
| `server/PLAN.md` + PDFs | Harvest/API design. Not opened since the prior scan (its station-endpoint sketch is cited from the 2026-12-12 handoff) |
| `docs/`, `README.md` | Product documentation. Not opened since the prior scan, except the local-timetable intent page and `docs/data-sources.md` lines 360–415 |
| `.github/workflows/` | `local-timetable-android.yml` (the only CI workflow found; Android local timetable only) |
| `aidlc/`, `.cursor/` | AI-DLC harness (not product runtime) |

## Android (`android/app/src/main/…`)

Layered packages (sample-confirmed on a prior scan): `ui/navigation`, `domain/session`, `data/local/db`, `data/remote/darwin`, DI via `AppContainer`. Build: Gradle Kotlin DSL, AGP 9.3.3, Gradle 9.5.0; `preBuild` copies `stations.xml` → `assets/stations.json` (prior scan; the same task is confirmed for the local timetable Android app below).

Bulk of `ui/**` / `domain/**` / `data/**` remains prior-scan coverage only (~125 main Kotlin files per prior inventory). The 2026-10-25 and 2026-12-12 runs did not open this `android/` tree. Not to be confused with `apps/local-timetable/android/` below.

## Local timetable app (`apps/local-timetable/`) — focused deep (2026-12-12)

```
package.json, compose.yaml      script host; fe (8081) depends on server (8080); db sleeper holds ./db; mca/ mounted read-only
server/src/                     TypeScript ESM, NodeNext
  httpServer, trainViews, stopTime            HTTP routes; board, network, pair, service queries; stop-time helpers
  sqliteSchema, sqliteReader, sqliteReplacer  schema owner; read-only reader; delete-and-recreate loader
  cif, mcaLoadSteps, start, main, index       CIF parse; load steps; load controller; entries
  serviceDays, dayMcaLocator, mcaStream,      STP day expansion; one-file-per-day MCA finder; 1 MiB streaming reader;
    headerGate, londonClock                   HD F/U gate; London date helper
  kafkaOverlay, kafkaWorker, kafkaConsumer,   worker-thread Darwin overlay: control, thread entry, kafkajs consumer,
    kafkaSettings, pushPort, overlayPlan,     env settings, envelope decode, pure write plan,
    overlayWriter                             transactional writer
  stationGeo                                  CRS to lat/lon loader (reads server/data/station-geo.json)
  networkSchematicFile, metroLayoutBridge     schematic file I/O; MILP / geo / external layout bridge
  skimmed: networkSchematic.ts (1,160 lines, layout core), eventTags (first 60 lines), loadProgress, loadProgressStore,
           loadSentences, paths
server/data/station-geo.json    list of 2,612 {crs, lat, lon} rows (structure and CRS format checked; rows not read)
server/test/                    mca-load (9), timetable-query (7), kafka-overlay (8) = 24 files incl. 2 helpers.ts; 3 .mca fixtures (names only)
server/layout/                  README.md read; metro_layout.py (MILP, HiGHS) and requirements.txt not read
server/lambda/schematic_process/   handler.py and pipeline.py read; mca_extract, mca_journeys, layout_input, schematic_post, Dockerfile,
                                   requirements.txt, test_layout_input.py not read
fe/src/                         framework-free TypeScript, esbuild bundle, nginx serves dist/ and proxies /api/
  read: main (full), stationBoard, apiClient, controller (exports inventoried; 390-470, 593-818, 902-916 and earlier slices read),
        dom (declarations inventoried; 148-215 station fields and card, 1575-1735 stations pane and LED board pane read)
  data: stationNames (2,618-line CRS to name map; head, tail, counts only)
  skimmed: networkMap, routeStrip, routeLiveModel, journeySpine, corridorHeat, mapCamera, cognitoAuth, stopTime,
           serviceLabel, types
fe/test/                        12 test files + register-hooks.ts (names and line counts only)
android/                        Gradle multi-module
  app/  com.ukrailtracker.localtimetable
    data/local/{db,parse,source,store,datastore}   read: StationEntity (entity, StationDao, JourneyLogEntity, AppDatabase), StationsJsonParser,
                                                   AssetStationsDataSource, StationStore, StationMetaStore, RecentSearchStore
    data/{repository,mapper,remote}                read: StationRepositoryImpl, DepartureRepositoryImpl, StationMappers, McaBoardMappers,
                                                   LocalTimetableApiClient
    domain/{repository,usecase}                    read: StationRepository, GetNearbyStationsUseCase, GetContextualStationsUseCase
    ui/{search,station}                            read: search (both files), StationDetailViewModel (full), StationDetailScreen (lines 1-140)
    ui/navigation                                  read: AppNavHost (full route table)
    ui/{nearby,settings}                           read: NearbyViewModel, SettingsViewModel
    skimmed: domain/{session,commute,location,model}, location, worker, service, auth, ui/{explore,home,journey,components,auth,error,theme},
             NearbyScreen, SettingsScreen, JourneyRepositoryImpl, NetworkExploreRepository, JourneyLogRepository,
             data/remote/{dto,mapper}, other datastore stores, AppContainer (wiring and Room builder by grep), res, AndroidManifest.xml
  domain/  pure Kotlin/JVM: board/StationBoardProjector, board/StationVBoard (first 80 lines), model/Station, model/BoardModels read;
           map, network, route, service, spine, geo, time skimmed; 6 tests (names only)
deploy/aws/                     Terraform + shell: apigateway.tf, apply-mca-artifacts.sh, run-server.sh, ingest-mca-from-s3.sh read;
                                setup-host.sh, bootstrap-tf-backend.sh and the other .tf files (ec2, s3, cloudfront, cognito, iam, network,
                                lambda_schematic, budget) skimmed by grep
scripts/                        rebuild-and-deploy and MCA scripts (README read; scripts skimmed by name)
docs/                           AWS plan (section 3 read), Kafka notes, MCA field analysis, Darwin Push Port XSD/PDF (headings and names only)
db/, mca/                       bind-mounted data; contents git-ignored; timetable.sqlite checked read-only for CRS coverage (see architecture.md);
                                network-schematic.json counted only
```

Local-timetable class notes:

- **Server** is plain `node:http`; I/O sits at the edges (`sqliteReader`, `sqliteReplacer`, `overlayWriter`), consistent with `.cursor/rules/senior-typescript.mdc`. The Kafka overlay is the clearest example: a pure `planOverlayWrite` and a separate transactional writer. Files over 800 lines: `networkSchematic.ts` (1,160, skimmed), `trainViews.ts` (883).
- **fe** uses a hand-rolled DOM helper (`dom.ts`, `el()`, about 100 top-level functions), no framework. Large files: `dom.ts` (1,820), `controller.ts` (1,236), `stationNames.ts` (2,618, data). The station fields, station card, stations pane, LED board pane, and board and search paths were read; the map and route modules were not.
- **Android** is Compose with repository, mapper, and ViewModel layers. `:domain` mirrors fe projections by hand ("FE parity" comments): `stopTime`, `journeySpine`, `routeStrip`, `corridorHeat`, `stationBoard`. `AppDatabase` (Room `version = 2`, `exportSchema = false`) holds both the `stations` table and `journey_log`.
- **Build**: pnpm 10.12.1 declared, but the server Dockerfile runs `npm install && tsc`; the fe image copies a host-built `dist/`. Android Gradle wrapper 9.5.0; `:app` depends on `:domain`; `copyStationsAsset` copies repo-root `stations.xml` to `src/main/assets/stations.json` before `preBuild` (a missing source is a silent no-op; the copy is git-ignored).

## Station catalogue (`stations.xml`)

A single JSON document at the repo root: object with one key `stations`, an array of 2,612 station objects with 27 keys each, pretty-printed. Not a package, not read by the server, the web screen, `:domain`, or tests. Its schema, population counts, and Android consumers are specified once in `api-documentation.md`; the two derived copies (`stationNames.ts`, `station-geo.json`) are in `architecture.md`.

## Live-sched POC (`server/poc/live-sched/`) — deep (2026-10-25)

```
live_sched/     cli, config, cif_loader, cfa_zip, cfa_apply, cfa_report,
                feed_sequence, identity, service_day, db, repository,
                consumer, kafka_classify, apply, csv_archive, change_log,
                docs_gen
tests/          test_loader, test_service_day, test_cfa_zip, test_cfa_apply,
                test_cfa_cli, test_feed_sequence, test_apply, test_kafka_offsets,
                test_config, test_db, test_repository, cfa_fixtures, conftest
fixtures/       lm_tiny.mca, g43975_overlay.mca, kafka_payloads.jsonl
docs/           generated schedule-code summary and algorithm markdown
demo/           run_demo.py (calls live_sched.cli.main)
scripts/        compare_mca_to_db.py (duplicate CIF flush rules)
data/           default CFA watch folder; output SQLite is gitignored
output/         gitignored Kafka CSV and db-changes.md
```

File classification for that run:

| Class | What the run did |
|-------|-------------------|
| Application package | Read the `live_sched` modules named in the tree, plus `pyproject.toml`, `README.md`, and `.gitignore` |
| Tests opened | `conftest.py`, `test_db.py`, `test_feed_sequence.py`, `test_cfa_apply.py`, `test_apply.py` |
| Tests named only | The other modules in `tests/`. `test_service_day.py` was not opened; a prior scan recorded the G43975 case |
| Scripts read | `demo/run_demo.py` (thin wrapper around `live_sched.cli.main`); `scripts/compare_mca_to_db.py` (third CIF copy) |
| Skimmed, not opened | `.venv`, `.pytest_cache`, `fixtures/`, `data/`, `output/`, `docs/` |

Packaging: `pyproject.toml` (`live-sched` 0.1.0, Python ≥3.12, setuptools `setuptools.build_meta`). Console script `live-sched` → `live_sched.cli:main`. Editable install documented as `python3 -m venv .venv` then `.venv/bin/pip install -e ".[dev]"`. Wheel excludes `tests*`, `demo*`, `data*`, `output*`, `fixtures*`, `docs*`. No Makefile, Dockerfile, lockfile, or `requirements.txt` in this tree. The on-disk `.venv` path names Python 3.14; that tree was not inspected beyond the path name.

Import edges recorded on 2026-10-20. They match the modules read on 2026-10-25. No cycles were reported:

```text
cli → cfa_apply, cfa_report, cif_loader, config, consumer, db, docs_gen, repository
cfa_apply → cfa_report, cfa_zip, feed_sequence, identity, repository
cif_loader → identity, repository
consumer → apply, config, csv_archive, kafka_classify, repository
apply → change_log, kafka_classify, repository
repository → service_day
docs_gen → cif_loader.HANDLED_CODES
config → python-dotenv
```

`cfa_zip`, `feed_sequence`, `identity`, `service_day`, `csv_archive`, `change_log`, `cfa_report`, `db`, and `kafka_classify` use the standard library only (plus `sqlite3` where they touch the database). `confluent-kafka` is imported inside `iter_kafka_messages`, so unit tests that inject messages do not import it. Nothing in this tree imports `schedule_poc` or any other workspace package. No in-repo Python file outside `server/poc/live-sched` imports `live_sched` (2026-10-20 statement; the 2026-10-25 run confirmed the live-sched side of that boundary). The 2026-12-12 scan found no `schedule_poc` import in `apps/local-timetable/server` (a `schedule_poc` string appears in `server/src/sqliteSchema.ts` header text and `docs/kafka-updates.md` only).

`fixtures/g43975_overlay.mca` is named by `tests/test_service_day.py`. That test body and the fixture bytes were not opened. The prior store records that the fixture is used there. `scripts/compare_mca_to_db.py` was read: it starts a third copy of `_slice`, `_Location`, and `_parse_ti`.

## Schedule POC (`server/poc/schedule/`)

Preserved from the prior store. Not reopened. Live-sched must not import it.

```
schedule_poc/   cif_loader, db, repository, identity, kafka_classify, harvest, replay
demo/           run_demo.py
tests/          test_loader, test_db, test_identity, test_harvest_replay
fixtures/       lm_tiny.mca
```

Packaging: `pyproject.toml` (`schedule-poc` 0.1.0, Python ≥3.12); import via `pythonpath=.` / demo path injection — no wheel publish.

## Kafka POC (`server/poc/kafka/`)

Preserved from the prior store. Not reopened. `live_sched/config.py` names it as the credential-name source, not as an import.

Scripts: `consume.py`, `timestamp-consumer.py`, `config.py`, `consumer_utils.py`, `offset_store.py`; sibling imports, no package. Pyright at `server/pyrightconfig.json` **scoped to kafka only**.

## Patterns

- Android: Compose UI + repository/use-case + Room; ACL for Darwin JSON.
- Schedule: stream CIF parse, repository over sqlite3, classify→harvest→replay for overlays.
- Live-sched: stream CIF parse and repository over sqlite3; CLI subcommands `load`, `cfa-update`, and `consume`; STP winner materialised in `service_day`; Kafka apply writes a CSV row and a markdown change log. Full-load parsing and CFA parsing are separate modules (`cif_loader.py` and `cfa_apply.py`), with a third copy of the flush rules in `scripts/compare_mca_to_db.py`.
- Kafka POC: manual assign + local `.offsets/`.
- Local timetable server: pure SQL-to-view functions in `trainViews.ts` over a read-only reader; writers isolated in `sqliteReplacer` and `overlayWriter`; failures as data (`FailureBody`); Kafka overlay split into a pure plan and a transactional writer.
- Local timetable clients: fetch whole-day data, project client-side (`stationBoard.ts`, `StationVBoard.kt`); parity logic duplicated across fe, server, and Android `:domain`.

## Cross-references

- Components → `component-inventory.md`
- Why the parsers are separate, and the local timetable decisions → `architecture.md`
- HTTP, CLI, and station catalogue contracts → `api-documentation.md`
- Quality and the drift risk → `code-quality-assessment.md`
